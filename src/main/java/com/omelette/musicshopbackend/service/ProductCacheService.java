package com.omelette.musicshopbackend.service;

import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.vo.ProductDetailVO;
import com.omelette.musicshopbackend.vo.ProductVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 商品读缓存服务（Cache-Aside + CAS 回填）。
 *
 * <p>为 {@code GET /products} 与 {@code GET /products/{id}} 提供 Redis 读缓存，
 * 并在商品写操作（发布/编辑/上下架）后负责缓存失效。
 *
 * <p>为解决 Cache-Aside 经典竞态（读请求「未命中 → 回源 → 写回」与写请求「evict」交叉，
 * 回源的旧值可能覆盖新值），引入「版本号 + CAS 回填」：每次失效先原子地将对应版本号 +1，
 * 读请求回源前记录当前版本，回填时用 Lua 原子校验版本未变才写回，版本已变则放弃写回。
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

    /** 商品详情缓存版本 key 前缀，完整 key 形如 product:detail-version:{id}（连字符避开数据 key 前缀） */
    private static final String DETAIL_VERSION_KEY_PREFIX = "product:detail-version:";

    /** 商品列表缓存全局版本 key（列表缓存无法按单个商品精确定位，故使用全局版本号） */
    private static final String LIST_VERSION_KEY = "product:list-version";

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

    /**
     * CAS 回填 Lua 脚本：仅当版本号未变时才写回数据，避免回源旧值覆盖并发写的新值。
     *
     * <p>KEYS[1] = 数据 key，KEYS[2] = 版本 key；ARGV[1] = 期望版本，ARGV[2] = 序列化值，
     * ARGV[3] = 过期秒数。返回 1 表示写回成功，0 表示版本已变、放弃写回。
     */
    private static final DefaultRedisScript<Long> CAS_PUT_SCRIPT = new DefaultRedisScript<>(
            "local current = tonumber(redis.call('GET', KEYS[2]) or '0')\n" +
            "if current == tonumber(ARGV[1]) then\n" +
            "  redis.call('SET', KEYS[1], ARGV[2], 'EX', tonumber(ARGV[3]))\n" +
            "  return 1\n" +
            "end\n" +
            "return 0", Long.class);

    /**
     * 详情缓存失效 Lua 脚本：先自增版本号（使并发读的 CAS 回填失效），再删除数据 key。
     *
     * <p>KEYS[1] = 版本 key，KEYS[2] = 数据 key。两步在同一脚本内原子执行，保证「先失效版本、后删数据」，
     * 避免先删数据后失效版本之间出现旧值回填的窗口。
     */
    private static final DefaultRedisScript<Long> EVICT_DETAIL_SCRIPT = new DefaultRedisScript<>(
            "redis.call('INCR', KEYS[1])\n" +
            "redis.call('DEL', KEYS[2])\n" +
            "return 1", Long.class);

    /**
     * 列表缓存失效 Lua 脚本：先自增全局版本号，再删除所有列表数据 key。
     *
     * <p>KEYS[1] = 全局版本 key，KEYS[2..N] = 待删除的列表数据 key（可为空）。
     */
    private static final DefaultRedisScript<Long> EVICT_LIST_SCRIPT = new DefaultRedisScript<>(
            "redis.call('INCR', KEYS[1])\n" +
            "for i = 2, #KEYS do\n" +
            "  redis.call('DEL', KEYS[i])\n" +
            "end\n" +
            "return 1", Long.class);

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
     * 读取商品详情缓存当前版本号，供 CAS 回填时校验。
     *
     * @param id 商品ID
     * @return 当前版本号；key 不存在或读取失败时返回 0
     */
    public long getDetailVersion(BigInteger id) {
        try {
            String v = stringRedisTemplate.opsForValue().get(DETAIL_VERSION_KEY_PREFIX + id);
            return v == null ? 0L : Long.parseLong(v);
        } catch (Exception e) {
            log.warn("读取商品详情缓存版本失败，静默降级", e);
            return 0L;
        }
    }

    /**
     * CAS 回填商品详情缓存：仅当版本号未变（自读请求回源前）才写回。
     *
     * @param id              商品ID
     * @param vo              商品详情视图对象
     * @param expectedVersion 回源前记录的版本号
     */
    public void casPutDetail(BigInteger id, ProductDetailVO vo, long expectedVersion) {
        try {
            String json = OBJECT_MAPPER.writeValueAsString(vo);
            stringRedisTemplate.execute(CAS_PUT_SCRIPT,
                    List.of(DETAIL_KEY_PREFIX + id, DETAIL_VERSION_KEY_PREFIX + id),
                    String.valueOf(expectedVersion), json, String.valueOf(DETAIL_TTL.getSeconds()));
        } catch (Exception e) {
            log.warn("CAS 回填商品详情缓存失败，静默降级", e);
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
     * 读取商品列表缓存全局版本号，供 CAS 回填时校验。
     *
     * @return 当前全局版本号；key 不存在或读取失败时返回 0
     */
    public long getListVersion() {
        try {
            String v = stringRedisTemplate.opsForValue().get(LIST_VERSION_KEY);
            return v == null ? 0L : Long.parseLong(v);
        } catch (Exception e) {
            log.warn("读取商品列表缓存版本失败，静默降级", e);
            return 0L;
        }
    }

    /**
     * CAS 回填商品列表缓存：仅当全局版本号未变（自读请求回源前）才写回。
     *
     * @param cacheKey        列表缓存的 MD5 后缀
     * @param result          分页结果
     * @param expectedVersion 回源前记录的全局版本号
     */
    public void casPutList(String cacheKey, PageResult<ProductVO> result, long expectedVersion) {
        try {
            String json = OBJECT_MAPPER.writeValueAsString(result);
            stringRedisTemplate.execute(CAS_PUT_SCRIPT,
                    List.of(LIST_KEY_PREFIX + cacheKey, LIST_VERSION_KEY),
                    String.valueOf(expectedVersion), json, String.valueOf(LIST_TTL.getSeconds()));
        } catch (Exception e) {
            log.warn("CAS 回填商品列表缓存失败，静默降级", e);
        }
    }

    /**
     * 商品写操作后的缓存失效（先自增版本号，再删除数据，均原子执行）。
     *
     * <p>删除指定商品的详情缓存（若 {@code productId} 非空），并清空全部列表缓存
     * （列表缓存无法按单个商品精确定位，故整体失效，配合短 TTL 保证最终一致）。
     * 版本号自增使并发读请求的 CAS 回填失效，避免旧值覆盖新值。
     *
     * @param productId 发生变更的商品 ID；为空时仅清空列表缓存（如发布新商品）
     */
    public void evict(BigInteger productId) {
        try {
            if (productId != null) {
                stringRedisTemplate.execute(EVICT_DETAIL_SCRIPT,
                        List.of(DETAIL_VERSION_KEY_PREFIX + productId, DETAIL_KEY_PREFIX + productId));
            }
            Set<String> listKeys = stringRedisTemplate.keys(LIST_KEY_PATTERN);
            List<String> evictKeys = new ArrayList<>();
            evictKeys.add(LIST_VERSION_KEY);
            if (listKeys != null) {
                evictKeys.addAll(listKeys);
            }
            stringRedisTemplate.execute(EVICT_LIST_SCRIPT, evictKeys);
        } catch (Exception e) {
            // 缓存失效失败不影响核心业务，仅记录日志（fail-safe）
            log.warn("商品缓存失效失败，静默降级", e);
        }
    }
}
