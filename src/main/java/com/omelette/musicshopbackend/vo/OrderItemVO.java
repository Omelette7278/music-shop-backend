package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.OrderItem;
import lombok.Data;

import java.math.BigInteger;

/**
 * 订单明细视图对象。
 *
 * <p>订单明细直接读取下单时的商品快照（{@code title/artist/price}），
 * 不随商品后续编辑/改价/下架而变化（CLAUDE.md §6.3 快照解耦）。
 * 金额以字符串形式返回，避免前端浮点精度误差（CLAUDE.md §1.1）。
 */
@Data
public class OrderItemVO {

    /** 明细ID */
    private BigInteger id;

    /** 商品ID（关联，供前端跳转详情） */
    private BigInteger productId;

    /** 商品标题快照 */
    private String title;

    /** 艺术家快照 */
    private String artist;

    /** 成交单价快照（字符串形式，如 "59.00"） */
    private String price;

    /** 购买数量 */
    private Integer quantity;

    /** 小计 = 单价 × 数量（字符串形式，如 "118.00"） */
    private String subtotal;

    /**
     * 将订单明细实体转换为视图对象。
     *
     * @param item 订单明细实体
     * @return 订单明细视图对象
     */
    public static OrderItemVO from(OrderItem item) {
        OrderItemVO vo = new OrderItemVO();
        vo.setId(item.getId());
        vo.setProductId(item.getProductId());
        vo.setTitle(item.getTitle());
        vo.setArtist(item.getArtist());
        // 金额统一以字符串返回，避免前端浮点精度误差（CLAUDE.md §1.1）
        vo.setPrice(item.getPrice() == null ? null : item.getPrice().toPlainString());
        vo.setQuantity(item.getQuantity());
        vo.setSubtotal(item.getSubtotal() == null ? null : item.getSubtotal().toPlainString());
        return vo;
    }
}
