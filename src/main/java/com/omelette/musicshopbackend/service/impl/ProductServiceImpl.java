package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.constant.ErrCode;
import com.omelette.musicshopbackend.constant.ProductState;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.dto.ProductRequest;
import com.omelette.musicshopbackend.dto.ProductStatusRequest;
import com.omelette.musicshopbackend.service.ProductCacheService;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.mapper.ProductMapper;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.utils.StringUtils;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.ProductDetailVO;
import com.omelette.musicshopbackend.vo.ProductVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import java.util.stream.Collectors;


/**
* @author 20532
* @description 针对表【product(商品表)】的数据库操作Service实现
* @createDate 2026-12-02 20:45:00
*/
@Service
public class ProductServiceImpl extends ServiceImpl<ProductMapper, Product>
    implements ProductService {
    /** 每页条数上限，与分页约定 CLAUDE.md §1.3 保持一致 */
    private static final int MAX_PAGE_SIZE = 24;

    /** 默认排序：按上架时间倒序 */
    private static final String SORT_LATEST = "latest";

    /** 标题最大长度，与 products 表 title 列定义一致 */
    private static final int TITLE_MAX = 128;

    /** 艺术家最大长度，与 products 表 artist 列定义一致 */
    private static final int ARTIST_MAX = 64;

    /** 流派最大长度，与 products 表 genre 列定义一致 */
    private static final int GENRE_MAX = 32;

    /** 封面图 URL 最大长度，与 products 表 cover 列定义一致 */
    private static final int COVER_MAX = 255;

    /** 简介最大长度，与 products 表 description 列定义一致 */
    private static final int DESCRIPTION_MAX = 1000;

    /** 发行年份下限 */
    private static final int RELEASE_YEAR_MIN = 1900;

    /** 发行年份上限 */
    private static final int RELEASE_YEAR_MAX = 2100;

    /** 库存最小值 */
    private static final int STOCK_MIN = 1;

    /** 成色合法取值，与建表 CHECK 约束一致 */
    private static final Set<String> VALID_CONDS = Set.of("NEW", "LIKE_NEW", "LIGHTLY_USED", "HEAVILY_USED");

    /** 售价上限（对应 DECIMAL(10,2) 的最大值，避免数据库溢出） */
    private static final BigDecimal PRICE_MAX = new BigDecimal("99999999.99");

    /** 击穿防护：缓存重建期间等待重试读缓存的次数 */
    private static final int REBUILD_RETRY_TIMES = 3;

    /** 击穿防护：每次重试读缓存的等待间隔（毫秒） */
    private static final long REBUILD_RETRY_INTERVAL_MILLIS = 50L;

    /** 用户业务服务（用于批量查询卖家信息） */
    @Autowired
    private UserService userService;

    /** 商品读缓存服务（Cache-Aside） */
    @Autowired
    private ProductCacheService productCacheService;

    /**
     * 商品列表（含搜索/筛选/排序）。
     *
     * <p>仅返回 {@code ON_SALE} 在售商品；缺货（stock = 0）商品照常返回。
     * 查询条件全部可选，支持关键词模糊、流派、价格区间、年份区间与多种排序。
     *
     * @param keyword  关键词，标题/艺术家模糊匹配
     * @param genre    流派（英文码）
     * @param minPrice 最低价（字符串）
     * @param maxPrice 最高价（字符串）
     * @param minYear  最早发行年份
     * @param maxYear  最晚发行年份
     * @param sort     排序方式
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @return 分页后的商品列表
     */
    @Override
    public PageResult<ProductVO> list(
            String keyword,
            String genre,
            String minPrice,
            String maxPrice,
            Integer minYear,
            Integer maxYear,
            String sort,
            int page,
            int pageSize) {
        // 分页与排序参数归一化
        int currentPage = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
        String normalizedSort = (sort == null || sort.isBlank()) ? SORT_LATEST : sort.trim();

        // 可选筛选参数归一化
        String kw = StringUtils.trimToNull(keyword);
        String g = StringUtils.trimToNull(genre);
        BigDecimal minP = parseOptionalPrice(minPrice);
        BigDecimal maxP = parseOptionalPrice(maxPrice);

        // 构造列表缓存 key（基于归一化后的查询参数）
        String cacheKey = StringUtils.buildListCacheKey(kw, g, minP, maxP, minYear, maxYear, normalizedSort, currentPage, size);

        // Cache-Aside：先读缓存，命中直接返回（空结果也会被缓存，抵御穿透）
        PageResult<ProductVO> cached = productCacheService.getList(cacheKey);
        if (cached != null) {
            return cached;
        }

        // 击穿防护：single-flight，仅一个请求回源重建，其余等待后重试读缓存
        String lockToken = productCacheService.tryLockList(cacheKey);
        if (lockToken == null) {
            for (int i = 0; i < REBUILD_RETRY_TIMES; i++) {
                sleepQuietly(REBUILD_RETRY_INTERVAL_MILLIS);
                cached = productCacheService.getList(cacheKey);
                if (cached != null) {
                    return cached;
                }
            }
            // 重试后仍 miss：降级直接回源（不回填，避免羊群效应，由持锁者回填）
            return loadList(cacheKey, kw, g, minP, maxP, minYear, maxYear, normalizedSort, currentPage, size, false);
        }

        try {
            return loadList(cacheKey, kw, g, minP, maxP, minYear, maxYear, normalizedSort, currentPage, size, true);
        } finally {
            productCacheService.unlockList(cacheKey, lockToken);
        }
    }

    /**
     * 查询某卖家的商品列表（分页）。
     *
     * <p>本人（当前登录用户）查看自己时返回全部商品（含已下架 {@code OFF_SHELF}，在售优先），
     * 供「我的商品」重新上/下架；他人或游客仅返回 {@code ON_SALE} 在售商品。
     *
     * @param sellerId 卖家用户ID
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @param request  当前请求，用于读取登录态（不新建 session）
     * @return 分页后的商品公开信息列表
     */
    @Override
    public PageResult<ProductVO> listBySeller(BigInteger sellerId, int page, int pageSize, HttpServletRequest request) {
        // 分页参数归一化：page 最小为 1，pageSize 限制在 [1, 24]
        int currentPage = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);

        // 被查看的用户不存在时返回 404，与 GET /users/{id} 行为保持一致；同时复用该用户作为商品卖家摘要
        User seller = userService.getById(sellerId);
        if (seller == null) {
            throw new BusinessException(ErrCode.CODE_USER_NOT_FOUND, "用户不存在");
        }

        // 判断当前登录用户是否在查看自己；未登录时 currentUserId 返回 null，视为他人/游客视角
        boolean self = sellerId.equals(currentUserId(request));

        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Product::getSellerId, sellerId);
        if (self) {
            // 本人查看：返回全部商品（含 OFF_SHELF），在售优先，其次按创建时间倒序
            wrapper.last("ORDER BY (status = 'ON_SALE') DESC, created_at DESC");
        } else {
            // 他人或游客：仅返回在售商品，按创建时间倒序
            wrapper.eq(Product::getStatus, ProductState.STATUS_ON_SALE)
                    .orderByDesc(Product::getCreatedAt);
        }

        // 分页查询；is_deleted 已由 @TableLogic 自动过滤
        Page<Product> pageParam = new Page<>(currentPage, size);
        IPage<Product> result = this.page(pageParam, wrapper);

        List<ProductVO> list = result.getRecords().stream()
                .map(p -> ProductVO.from(p, seller))
                .collect(Collectors.toList());
        return PageResult.of(list, result.getTotal(), currentPage, size);
    }

    /**
     * 商品详情。
     *
     * <p>已下架（OFF_SHELF）商品仅卖家本人可见，其余请求返回 40401。
     *
     * @param id      商品ID
     * @param request 当前请求，用于读取登录态（不新建 session）
     * @return 商品详情
     */
    @Override
    public ProductDetailVO detail(BigInteger id, HttpServletRequest request) {
        // Cache-Aside：先读缓存，命中直接返回（缓存仅存公开在售商品详情）
        ProductDetailVO cached = productCacheService.getDetail(id);
        if (cached != null) {
            return cached;
        }
        // 穿透防护：不存在的商品详情已缓存空标记，直接 404，不打 DB
        if (productCacheService.isDetailNull(id)) {
            throw new BusinessException(ErrCode.CODE_PRODUCT_NOT_FOUND, "商品不存在或已下架");
        }

        // 击穿防护：single-flight，仅一个请求回源重建，其余等待后重试读缓存
        String lockToken = productCacheService.tryLockDetail(id);
        if (lockToken == null) {
            for (int i = 0; i < REBUILD_RETRY_TIMES; i++) {
                sleepQuietly(REBUILD_RETRY_INTERVAL_MILLIS);
                cached = productCacheService.getDetail(id);
                if (cached != null) {
                    return cached;
                }
                if (productCacheService.isDetailNull(id)) {
                    throw new BusinessException(ErrCode.CODE_PRODUCT_NOT_FOUND, "商品不存在或已下架");
                }
            }
            // 重试后仍 miss：降级直接回源（不回填，避免羊群效应，由持锁者回填）
            return loadDetail(id, request, false);
        }

        try {
            return loadDetail(id, request, true);
        } finally {
            productCacheService.unlockDetail(id, lockToken);
        }
    }

    /**
     * 回源数据库加载商品详情，可选择性回填缓存。
     *
     * <p>持锁的 single-flight 请求 {@code backfillCache=true} 负责回填缓存；降级路径
     * {@code backfillCache=false} 只读 DB 不回填，避免羊群效应（由持锁者回填）。
     *
     * @param id            商品ID
     * @param request       当前请求（读取登录态）
     * @param backfillCache 是否回填缓存
     * @return 商品详情
     */
    private ProductDetailVO loadDetail(BigInteger id, HttpServletRequest request, boolean backfillCache) {
        long version = backfillCache ? productCacheService.getDetailVersion(id) : 0L;

        Product product = this.getById(id);
        if (product == null) {
            if (backfillCache) {
                // 穿透防护：缓存「不存在」空标记，短 TTL 内不打 DB
                productCacheService.putDetailNull(id);
            }
            throw new BusinessException(ErrCode.CODE_PRODUCT_NOT_FOUND, "商品不存在");
        }

        // 已下架商品仅卖家本人可见
        if (ProductState.STATUS_OFF_SHELF.equals(product.getStatus())) {
            BigInteger currentUserId = currentUserId(request);
            if (currentUserId == null || !currentUserId.equals(product.getSellerId())) {
                throw new BusinessException(ErrCode.CODE_PRODUCT_NOT_FOUND, "商品不存在或已下架");
            }
        }

        User seller = product.getSellerId() == null ? null : userService.getById(product.getSellerId());
        ProductDetailVO detail = ProductDetailVO.from(product, seller);

        // 仅缓存公开在售商品详情，避免下架商品被非卖家经缓存读取；CAS 回填仅在版本未变时写回
        if (backfillCache && ProductState.STATUS_ON_SALE.equals(product.getStatus())) {
            productCacheService.casPutDetail(id, detail, version);
        }
        return detail;
    }

    /**
     * 回源数据库加载商品列表，可选择性回填缓存。
     *
     * @param cacheKey      列表缓存 key 后缀
     * @param kw            归一化关键词
     * @param g             归一化流派
     * @param minP          最低价
     * @param maxP          最高价
     * @param minYear       最早年份
     * @param maxYear       最晚年份
     * @param sort          排序方式
     * @param page          页码
     * @param size          每页条数
     * @param backfillCache 是否回填缓存
     * @return 分页结果
     */
    private PageResult<ProductVO> loadList(String cacheKey, String kw, String g, BigDecimal minP, BigDecimal maxP,
            Integer minYear, Integer maxYear, String sort, int page, int size, boolean backfillCache) {
        // 回源前记录列表缓存全局版本号，用于 CAS 回填（避免回源旧值覆盖并发写的新值）
        long version = backfillCache ? productCacheService.getListVersion() : 0L;

        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Product::getStatus, ProductState.STATUS_ON_SALE);
        if (kw != null) {
            wrapper.and(w -> w.like(Product::getTitle, kw).or().like(Product::getArtist, kw));
        }
        if (g != null) {
            wrapper.eq(Product::getGenre, g);
        }
        if (minP != null) {
            wrapper.ge(Product::getPrice, minP);
        }
        if (maxP != null) {
            wrapper.le(Product::getPrice, maxP);
        }
        if (minYear != null) {
            wrapper.ge(Product::getReleaseYear, minYear);
        }
        if (maxYear != null) {
            wrapper.le(Product::getReleaseYear, maxYear);
        }
        applySort(wrapper, sort);

        Page<Product> pageParam = new Page<>(page, size);
        IPage<Product> result = this.page(pageParam, wrapper);

        List<ProductVO> list = buildProductVOList(result.getRecords());
        PageResult<ProductVO> pageResult = PageResult.of(list, result.getTotal(), page, size);

        if (backfillCache) {
            productCacheService.casPutList(cacheKey, pageResult, version);
        }
        return pageResult;
    }

    /**
     * 短暂休眠（击穿防护重试用），中断时恢复中断标志。
     *
     * @param millis 休眠毫秒数
     */
    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 发布商品。
     *
     * <p>卖家为当前登录用户，初始状态为 ON_SALE、销量为 0；新增商品可能出现在各筛选列表，
     * 成功后清空列表缓存。
     *
     * @param userId  当前登录用户（卖家）ID
     * @param request 发布商品请求参数
     * @return 创建后的商品详情
     */
    @Override
    public ProductDetailVO create(BigInteger userId, ProductRequest request) {
        // 校验并组装可编辑字段
        Product product = validateAndBuild(request);
        product.setSellerId(userId);
        product.setStatus(ProductState.STATUS_ON_SALE);
        product.setSales(0);

        this.save(product);

        // 新增商品可能出现在各筛选列表中，清空列表缓存
        productCacheService.evict(null);

        return buildDetail(product.getId());
    }

    /**
     * 编辑商品（全量更新）。
     *
     * <p>仅本人商品可编辑，否则返回 40301；状态、销量、卖家不可经此接口修改。
     * cover/description 可能为 null，需显式置空（否则 MyBatis-Plus 默认跳过 null 字段）。
     *
     * @param userId  当前登录用户ID
     * @param id      商品ID
     * @param request 编辑商品请求参数（同发布）
     * @return 更新后的商品详情
     */
    @Override
    public ProductDetailVO update(BigInteger userId, BigInteger id, ProductRequest request) {
        // 归属校验：商品存在且属于当前用户
        requireOwnedProduct(id, userId);

        // 校验并组装可编辑字段
        Product fields = validateAndBuild(request);

        // 全量更新可编辑字段；cover/description 可能为 null，需显式置空（否则 MyBatis-Plus 默认跳过 null 字段）
        LambdaUpdateWrapper<Product> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Product::getId, id)
                .set(Product::getTitle, fields.getTitle())
                .set(Product::getArtist, fields.getArtist())
                .set(Product::getGenre, fields.getGenre())
                .set(Product::getReleaseYear, fields.getReleaseYear())
                .set(Product::getPrice, fields.getPrice())
                .set(Product::getStock, fields.getStock())
                .set(Product::getCond, fields.getCond())
                .set(Product::getCover, fields.getCover())
                .set(Product::getDescription, fields.getDescription());
        this.update(wrapper);

        // 详情与列表缓存失效
        productCacheService.evict(id);

        return buildDetail(id);
    }

    /**
     * 上架 / 下架商品。
     *
     * <p>仅本人商品可操作，否则返回 40301。
     *
     * @param userId  当前登录用户ID
     * @param id      商品ID
     * @param request 目标状态请求参数
     * @return 更新后的商品详情
     */
    @Override
    public ProductDetailVO updateStatus(BigInteger userId, BigInteger id, ProductStatusRequest request) {
        // 归属校验：商品存在且属于当前用户
        requireOwnedProduct(id, userId);

        // 状态取值校验
        String status = StringUtils.trimToNull(request.getStatus());
        if (status == null
                || (!ProductState.STATUS_ON_SALE.equals(status) && !ProductState.STATUS_OFF_SHELF.equals(status))) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "商品状态取值非法");
        }

        LambdaUpdateWrapper<Product> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Product::getId, id).set(Product::getStatus, status);
        this.update(wrapper);

        // 详情与列表缓存失效
        productCacheService.evict(id);

        return buildDetail(id);
    }


    /**
     * 校验并组装可编辑字段，校验失败抛出 {@code 40001}。
     *
     * <p>返回的 {@link Product} 仅填充 title/artist/genre/releaseYear/price/stock/cond/cover/description
     * 九个可编辑字段，sellerId/status/sales 等由调用方决定，不在此方法内处理。
     *
     * @param request 商品请求参数
     * @return 填充了可编辑字段的商品实体
     */
    private Product validateAndBuild(ProductRequest request) {
        String title = StringUtils.trimToNull(request.getTitle());
        if (title == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "标题不能为空");
        }
        if (title.length() > TITLE_MAX) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "标题长度不能超过 " + TITLE_MAX + " 个字符");
        }

        String artist = StringUtils.trimToNull(request.getArtist());
        if (artist == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "艺术家不能为空");
        }
        if (artist.length() > ARTIST_MAX) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "艺术家长度不能超过 " + ARTIST_MAX + " 个字符");
        }

        String genre = StringUtils.trimToNull(request.getGenre());
        if (genre == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "流派不能为空");
        }
        if (genre.length() > GENRE_MAX) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "流派长度不能超过 " + GENRE_MAX + " 个字符");
        }

        Integer releaseYear = request.getReleaseYear();
        if (releaseYear == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "发行年份不能为空");
        }
        if (releaseYear < RELEASE_YEAR_MIN || releaseYear > RELEASE_YEAR_MAX) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "发行年份需在 " + RELEASE_YEAR_MIN + " 到 " + RELEASE_YEAR_MAX + " 之间");
        }

        BigDecimal price = parsePrice(request.getPrice());

        Integer stock = request.getStock();
        if (stock == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "库存不能为空");
        }
        if (stock < STOCK_MIN) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "库存至少为 " + STOCK_MIN);
        }

        String cond = StringUtils.trimToNull(request.getCond());
        if (cond == null || !VALID_CONDS.contains(cond)) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "成色取值非法");
        }

        String cover = StringUtils.trimToNull(request.getCover());
        if (cover != null && cover.length() > COVER_MAX) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "封面图 URL 长度不能超过 " + COVER_MAX + " 个字符");
        }

        String description = StringUtils.trimToNull(request.getDescription());
        if (description != null && description.length() > DESCRIPTION_MAX) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "简介长度不能超过 " + DESCRIPTION_MAX + " 个字符");
        }

        Product product = new Product();
        product.setTitle(title);
        product.setArtist(artist);
        product.setGenre(genre);
        product.setReleaseYear(releaseYear);
        product.setPrice(price);
        product.setStock(stock);
        product.setCond(cond);
        product.setCover(cover);
        product.setDescription(description);
        return product;
    }

    /**
     * 解析售价字符串为 BigDecimal，校验非负、小数位与取值范围。
     *
     * @param raw 售价字符串
     * @return 解析后的售价
     */
    private BigDecimal parsePrice(String raw) {
        String value = StringUtils.trimToNull(raw);
        if (value == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "售价不能为空");
        }
        BigDecimal price;
        try {
            price = new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "售价格式不正确");
        }
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "售价不能为负数");
        }
        if (price.scale() > 2) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "售价最多保留两位小数");
        }
        if (price.compareTo(PRICE_MAX) > 0) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "售价超出允许范围");
        }
        return price;
    }

    /**
     * 解析列表接口的可选价格区间参数，空值返回 null，非法值抛 {@code 40001}。
     *
     * @param value 价格字符串
     * @return 解析后的价格，或 null
     */
    private BigDecimal parseOptionalPrice(String value) {
        String v = StringUtils.trimToNull(value);
        if (v == null) {
            return null;
        }
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "价格区间格式不正确");
        }
    }

    /**
     * 按排序方式追加 ORDER BY 子句，并以 id 倒序作为稳定的次级排序，保证分页结果确定。
     *
     * @param wrapper 查询条件
     * @param sort    排序方式
     */
    private void applySort(LambdaQueryWrapper<Product> wrapper, String sort) {
        switch (sort) {
            case "price_asc" -> wrapper.orderByAsc(Product::getPrice);
            case "price_desc" -> wrapper.orderByDesc(Product::getPrice);
            case "sales_desc" -> wrapper.orderByDesc(Product::getSales);
            case "year_desc" -> wrapper.orderByDesc(Product::getReleaseYear);
            case "year_asc" -> wrapper.orderByAsc(Product::getReleaseYear);
            // latest（默认）：按上架时间倒序
            default -> wrapper.orderByDesc(Product::getCreatedAt);
        }
        wrapper.orderByDesc(Product::getId);
    }

    /**
     * 批量查询商品对应的卖家，并聚合为商品列表视图对象。
     *
     * @param products 商品实体列表
     * @return 商品列表视图对象列表
     */
    private List<ProductVO> buildProductVOList(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return Collections.emptyList();
        }
        // 去重收集卖家 ID，批量查询，避免 N+1
        Set<BigInteger> sellerIds = products.stream()
                .map(Product::getSellerId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<BigInteger, User> sellerMap = new HashMap<>();
        if (!sellerIds.isEmpty()) {
            userService.list(new LambdaQueryWrapper<User>().in(User::getId, sellerIds))
                    .forEach(u -> sellerMap.put(u.getId(), u));
        }
        Map<BigInteger, User> finalSellerMap = sellerMap;
        return products.stream()
                .map(p -> ProductVO.from(p, finalSellerMap.get(p.getSellerId())))
                .collect(Collectors.toList());
    }

    /**
     * 重新查询商品与卖家，聚合为商品详情视图对象。
     *
     * @param productId 商品ID
     * @return 商品详情
     */
    private ProductDetailVO buildDetail(BigInteger productId) {
        Product product = this.getById(productId);
        User seller = product == null || product.getSellerId() == null
                ? null : userService.getById(product.getSellerId());
        return ProductDetailVO.from(product, seller);
    }

    /**
     * 归属校验：查询商品，不存在抛 40401，不属于当前用户抛 40301。
     *
     * @param id     商品ID
     * @param userId 当前登录用户ID
     * @return 商品实体
     */
    private Product requireOwnedProduct(BigInteger id, BigInteger userId) {
        Product product = this.getById(id);
        if (product == null) {
            throw new BusinessException(ErrCode.CODE_PRODUCT_NOT_FOUND, "商品不存在");
        }
        if (!userId.equals(product.getSellerId())) {
            throw new BusinessException(ErrCode.CODE_FORBIDDEN, "无权操作该商品");
        }
        return product;
    }

    /**
     * 读取当前登录用户 ID（不新建 session）。
     *
     * @param request 当前请求
     * @return 登录用户 ID，未登录返回 null
     */
    private BigInteger currentUserId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        return (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
    }

}
