package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 修改购物车条目数量请求参数。
 *
 * <p>对应 {@code PUT /cart/items/{id}} 的请求体，仅含目标数量字段。
 */
@Data
public class CartUpdateRequest {

    /** 目标数量，必填，≥ 1，且不超过商品当前库存 */
    private Integer quantity;
}
