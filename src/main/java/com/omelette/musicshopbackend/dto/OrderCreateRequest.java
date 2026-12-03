package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 结算下单请求参数。
 *
 * <p>对应 {@code POST /orders} 的请求体，仅含收货地址一个字段。
 * 后端读取当前登录用户的购物车，按卖家拆单生成订单，故无需前端传递商品明细。
 */
@Data
public class OrderCreateRequest {

    /** 收货地址字符串，必填，长度 1-255 */
    private String address;
}
