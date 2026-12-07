package com.omelette.musicshopbackend.service;


import com.baomidou.mybatisplus.spring.service.IService;
import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.dto.ProductRequest;
import com.omelette.musicshopbackend.dto.ProductStatusRequest;
import com.omelette.musicshopbackend.vo.ProductDetailVO;
import com.omelette.musicshopbackend.vo.ProductVO;
import jakarta.servlet.http.HttpServletRequest;

import java.math.BigInteger;

/**
* @author 20532
* @description 针对表【product(商品表)】的数据库操作Service
* @createDate 2026-12-02 20:45:00
*/
public interface ProductService extends IService<Product> {

    PageResult<ProductVO> list(
            String keyword,
            String genre,
            String minPrice,
            String maxPrice,
            Integer minYear,
            Integer maxYear,
            String sort,
            int page,
            int pageSize);

    ProductDetailVO detail(BigInteger id, HttpServletRequest request);

    /**
     * 发布商品：卖家为当前登录用户，初始状态在售、销量为 0。
     *
     * @param userId  当前登录用户（卖家）ID
     * @param request 发布商品请求参数
     * @return 创建后的商品详情
     */
    ProductDetailVO create(BigInteger userId, ProductRequest request);

    /**
     * 编辑商品（全量更新可编辑字段，仅本人商品可操作）。
     *
     * @param userId  当前登录用户ID
     * @param id      商品ID
     * @param request 编辑商品请求参数（同发布）
     * @return 更新后的商品详情
     */
    ProductDetailVO update(BigInteger userId, BigInteger id, ProductRequest request);

    /**
     * 上架 / 下架商品（仅本人商品可操作）。
     *
     * @param userId  当前登录用户ID
     * @param id      商品ID
     * @param request 目标状态请求参数
     * @return 更新后的商品详情
     */
    ProductDetailVO updateStatus(BigInteger userId, BigInteger id, ProductStatusRequest request);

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
    PageResult<ProductVO> listBySeller(BigInteger sellerId, int page, int pageSize, HttpServletRequest request);
}
