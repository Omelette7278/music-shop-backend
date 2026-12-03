package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.Order;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;

/**
 * 订单列表项视图对象。
 *
 * <p>用于订单列表（{@code GET /orders}）与下单结果（{@code POST /orders}）中返回的订单摘要，
 * 金额以字符串形式返回，避免前端浮点精度误差（CLAUDE.md §1.1）。
 */
@Data
public class OrderVO {

    /** 订单ID */
    private BigInteger id;

    /** 订单号（业务唯一，如 "20261116130000A1B2C3"） */
    private String orderNo;

    /** 买家用户ID */
    private BigInteger buyerId;

    /** 卖家用户ID */
    private BigInteger sellerId;

    /** 订单状态（PENDING_PAYMENT/PAID/SHIPPED/COMPLETED/CANCELED） */
    private String status;

    /** 订单总金额（字符串形式，如 "118.00"） */
    private String totalAmount;

    /** 收货地址字符串 */
    private String address;

    /** 下单时间 */
    private Date createdAt;

    /** 支付截止时间（下单时间 + 10 分钟），用于前端展示「请尽快支付」倒计时提醒；超时未支付将自动取消并回补库存 */
    private Date payDeadline;

    /**
     * 将订单实体转换为列表项视图对象。
     *
     * @param order 订单实体
     * @return 订单列表项视图对象
     */
    public static OrderVO from(Order order) {
        OrderVO vo = new OrderVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setBuyerId(order.getBuyerId());
        vo.setSellerId(order.getSellerId());
        vo.setStatus(order.getStatus());
        // 金额统一以字符串返回，避免前端浮点精度误差（CLAUDE.md §1.1）
        vo.setTotalAmount(order.getTotalAmount() == null ? null : order.getTotalAmount().toPlainString());
        vo.setAddress(order.getAddress());
        vo.setCreatedAt(order.getCreatedAt());
        return vo;
    }
}
