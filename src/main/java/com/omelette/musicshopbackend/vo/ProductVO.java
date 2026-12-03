package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.Product;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;

/**
 * 商品公开信息视图对象。
 *
 * <p>用于对外返回商品的基础信息，价格以字符串形式返回（避免前端浮点精度误差），
 * 不包含 {@code updatedAt}、{@code isDeleted} 等内部管理字段，实现最小暴露。
 */
@Data
public class ProductVO {

    /** 商品ID */
    private BigInteger id;

    /** 卖家用户ID */
    private BigInteger sellerId;

    /** 标题 */
    private String title;

    /** 艺术家/歌手 */
    private String artist;

    /** 流派 */
    private String genre;

    /** 发行年份 */
    private Integer releaseYear;

    /** 售价（字符串形式，如 "59.00"） */
    private String price;

    /** 库存数量 */
    private Integer stock;

    /** 成色 */
    private String cond;

    /** 封面图 URL */
    private String cover;

    /** 简介 */
    private String description;

    /** 累计销量 */
    private Integer sales;

    /** 商品状态（ON_SALE / OFF_SHELF） */
    private String status;

    /** 创建时间 */
    private Date createdAt;

    /**
     * 将商品实体转换为公开信息视图对象。
     *
     * @param product 商品实体
     * @return 脱敏后的商品公开信息视图对象
     */
    public static ProductVO from(Product product) {
        ProductVO vo = new ProductVO();
        vo.setId(product.getId());
        vo.setSellerId(product.getSellerId());
        vo.setTitle(product.getTitle());
        vo.setArtist(product.getArtist());
        vo.setGenre(product.getGenre());
        vo.setReleaseYear(product.getReleaseYear());
        // 金额统一以字符串返回，避免前端浮点精度误差（CLAUDE.md §1.1）
        vo.setPrice(product.getPrice() == null ? null : product.getPrice().toPlainString());
        vo.setStock(product.getStock());
        vo.setCond(product.getCond());
        vo.setCover(product.getCover());
        vo.setDescription(product.getDescription());
        vo.setSales(product.getSales());
        vo.setStatus(product.getStatus());
        vo.setCreatedAt(product.getCreatedAt());
        return vo;
    }
}
