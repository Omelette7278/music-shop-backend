package com.omelette.musicshopbackend.domain;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Date;

/**
 * 订单明细表（商品快照）
 * @TableName orderItem
 */
@TableName(value ="order_items")
@Data
public class OrderItem {
    /**
     * 明细ID
     */
    @TableId(type = IdType.AUTO)
    private BigInteger id;

    /**
     * 所属订单ID
     */
    private BigInteger orderId;

    /**
     * 商品ID（关联）
     */
    private BigInteger productId;

    /**
     * 商品标题快照
     */
    private String title;

    /**
     * 艺术家快照
     */
    private String artist;

    /**
     * 成交单价快照
     */
    private BigDecimal price;

    /**
     * 购买数量
     */
    private Integer quantity;

    /**
     * 小计 = price * quantity
     */
    private BigDecimal subtotal;

    /**
     * 创建时间
     */
    private Date createdAt;

    /**
     * 逻辑删除标记
     */
    @TableLogic
    private Integer isDeleted;
}
