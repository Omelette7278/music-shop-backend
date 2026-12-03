package com.omelette.musicshopbackend.service;

import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.vo.ProductDetailVO;
import com.omelette.musicshopbackend.vo.ProductVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.time.Duration;
import java.util.Set;

/**
 * 商品读缓存服务（Cache-Aside）。
 *
 * <p>为 {@code GET /products} 与 {@code GET /products/{id}} 提供 Redis 读缓存，
 * 并在商品写操作（发布/编辑/上下架）后负责缓存失效。
 *
 * <p><b>缓存必须 fail-safe</b>：Redis 读写/删除失败（超时、连接中断）仅记录日志、
 * 静默降级，不得抛出异常影响核心业务（CLAUDE.md §6.3 缓存失效点）。
 */
@Slf4j
@Service
public class ProductCacheService {

    /** 商品详情缓存 key 前缀，完整 key 形如 product:detail:{id} */
    private static final String DETAIL_KEY_PREFIX = "product:detail:";

    /** 商品列表缓存 key 前缀，完整 key 形如 product:list:{md5} */
    private static final String LIST_KEY_PREFIX = "product:list:";

    /** 商品列表缓存 key 通配模式，用于写操作时批量失效 */
    private static final String LIST_KEY_PATTERN = "product:list:*";

    /** 详情缓存过期时间 */
    private static final Duration DETAIL_TTL = Duration.ofMinutes(10);

    /** 列表缓存过期时间（列表是聚合视图且写操作会整体失效，短 TTL 兜底最终一致） */
    private static final Duration LIST_TTL = Duration.ofMinutes(5);

    /**
     * JSON 序列化/反序列化器，用于 VO 与缓存字符串互转。
     *
     * <p>缓存 VO 仅含基础类型（BigInteger/Integer/String）与嵌套 POJO，无需注册额外模块，
     * 故直接使用独立实例，避免依赖 Spring 容器注入的 ObjectMapper Bean。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /** Redis 字符串操作模板 */
    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 构造注入 Redis 模板。
     *
     * @param stringRedisTemplate Redis 字符串模板（Spring Boot 自动配置）
     */
    @Autowired
    public ProductCacheService(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 读取商品详情缓存，未命中或反序列化失败时返回 null（由调用方回源数据库）。
     *
     * @param id 商品ID
     * @return 缓存的商品详情；未命中返回 null
     */
    public ProductDetailVO getDetail(BigInteger id) {
        try {
            String json = stringRedisTemplate.opsForValue().get(DETAIL_KEY_PREFIX + id);
            if (json == null) {
                return null;
            }
            return OBJECT_MAPPER.readValue(json, ProductDetailVO.class);
        } catch (Exception e) {
            // 反序列化失败或 Redis 异常均静默降级，回源数据库
            log.warn("读取商品详情缓存失败，静默降级", e);
            return null;
        }
    }

    /**
     * 写入商品详情缓存（仅公开在售商品）。
     *
     * @param id 商品ID
     * @param vo 商品详情视图对象
     */
    public void putDetail(BigInteger id, ProductDetailVO vo) {
        try {
            stringRedisTemplate.opsForValue().set(
                    DETAIL_KEY_PREFIX + id, OBJECT_MAPPER.writeValueAsString(vo), DETAIL_TTL);
        } catch (Exception e) {
            log.warn("写入商品详情缓存失败，静默降级", e);
        }
    }

    /**
     * 读取商品列表缓存，未命中或反序列化失败时返回 null。
     *
     * @param cacheKey 列表缓存的 MD5 后缀（由归一化后的查询参数生成）
     * @return 缓存的分页结果；未命中返回 null
     */
    public PageResult<ProductVO> getList(String cacheKey) {
        try {
            String json = stringRedisTemplate.opsForValue().get(LIST_KEY_PREFIX + cacheKey);
            if (json == null) {
                return null;
            }
            return OBJECT_MAPPER.readValue(json, new TypeReference<PageResult<ProductVO>>() {});
        } catch (Exception e) {
            log.warn("读取商品列表缓存失败，静默降级", e);
            return null;
        }
    }

    /**
     * 写入商品列表缓存。
     *
     * @param cacheKey 列表缓存的 MD5 后缀
     * @param result   分页结果
     */
    public void putList(String cacheKey, PageResult<ProductVO> result) {
        try {
            stringRedisTemplate.opsForValue().set(
                    LIST_KEY_PREFIX + cacheKey, OBJECT_MAPPER.writeValueAsString(result), LIST_TTL);
        } catch (Exception e) {
            log.warn("写入商品列表缓存失败，静默降级", e);
        }
    }

    /**
     * 商品写操作后的缓存失效。
     *
     * <p>删除指定商品的详情缓存（若 {@code productId} 非空），并清空全部列表缓存
     * （列表缓存无法按单个商品精确定位，故整体失效，配合短 TTL 保证最终一致）。
     *
     * @param productId 发生变更的商品 ID；为空时仅清空列表缓存（如发布新商品）
     */
    public void evict(BigInteger productId) {
        try {
            if (productId != null) {
                stringRedisTemplate.delete(DETAIL_KEY_PREFIX + productId);
            }
            Set<String> listKeys = stringRedisTemplate.keys(LIST_KEY_PATTERN);
            if (listKeys != null && !listKeys.isEmpty()) {
                stringRedisTemplate.delete(listKeys);
            }
        } catch (Exception e) {
            // 缓存失效失败不影响核心业务，仅记录日志（fail-safe）
            log.warn("商品缓存失效失败，静默降级", e);
        }
    }
}
