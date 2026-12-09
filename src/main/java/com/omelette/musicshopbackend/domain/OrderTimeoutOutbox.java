package com.omelette.musicshopbackend.domain;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;

/**
 * 订单超时取消「本地消息表」（Transactional Outbox）。
 *
 * <p>下单事务内与订单创建**原子**写入一条待投递记录，由 {@code OrderTimeoutMessageRelay}
 * 异步投递到 RabbitMQ 延迟队列；只有收到 broker 的 publisher confirm 后才把状态置为
 * {@code SENT}。这样即便「下单成功但发消息失败」，记录仍保留为 {@code PENDING}，下一轮
 * relay 会重试，保证「订单已创建」与「超时取消消息最终必达」一致（详见 TODO.md P0）。
 */
@TableName(value = "order_timeout_outbox")
@Data
public class OrderTimeoutOutbox {

    /** 消息ID */
    @TableId(type = IdType.AUTO)
    private BigInteger id;

    /** 待取消的订单ID */
    private BigInteger orderId;

    /** 目标投递时间（= 订单支付截止时间 payDeadline = createdAt + 10min） */
    private Date deliverAt;

    /** 投递状态：PENDING（待投递）/ SENT（已投递） */
    private String status;

    /** 投递重试次数（publisher confirm 未确认/异常时累加） */
    private Integer retryCount;

    /** 创建时间 */
    private Date createdAt;

    /** 更新时间 */
    private Date updatedAt;

    /** 逻辑删除标记 */
    @TableLogic
    private Integer isDeleted;
}
