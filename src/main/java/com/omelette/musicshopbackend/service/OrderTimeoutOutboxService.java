package com.omelette.musicshopbackend.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.omelette.musicshopbackend.domain.OrderTimeoutOutbox;

import java.math.BigInteger;
import java.util.Date;
import java.util.List;

/**
 * 针对表【order_timeout_outbox(订单超时取消本地消息表)】的数据库操作 Service。
 *
 * <p>实现 Transactional Outbox 的「写消息」半边：下单事务内原子记录待投递消息，
 * relay 从表中读取并投递，投递确认后置为 {@code SENT}。
 */
public interface OrderTimeoutOutboxService extends IService<OrderTimeoutOutbox> {

    /**
     * 记录一条待投递的超时取消消息（在下单事务内调用，与订单创建原子一致）。
     *
     * @param orderId   待取消订单ID
     * @param deliverAt 目标投递时间（= 订单支付截止时间）
     */
    void savePending(BigInteger orderId, Date deliverAt);

    /**
     * 查询「已到期、待投递」的消息（{@code deliver_at <= 当前时间} 且未投递）。
     *
     * <p>这里的「延迟」由 {@code deliver_at} 字段承载：relay 只投递已到期的记录，
     * 未到期的留在 {@code PENDING} 下轮再查，从而把「10 分钟延迟」锚定到订单支付截止时间，
     * 无需依赖 broker 的延迟队列能力（Spring AMQP 4.x 的 AMQP 1.0 客户端不再提供 DLX+TTL）。
     *
     * @param limit 本次最多取出的条数
     * @return 已到期待投递消息列表（按目标投递时间升序，先到期的先投递）
     */
    List<OrderTimeoutOutbox> listDue(int limit);

    /**
     * 标记为已投递（publisher confirm 确认 broker 已持久化后调用）。
     *
     * @param id 消息ID
     */
    void markSent(BigInteger id);

    /**
     * 投递失败（confirm 未确认 / 异常），累加重试次数，保留 {@code PENDING} 供下轮重试。
     *
     * @param id 消息ID
     */
    void markPublishFailed(BigInteger id);
}
