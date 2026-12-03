package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.Order;
import com.omelette.musicshopbackend.domain.User;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;
import java.util.List;

/**
 * 订单详情视图对象。
 *
 * <p>在订单摘要基础上聚合买家、卖家摘要与订单明细列表。
 * 买家/卖家摘要复用 {@link SellerVO} 结构（仅含 id/nickname/avatar，作为轻量用户摘要）。
 * 金额以字符串形式返回，避免前端浮点精度误差（CLAUDE.md §1.1）。
 */
@Data
public class OrderDetailVO {

    /** 订单ID */
    private BigInteger id;

    /** 订单号（业务唯一） */
    private String orderNo;

    /** 买家摘要（复用 SellerVO 的轻量用户结构） */
    private SellerVO buyer;

    /** 卖家摘要 */
    private SellerVO seller;

    /** 订单状态 */
    private String status;

    /** 订单总金额（字符串形式） */
    private String totalAmount;

    /** 收货地址字符串 */
    private String address;

    /** 下单时间 */
    private Date createdAt;

    /** 支付截止时间（下单时间 + 10 分钟），用于前端展示「请尽快支付」倒计时提醒；超时未支付将自动取消并回补库存 */
    private Date payDeadline;

    /** 订单明细列表（商品快照） */
    private List<OrderItemVO> items;

    /**
     * 组装订单详情视图对象。
     *
     * @param order 订单实体
     * @param buyer 买家用户实体，可为 null
     * @param seller 卖家用户实体，可为 null
     * @param items 订单明细视图列表
     * @return 订单详情视图对象
     */
    public static OrderDetailVO of(Order order, User buyer, User seller, List<OrderItemVO> items) {
        OrderDetailVO vo = new OrderDetailVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setBuyer(SellerVO.from(buyer));
        vo.setSeller(SellerVO.from(seller));
        vo.setStatus(order.getStatus());
        // 金额统一以字符串返回，避免前端浮点精度误差（CLAUDE.md §1.1）
        vo.setTotalAmount(order.getTotalAmount() == null ? null : order.getTotalAmount().toPlainString());
        vo.setAddress(order.getAddress());
        vo.setCreatedAt(order.getCreatedAt());
        vo.setItems(items);
        return vo;
    }
}
