package com.omelette.musicshopbackend.service.impl;

import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.dto.SearchIntent;
import com.omelette.musicshopbackend.service.NaturalSearchService;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.utils.StringUtils;
import com.omelette.musicshopbackend.vo.NaturalSearchResult;
import com.omelette.musicshopbackend.vo.ProductVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.Set;

/**
 * 自然语言搜索实现。
 *
 * <p>核心思路（TODO 中「语义搜索路径 A」）：不让 LLM 直接检索，而是让 LLM 把
 * 自然语言翻译成 {@code GET /products} 已有的结构化筛选参数，再复用现有搜索逻辑。
 * 好处：零新组件（无向量库）、可解释、自动命中已有缓存与筛选实现。
 *
 * <p><b>降级兜底</b>：LLM 调用或 JSON 解析失败时，把整句当关键词搜索，绝不阻塞主链路。
 */
@Slf4j
@Service
public class NaturalSearchServiceImpl implements NaturalSearchService {

    /** 参数错误业务码（40001 -> HTTP 400） */
    private static final int CODE_BAD_REQUEST = 40001;

    /** 流派合法取值，与 products 表 genre 定义一致 */
    private static final Set<String> GENRES = Set.of(
            "ROCK", "JAZZ", "CLASSICAL", "POP", "ELECTRONIC", "FOLK");

    /** 排序合法取值，与 {@code GET /products} 的 sort 参数一致 */
    private static final Set<String> SORTS = Set.of(
            "latest", "price_asc", "price_desc", "sales_desc", "year_desc", "year_asc");

    /** 解析搜索意图的系统提示词 */
    private static final String SYSTEM_PROMPT = """
            你是一个二手 CD 交易平台的搜索助手。把用户的自然语言购物需求转换成结构化搜索条件。

            只输出一个 JSON 对象，不要任何解释、不要 markdown 代码块、不要多余文字。

            JSON 字段（用户没提到的字段直接省略，不要输出 null）：
            - keyword: 标题/艺术家关键词（string）
            - genre: 流派英文码，只能是 ROCK/JAZZ/CLASSICAL/POP/ELECTRONIC/FOLK 之一（string）
            - minPrice: 最低价格，单位元（number）
            - maxPrice: 最高价格，单位元（number）
            - minYear: 最早发行年份（number）
            - maxYear: 最晚发行年份（number）
            - sort: 排序，只能是 latest/price_asc/price_desc/sales_desc/year_desc/year_asc 之一（string）

            流派中文映射：摇滚=ROCK，爵士=JAZZ，古典=CLASSICAL，流行=POP，电子=ELECTRONIC，民谣=FOLK。

            常见意图示例：
            - "越新越好"、"最新的" -> "sort": "year_desc"
            - "最便宜的" -> "sort": "price_asc"
            - "卖得最好的" -> "sort": "sales_desc"
            - "100 元以内" -> "maxPrice": 100
            - "90 年代" -> "minYear": 1990, "maxYear": 1999
            """;

    /** LLM 调用客户端 */
    private final ChatClient chatClient;

    /** 商品搜索服务（复用现有搜索逻辑） */
    private final ProductService productService;

    /** JSON 解析器（Jackson 3） */
    private final ObjectMapper objectMapper = new ObjectMapper();

    public NaturalSearchServiceImpl(ChatClient chatClient, ProductService productService) {
        this.chatClient = chatClient;
        this.productService = productService;
    }

    @Override
    public NaturalSearchResult search(String query, int page, int pageSize) {
        String q = StringUtils.trimToNull(query);
        if (q == null) {
            throw new BusinessException(CODE_BAD_REQUEST, "搜索词不能为空");
        }
        SearchIntent intent = extractIntent(q);
        PageResult<ProductVO> result = productService.list(
                intent.getKeyword(),
                normalizeGenre(intent.getGenre()),
                priceToString(intent.getMinPrice()),
                priceToString(intent.getMaxPrice()),
                intent.getMinYear(),
                intent.getMaxYear(),
                normalizeSort(intent.getSort()),
                page,
                pageSize);
        return new NaturalSearchResult(intent, result);
    }

    /**
     * 调用 LLM 把自然语言解析成结构化筛选条件；失败时降级为「整句当关键词」。
     */
    private SearchIntent extractIntent(String query) {
        try {
            String content = chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .user(query)
                    .call()
                    .content();
            String json = extractJson(content);
            SearchIntent intent = objectMapper.readValue(json, SearchIntent.class);
            log.info("自然语言搜索：query={} 解析为 {}", query, json);
            return intent;
        } catch (Exception e) {
            // LLM 失败 / 返回非 JSON：降级为关键词搜索，不影响主链路
            log.warn("LLM 解析搜索意图失败，降级为关键词搜索：{}", query, e);
            SearchIntent fallback = new SearchIntent();
            fallback.setKeyword(query);
            return fallback;
        }
    }

    /**
     * 从 LLM 返回内容中提取 JSON 对象（容忍 markdown 围栏与前后缀文字）。
     */
    private String extractJson(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("LLM 返回内容为空");
        }
        String s = content.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            if (firstNewline >= 0) {
                s = s.substring(firstNewline + 1);
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
            s = s.trim();
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("LLM 返回内容不含 JSON 对象");
        }
        return s.substring(start, end + 1);
    }

    /** 流派非法取值归一化为 null（忽略该筛选条件）。 */
    private String normalizeGenre(String genre) {
        if (genre == null) {
            return null;
        }
        String g = genre.trim();
        return GENRES.contains(g) ? g : null;
    }

    /** 排序非法取值归一化为 null（走默认 latest）。 */
    private String normalizeSort(String sort) {
        if (sort == null) {
            return null;
        }
        String s = sort.trim();
        return SORTS.contains(s) ? s : null;
    }

    /** 价格 BigDecimal 转字符串（接口约定金额用字符串传输）。 */
    private String priceToString(BigDecimal price) {
        return price == null ? null : price.toPlainString();
    }
}
