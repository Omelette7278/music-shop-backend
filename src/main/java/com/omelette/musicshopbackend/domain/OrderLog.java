package com.omelette.musicshopbackend.domain;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;

/**
 * 订单状态流转审计日志表（触发器写入）
 * @TableName orderLog
 */
@TableName(value ="order_log")
@Data
public class OrderLog {
    /**
     * 日志ID
     */
    @TableId(type = IdType.AUTO)
    private BigInteger id;

    /**
     * 订单ID
     */
    private BigInteger orderId;

    /**
     * 变更前状态
     */
    private String fromStatus;

    /**
     * 变更后状态
     */
    private String toStatus;

    /**
     * 操作者（buyer/seller/system）
     */
    private String operator;

    /**
     * 变更时间
     */
    private Date createdAt;

    /**
     * 逻辑删除标记
     */
    @TableLogic
    private Integer isDeleted;
}
