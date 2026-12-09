package com.omelette.musicshopbackend.controller;

import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.dto.NaturalSearchRequest;
import com.omelette.musicshopbackend.dto.ProductRequest;
import com.omelette.musicshopbackend.dto.ProductStatusRequest;
import com.omelette.musicshopbackend.service.NaturalSearchService;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.NaturalSearchResult;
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

import java.math.BigInteger;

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
 * <p>控制器仅负责从 session 读取登录用户并转发到服务层，业务逻辑、参数校验、归属校验与
 * 缓存失效均在 {@link ProductService} 中完成。
 */
@RestController
@RequestMapping("/products")
public class ProductController {

    /** 商品业务服务 */
    @Autowired
    private ProductService productService;

    /** 自然语言搜索服务（LLM 解析搜索意图） */
    @Autowired
    private NaturalSearchService naturalSearchService;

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
        return Response.ok(productService.list(
                keyword,
                genre,
                minPrice,
                maxPrice,
                minYear,
                maxYear,
                sort,
                page,
                pageSize
        ));
    }

    /**
     * 自然语言搜索：把用户的一句话（如「90 年代古典乐 CD，100 元以内」）解析成
     * 结构化筛选条件，复用 {@link #list} 的搜索逻辑返回结果。
     *
     * @param request 自然语言搜索请求（query + 可选分页参数）
     * @return 解析出的筛选条件 + 搜索结果
     */
    @PostMapping("/search")
    public Response<NaturalSearchResult> naturalSearch(@RequestBody NaturalSearchRequest request) {
        int page = request.getPage() == null ? 1 : request.getPage();
        int pageSize = request.getPageSize() == null ? 12 : request.getPageSize();
        return Response.ok(naturalSearchService.search(request.getQuery(), page, pageSize));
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
        return Response.ok(productService.detail(id, request));
    }

    /**
     * 发布商品。
     *
     * @param request 发布商品请求参数
     * @param session 当前会话，用于获取登录用户ID
     * @return 创建后的商品详情
     */
    @RequireLogin
    @PostMapping
    public Response<ProductDetailVO> create(@RequestBody ProductRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(productService.create(userId, request));
    }

    /**
     * 编辑商品（全量更新，仅本人商品可操作）。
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
        return Response.ok(productService.update(userId, id, request));
    }

    /**
     * 上架 / 下架商品（仅本人商品可操作）。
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
        return Response.ok(productService.updateStatus(userId, id, request));
    }

}
