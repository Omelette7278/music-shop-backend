package com.omelette.musicshopbackend.dto;

import lombok.Data;

import java.math.BigInteger;

/**
 * 加入购物车请求参数。
 *
 * <p>对应 {@code POST /cart/items} 的请求体。同一用户对同一商品仅保留一条购物车记录，
 * 重复加购时数量合并，合并后若超出商品库存由服务端返回 40902（CLAUDE.md §3.4）。
 */
@Data
public class CartAddRequest {

    /** 商品ID，必填 */
    private BigInteger productId;

    /** 加购数量，必填，≥ 1 */
    private Integer quantity;
}
