package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 发布/编辑商品请求参数。
 *
 * <p>对应 {@code POST /products} 与 {@code PUT /products/{id}} 的请求体。
 * 价格以字符串形式接收（避免前端浮点精度误差），由服务端解析为 {@link java.math.BigDecimal}。
 */
@Data
public class ProductRequest {

    /** 标题，必填，长度 1-128 */
    private String title;

    /** 艺术家/歌手，必填，长度 1-64 */
    private String artist;

    /** 流派（英文码，开放分类），必填 */
    private String genre;

    /** 发行年份，必填，范围 1900-2100 */
    private Integer releaseYear;

    /** 售价（字符串，如 "59.00"），必填，≥ 0 */
    private String price;

    /** 库存数量，必填，≥ 1 */
    private Integer stock;

    /** 成色：NEW/LIKE_NEW/LIGHTLY_USED/HEAVILY_USED */
    private String cond;

    /** 封面图 URL，可选 */
    private String cover;

    /** 简介，可选，长度 ≤ 1000 */
    private String description;
}
