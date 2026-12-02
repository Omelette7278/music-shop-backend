package com.omelette.musicshopbackend.domain;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Date;

/**
 * 订单主表
 * @TableName order
 */
@TableName(value ="orders")
@Data
public class Order {
    /**
     * 订单内部ID
     */
    @TableId(type = IdType.AUTO)
    private BigInteger id;

    /**
     * 订单号（业务唯一）
     */
    private String orderNo;

    /**
     * 买家用户ID
     */
    private BigInteger buyerId;

    /**
     * 卖家用户ID
     */
    private BigInteger sellerId;

    /**
     * 订单总金额
     */
    private BigDecimal totalAmount;

    /**
     * 订单状态
     */
    private String status;

    /**
     * 收货地址字符串
     */
    private String address;

    /**
     * 下单时间
     */
    private Date createdAt;

    /**
     * 更新时间
     */
    private Date updatedAt;

    /**
     * 逻辑删除标记
     */
    @TableLogic
    private Integer isDeleted;
}
