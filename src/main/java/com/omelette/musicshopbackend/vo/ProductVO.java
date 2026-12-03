package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.domain.User;
import lombok.Data;

import java.math.BigInteger;

/**
 * 商品列表项视图对象。
 *
 * <p>用于对外返回商品的基础信息与卖家摘要，价格以字符串形式返回（避免前端浮点精度误差），
 * 不含简介（简介仅在详情 {@link ProductDetailVO} 中返回）、updatedAt、isDeleted 等内部字段。
 */
@Data
public class ProductVO {

    /** 商品ID */
    private BigInteger id;

    /** 标题 */
    private String title;

    /** 艺术家/歌手 */
    private String artist;

    /** 流派（英文码，开放分类） */
    private String genre;

    /** 发行年份 */
    private Integer releaseYear;

    /** 售价（字符串形式，如 "59.00"） */
    private String price;

    /** 成色 */
    private String cond;

    /** 封面图 URL */
    private String cover;

    /** 库存数量 */
    private Integer stock;

    /** 累计销量 */
    private Integer sales;

    /** 商品状态（ON_SALE / OFF_SHELF） */
    private String status;

    /** 卖家摘要 */
    private SellerVO seller;

    /**
     * 填充商品公开字段（不含简介），供本类及子类 {@link ProductDetailVO} 复用。
     *
     * @param product 商品实体
     * @param seller  卖家用户实体，可为 null
     */
    protected void populate(Product product, User seller) {
        this.id = product.getId();
        this.title = product.getTitle();
        this.artist = product.getArtist();
        this.genre = product.getGenre();
        this.releaseYear = product.getReleaseYear();
        // 金额统一以字符串返回，避免前端浮点精度误差（CLAUDE.md §1.1）
        this.price = product.getPrice() == null ? null : product.getPrice().toPlainString();
        this.cond = product.getCond();
        this.cover = product.getCover();
        this.stock = product.getStock();
        this.sales = product.getSales();
        this.status = product.getStatus();
        this.seller = SellerVO.from(seller);
    }

    /**
     * 将商品实体与卖家转换为商品列表项视图对象。
     *
     * @param product 商品实体
     * @param seller  卖家用户实体，可为 null
     * @return 商品列表项视图对象
     */
    public static ProductVO from(Product product, User seller) {
        ProductVO vo = new ProductVO();
        vo.populate(product, seller);
        return vo;
    }
}
