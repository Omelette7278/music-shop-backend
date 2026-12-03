package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 上架/下架请求参数。
 *
 * <p>对应 {@code PATCH /products/{id}/status} 的请求体，仅含目标状态字段。
 */
@Data
public class ProductStatusRequest {

    /** 目标商品状态：ON_SALE / OFF_SHELF */
    private String status;
}
