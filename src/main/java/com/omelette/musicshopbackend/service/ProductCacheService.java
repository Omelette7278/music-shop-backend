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
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 商品读缓存服务（Cache-Aside + CAS 回填 + 穿透/击穿/雪崩防护）。
 *
 * <p>为 {@code GET /products} 与 {@code GET /products/{id}} 提供 Redis 读缓存，
 * 并在商品写操作（发布/编辑/上下架）后负责缓存失效。
 *
 * <ul>
 *     <li><b>一致性</b>：为解决 Cache-Aside 经典竞态，引入「版本号 + CAS 回填」，失效先原子 +1，
 *     读请求回源前记录版本，回填时用 Lua 原子校验版本未变才写回。</li>
 *     <li><b>穿透</b>：不存在的商品详情缓存空标记（短 TTL），避免反复打 DB；列表空结果本身会被缓存。</li>
 *     <li><b>击穿</b>：提供 {@code SETNX} 互斥锁（{@link #tryLockDetail}/{@link #tryLockList}），
 *     由上层服务实现 single-flight——仅一个请求回源重建，其余等待重试读缓存。</li>
 *     <li><b>雪崩</b>：详情/列表缓存 TTL 加随机抖动，避免集中过期。</li>
 * </ul>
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

    /** 商品详情重建锁 key 前缀，完整 key 形如 product:detail-lock:{id} */
    private static final String DETAIL_LOCK_KEY_PREFIX = "product:detail-lock:";

    /** 商品列表重建锁 key 前缀，完整 key 形如 product:list-lock:{md5} */
    private static final String LIST_LOCK_KEY_PREFIX = "product:list-lock:";

    /** 详情缓存基础过期时间（雪崩防护：写入时叠加随机抖动） */
    private static final Duration DETAIL_TTL = Duration.ofMinutes(10);

    /** 详情缓存 TTL 随机抖动上限（实际 10~12 分钟） */
    private static final Duration DETAIL_TTL_JITTER = Duration.ofSeconds(120);

    /** 列表缓存基础过期时间（列表是聚合视图且写操作会整体失效，短 TTL 兜底最终一致） */
    private static final Duration LIST_TTL = Duration.ofMinutes(5);

    /** 列表缓存 TTL 随机抖动上限（实际 5~6 分钟） */
    private static final Duration LIST_TTL_JITTER = Duration.ofSeconds(60);

    /** 穿透防护：不存在商品详情的空标记过期时间（短 TTL，避免反复打 DB） */
    private static final Duration NULL_TTL = Duration.ofMinutes(1);

    /** 击穿防护：重建锁过期时间（兜底，正常会被显式释放） */
    private static final Duration LOCK_TTL = Duration.ofSeconds(10);

    /** 穿透防护：不存在的商品详情在缓存中的空标记值 */
    private static final String DETAIL_NULL_MARKER = "__NULL__";

    /** Redis 异常时 fail-open 的占位令牌：表示不加锁、直接回源 */
    private static final String FAIL_OPEN_TOKEN = "__FAIL_OPEN__";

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

    /**
     * 重建锁释放 Lua 脚本：仅当锁值仍为本人令牌时才删除，避免误删他人（锁过期后被重新持有）的锁。
     *
     * <p>KEYS[1] = 锁 key，ARGV[1] = 持有者令牌。返回删除的 key 数量。
     */
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then\n" +
            "  return redis.call('DEL', KEYS[1])\n" +
            "end\n" +
            "return 0", Long.class);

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
     * @return 缓存的商品详情；未命中（含空标记）返回 null
     */
    public ProductDetailVO getDetail(BigInteger id) {
        try {
            String json = stringRedisTemplate.opsForValue().get(DETAIL_KEY_PREFIX + id);
            if (json == null || DETAIL_NULL_MARKER.equals(json)) {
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
     * 判断商品详情是否已缓存为「不存在」（穿透防护空标记）。
     *
     * @param id 商品ID
     * @return true 表示该商品已缓存为不存在，调用方可直接返回 404
     */
    public boolean isDetailNull(BigInteger id) {
        try {
            return DETAIL_NULL_MARKER.equals(stringRedisTemplate.opsForValue().get(DETAIL_KEY_PREFIX + id));
        } catch (Exception e) {
            log.warn("读取商品详情空标记失败，静默降级", e);
            return false;
        }
    }

    /**
     * 缓存「不存在的商品详情」空标记（穿透防护，短 TTL）。
     *
     * @param id 商品ID
     */
    public void putDetailNull(BigInteger id) {
        try {
            stringRedisTemplate.opsForValue().set(DETAIL_KEY_PREFIX + id, DETAIL_NULL_MARKER, NULL_TTL);
        } catch (Exception e) {
            log.warn("写入商品详情空标记失败，静默降级", e);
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
                    String.valueOf(expectedVersion), json,
                    String.valueOf(jitteredSeconds(DETAIL_TTL, DETAIL_TTL_JITTER)));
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
                    String.valueOf(expectedVersion), json,
                    String.valueOf(jitteredSeconds(LIST_TTL, LIST_TTL_JITTER)));
        } catch (Exception e) {
            log.warn("CAS 回填商品列表缓存失败，静默降级", e);
        }
    }

    /**
     * 尝试获取商品详情重建锁（击穿防护 single-flight）。
     *
     * @param id 商品ID
     * @return 获取成功返回锁令牌；未获取（他人正在重建）返回 null；Redis 异常返回 fail-open 占位令牌
     */
    public String tryLockDetail(BigInteger id) {
        return tryLock(DETAIL_LOCK_KEY_PREFIX + id, LOCK_TTL);
    }

    /**
     * 释放商品详情重建锁（仅当令牌匹配）。
     *
     * @param id    商品ID
     * @param token 锁令牌
     */
    public void unlockDetail(BigInteger id, String token) {
        unlock(DETAIL_LOCK_KEY_PREFIX + id, token);
    }

    /**
     * 尝试获取商品列表重建锁（击穿防护 single-flight）。
     *
     * @param cacheKey 列表缓存的 MD5 后缀
     * @return 获取成功返回锁令牌；未获取返回 null；Redis 异常返回 fail-open 占位令牌
     */
    public String tryLockList(String cacheKey) {
        return tryLock(LIST_LOCK_KEY_PREFIX + cacheKey, LOCK_TTL);
    }

    /**
     * 释放商品列表重建锁（仅当令牌匹配）。
     *
     * @param cacheKey 列表缓存的 MD5 后缀
     * @param token    锁令牌
     */
    public void unlockList(String cacheKey, String token) {
        unlock(LIST_LOCK_KEY_PREFIX + cacheKey, token);
    }

    /**
     * 获取互斥锁（SETNX + 过期时间）。Redis 异常时 fail-open：返回占位令牌表示直接回源，不阻塞业务。
     *
     * @param key 锁 key
     * @param ttl 锁过期时间
     * @return 锁令牌；未获取返回 null；Redis 异常返回 {@link #FAIL_OPEN_TOKEN}
     */
    private String tryLock(String key, Duration ttl) {
        try {
            String token = UUID.randomUUID().toString();
            Boolean ok = stringRedisTemplate.opsForValue().setIfAbsent(key, token, ttl);
            return Boolean.TRUE.equals(ok) ? token : null;
        } catch (Exception e) {
            log.warn("获取缓存重建锁失败，fail-open 直接回源", e);
            return FAIL_OPEN_TOKEN;
        }
    }

    /**
     * 释放互斥锁（Lua 原子校验令牌，仅释放本人持有的锁）。
     *
     * @param key   锁 key
     * @param token 锁令牌；null 或 fail-open 占位时跳过
     */
    private void unlock(String key, String token) {
        if (token == null || FAIL_OPEN_TOKEN.equals(token)) {
            return;
        }
        try {
            stringRedisTemplate.execute(UNLOCK_SCRIPT, List.of(key), token);
        } catch (Exception e) {
            log.warn("释放缓存重建锁失败，静默降级", e);
        }
    }

    /**
     * 计算带随机抖动的 TTL（秒），用于雪崩防护：在基础 TTL 上叠加 [0, jitter] 的随机量。
     *
     * @param base   基础 TTL
     * @param jitter 抖动上限
     * @return 抖动后的 TTL 秒数
     */
    private long jitteredSeconds(Duration base, Duration jitter) {
        return base.getSeconds() + ThreadLocalRandom.current().nextLong(jitter.getSeconds() + 1);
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
