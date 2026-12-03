package com.omelette.musicshopbackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.dto.ProductRequest;
import com.omelette.musicshopbackend.dto.ProductStatusRequest;
import com.omelette.musicshopbackend.service.ProductCacheService;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.utils.StringUtils;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.ProductDetailVO;
import com.omelette.musicshopbackend.vo.ProductVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 商品控制器，提供商品展示 / 搜索 / 发布 / 编辑 / 上下架接口：
 * <ul>
 *     <li>{@code GET /products} —— 商品列表（搜索/筛选/排序，仅返回在售商品）</li>
 *     <li>{@code GET /products/{id}} —— 商品详情（下架商品仅卖家可见）</li>
 *     <li>{@code POST /products} —— 发布商品（登录）</li>
 *     <li>{@code PUT /products/{id}} —— 编辑商品（登录 + 归属校验）</li>
 *     <li>{@code PATCH /products/{id}/status} —— 上架/下架（登录 + 归属校验）</li>
 * </ul>
 *
 * <p>列表与详情接口使用 Redis 读缓存（Cache-Aside），写操作后统一失效缓存。
 */
@RestController
@RequestMapping("/products")
public class ProductController {

    /** 参数错误业务码（40001 / 100 -> HTTP 400） */
    private static final int CODE_BAD_REQUEST = 40001;

    /** 无权操作该商品业务码（40301 / 100 -> HTTP 403） */
    private static final int CODE_FORBIDDEN = 40301;

    /** 商品不存在或已下架业务码（40401 / 100 -> HTTP 404） */
    private static final int CODE_PRODUCT_NOT_FOUND = 40401;

    /** 每页条数上限，与分页约定 CLAUDE.md §1.3 保持一致 */
    private static final int MAX_PAGE_SIZE = 24;

    /** 商品状态：在售 */
    private static final String STATUS_ON_SALE = "ON_SALE";

    /** 商品状态：已下架 */
    private static final String STATUS_OFF_SHELF = "OFF_SHELF";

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

    /** 商品业务服务 */
    @Autowired
    private ProductService productService;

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
    @GetMapping
    public Response<PageResult<ProductVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String minPrice,
            @RequestParam(required = false) String maxPrice,
            @RequestParam(required = false) Integer minYear,
            @RequestParam(required = false) Integer maxYear,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int pageSize) {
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
        String cacheKey = buildListCacheKey(kw, g, minP, maxP, minYear, maxYear, normalizedSort, currentPage, size);

        // Cache-Aside：先读缓存，命中直接返回
        PageResult<ProductVO> cached = productCacheService.getList(cacheKey);
        if (cached != null) {
            return Response.ok(cached);
        }

        // 构造查询条件：仅返回在售商品
        LambdaQueryWrapper<Product> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Product::getStatus, STATUS_ON_SALE);
        if (kw != null) {
            // 标题或艺术家模糊匹配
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
        applySort(wrapper, normalizedSort);

        Page<Product> pageParam = new Page<>(currentPage, size);
        IPage<Product> result = productService.page(pageParam, wrapper);

        // 批量查询卖家信息，聚合进 VO
        List<ProductVO> list = buildProductVOList(result.getRecords());
        PageResult<ProductVO> pageResult = PageResult.of(list, result.getTotal(), currentPage, size);

        // 回填缓存（写失败由 ProductCacheService 内部静默降级）
        productCacheService.putList(cacheKey, pageResult);
        return Response.ok(pageResult);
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
    @GetMapping("/{id}")
    public Response<ProductDetailVO> detail(@PathVariable BigInteger id, HttpServletRequest request) {
        // Cache-Aside：先读缓存，命中直接返回（缓存仅存公开在售商品详情）
        ProductDetailVO cached = productCacheService.getDetail(id);
        if (cached != null) {
            return Response.ok(cached);
        }

        Product product = productService.getById(id);
        if (product == null) {
            throw new BusinessException(CODE_PRODUCT_NOT_FOUND, "商品不存在");
        }

        // 已下架商品仅卖家本人可见
        if (STATUS_OFF_SHELF.equals(product.getStatus())) {
            BigInteger currentUserId = currentUserId(request);
            if (currentUserId == null || !currentUserId.equals(product.getSellerId())) {
                throw new BusinessException(CODE_PRODUCT_NOT_FOUND, "商品不存在或已下架");
            }
        }

        User seller = product.getSellerId() == null ? null : userService.getById(product.getSellerId());
        ProductDetailVO detail = ProductDetailVO.from(product, seller);

        // 仅缓存公开在售商品详情，避免下架商品被非卖家经缓存读取
        if (STATUS_ON_SALE.equals(product.getStatus())) {
            productCacheService.putDetail(id, detail);
        }
        return Response.ok(detail);
    }

    /**
     * 发布商品。
     *
     * <p>卖家为当前登录用户，初始状态为 ON_SALE、销量为 0。
     *
     * @param request 发布商品请求参数
     * @param session 当前会话，用于获取登录用户ID
     * @return 创建后的商品详情
     */
    @RequireLogin
    @PostMapping
    public Response<ProductDetailVO> create(@RequestBody ProductRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);

        // 校验并组装可编辑字段
        Product product = validateAndBuild(request);
        product.setSellerId(userId);
        product.setStatus(STATUS_ON_SALE);
        product.setSales(0);

        productService.save(product);

        // 新增商品可能出现在各筛选列表中，清空列表缓存
        productCacheService.evict(null);

        User seller = userService.getById(userId);
        Product created = productService.getById(product.getId());
        return Response.ok(ProductDetailVO.from(created, seller));
    }

    /**
     * 编辑商品（全量更新）。
     *
     * <p>仅本人商品可编辑，否则返回 40301。状态、销量、卖家不可经此接口修改。
     *
     * @param id      商品ID
     * @param request 编辑商品请求参数（同发布）
     * @param session 当前会话
     * @return 更新后的商品详情
     */
    @RequireLogin
    @PutMapping("/{id}")
    public Response<ProductDetailVO> update(@PathVariable BigInteger id, @RequestBody ProductRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);

        // 归属校验：商品存在且属于当前用户
        Product existing = requireOwnedProduct(id, userId);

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
        productService.update(wrapper);

        // 详情与列表缓存失效
        productCacheService.evict(id);

        User seller = userService.getById(userId);
        Product updated = productService.getById(id);
        return Response.ok(ProductDetailVO.from(updated, seller));
    }

    /**
     * 上架 / 下架商品。
     *
     * <p>仅本人商品可操作，否则返回 40301。
     *
     * @param id      商品ID
     * @param request 目标状态请求参数
     * @param session 当前会话
     * @return 更新后的商品详情
     */
    @RequireLogin
    @PatchMapping("/{id}/status")
    public Response<ProductDetailVO> updateStatus(@PathVariable BigInteger id, @RequestBody ProductStatusRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);

        // 归属校验：商品存在且属于当前用户
        requireOwnedProduct(id, userId);

        // 状态取值校验
        String status = StringUtils.trimToNull(request.getStatus());
        if (status == null || (!STATUS_ON_SALE.equals(status) && !STATUS_OFF_SHELF.equals(status))) {
            throw new BusinessException(CODE_BAD_REQUEST, "商品状态取值非法");
        }

        LambdaUpdateWrapper<Product> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(Product::getId, id).set(Product::getStatus, status);
        productService.update(wrapper);

        // 详情与列表缓存失效
        productCacheService.evict(id);

        User seller = userService.getById(userId);
        Product updated = productService.getById(id);
        return Response.ok(ProductDetailVO.from(updated, seller));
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
            throw new BusinessException(CODE_BAD_REQUEST, "标题不能为空");
        }
        if (title.length() > TITLE_MAX) {
            throw new BusinessException(CODE_BAD_REQUEST, "标题长度不能超过 " + TITLE_MAX + " 个字符");
        }

        String artist = StringUtils.trimToNull(request.getArtist());
        if (artist == null) {
            throw new BusinessException(CODE_BAD_REQUEST, "艺术家不能为空");
        }
        if (artist.length() > ARTIST_MAX) {
            throw new BusinessException(CODE_BAD_REQUEST, "艺术家长度不能超过 " + ARTIST_MAX + " 个字符");
        }

        String genre = StringUtils.trimToNull(request.getGenre());
        if (genre == null) {
            throw new BusinessException(CODE_BAD_REQUEST, "流派不能为空");
        }
        if (genre.length() > GENRE_MAX) {
            throw new BusinessException(CODE_BAD_REQUEST, "流派长度不能超过 " + GENRE_MAX + " 个字符");
        }

        Integer releaseYear = request.getReleaseYear();
        if (releaseYear == null) {
            throw new BusinessException(CODE_BAD_REQUEST, "发行年份不能为空");
        }
        if (releaseYear < RELEASE_YEAR_MIN || releaseYear > RELEASE_YEAR_MAX) {
            throw new BusinessException(CODE_BAD_REQUEST, "发行年份需在 " + RELEASE_YEAR_MIN + " 到 " + RELEASE_YEAR_MAX + " 之间");
        }

        BigDecimal price = parsePrice(request.getPrice());

        Integer stock = request.getStock();
        if (stock == null) {
            throw new BusinessException(CODE_BAD_REQUEST, "库存不能为空");
        }
        if (stock < STOCK_MIN) {
            throw new BusinessException(CODE_BAD_REQUEST, "库存至少为 " + STOCK_MIN);
        }

        String cond = StringUtils.trimToNull(request.getCond());
        if (cond == null || !VALID_CONDS.contains(cond)) {
            throw new BusinessException(CODE_BAD_REQUEST, "成色取值非法");
        }

        String cover = StringUtils.trimToNull(request.getCover());
        if (cover != null && cover.length() > COVER_MAX) {
            throw new BusinessException(CODE_BAD_REQUEST, "封面图 URL 长度不能超过 " + COVER_MAX + " 个字符");
        }

        String description = StringUtils.trimToNull(request.getDescription());
        if (description != null && description.length() > DESCRIPTION_MAX) {
            throw new BusinessException(CODE_BAD_REQUEST, "简介长度不能超过 " + DESCRIPTION_MAX + " 个字符");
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
            throw new BusinessException(CODE_BAD_REQUEST, "售价不能为空");
        }
        BigDecimal price;
        try {
            price = new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new BusinessException(CODE_BAD_REQUEST, "售价格式不正确");
        }
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(CODE_BAD_REQUEST, "售价不能为负数");
        }
        if (price.scale() > 2) {
            throw new BusinessException(CODE_BAD_REQUEST, "售价最多保留两位小数");
        }
        if (price.compareTo(PRICE_MAX) > 0) {
            throw new BusinessException(CODE_BAD_REQUEST, "售价超出允许范围");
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
            throw new BusinessException(CODE_BAD_REQUEST, "价格区间格式不正确");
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
     * 归属校验：查询商品，不存在抛 40401，不属于当前用户抛 40301。
     *
     * @param id     商品ID
     * @param userId 当前登录用户ID
     * @return 商品实体
     */
    private Product requireOwnedProduct(BigInteger id, BigInteger userId) {
        Product product = productService.getById(id);
        if (product == null) {
            throw new BusinessException(CODE_PRODUCT_NOT_FOUND, "商品不存在");
        }
        if (!userId.equals(product.getSellerId())) {
            throw new BusinessException(CODE_FORBIDDEN, "无权操作该商品");
        }
        return product;
    }

    /**
     * 构造列表缓存 key 后缀：对归一化后的查询参数做 MD5（UUID v3 基于 MD5），
     * 使用不可见分隔符避免参数内容之间的歧义碰撞。
     */
    private String buildListCacheKey(String keyword, String genre, BigDecimal minPrice, BigDecimal maxPrice,
            Integer minYear, Integer maxYear, String sort, int page, int pageSize) {
        String canonical = String.join("\u001F",
                nvl(keyword), nvl(genre),
                minPrice == null ? "" : minPrice.toPlainString(),
                maxPrice == null ? "" : maxPrice.toPlainString(),
                nvl(minYear), nvl(maxYear),
                nvl(sort),
                String.valueOf(page), String.valueOf(pageSize));
        return UUID.nameUUIDFromBytes(canonical.getBytes(StandardCharsets.UTF_8)).toString();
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

    /**
     * null 转空字符串，用于缓存 key 拼接。
     */
    private String nvl(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
