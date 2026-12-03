package com.omelette.musicshopbackend.vo;

import lombok.Data;

import java.util.List;

/**
 * 结算下单结果视图对象。
 *
 * <p>对应 {@code POST /orders} 的响应数据：按卖家拆单后生成的订单列表及其数量。
 */
@Data
public class OrderCreateResultVO {

    /** 本次结算生成的订单列表（每个卖家一条订单） */
    private List<OrderVO> orders;

    /** 生成的订单数量 */
    private int count;
}
