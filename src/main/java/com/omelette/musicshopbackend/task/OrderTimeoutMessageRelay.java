package com.omelette.musicshopbackend.task;

import com.omelette.musicshopbackend.config.OrderTimeoutMqConfig;
import com.omelette.musicshopbackend.domain.OrderTimeoutOutbox;
import com.omelette.musicshopbackend.service.OrderTimeoutOutboxService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.client.AmqpClient;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 本地消息表（Outbox）投递器：把 {@code order_timeout_outbox} 中「已到期」的记录投递到
 * RabbitMQ，由消费者幂等地取消订单并回补库存（替换原先 30 秒轮询扫描订单）。
 *
 * <p>设计要点（对应「MQ 的坑」）：
 * <ul>
 *     <li><b>消息不丢（生产者侧）</b>：消息先随下单事务落库（outbox），relay 投递并等待 broker
 *         确认（{@code CompletableFuture<Boolean>} 为 accept/nack），只有确认成功才置 {@code SENT}；
 *         失败保留 {@code PENDING} 并累加重试次数，下轮重试 —— 消息最终必达。</li>
 *     <li><b>延迟锚定</b>：仅投递 {@code deliver_at <= now} 的记录，把「10 分钟延迟」锚定到订单
 *         自己的支付截止时间，而非投递时刻；已到期立即投递，未到期留待下轮。</li>
 *     <li><b>重复投递</b>：confirm 超时误判可能导致同一条消息投递两次，但消费者侧的状态机抢占
 *         （{@code WHERE status=PENDING_PAYMENT}）保证只有一次生效。</li>
 * </ul>
 */
@Slf4j
@Component
public class OrderTimeoutMessageRelay {

    /** 扫描间隔（毫秒）：每 5 秒检查一次是否存在已到期、待投递的消息 */
    private static final long SCAN_INTERVAL_MILLIS = 5_000L;

    /** 单批最多投递条数 */
    private static final int BATCH_SIZE = 100;

    /** 等待 broker 确认（accept/nack）的超时（毫秒） */
    private static final long CONFIRM_TIMEOUT_MILLIS = 5_000L;

    /** 本地消息表服务 */
    @Autowired
    private OrderTimeoutOutboxService outboxService;

    /** AMQP 客户端（Spring Boot 自动配置，发送并返回确认 future） */
    @Autowired
    private AmqpClient amqpClient;

    /**
     * 定时扫描已到期的待投递消息，逐条投递到 RabbitMQ。
     */
    @Scheduled(fixedDelay = SCAN_INTERVAL_MILLIS)
    public void publishDue() {
        List<OrderTimeoutOutbox> due = outboxService.listDue(BATCH_SIZE);
        if (due.isEmpty()) {
            return;
        }
        for (OrderTimeoutOutbox row : due) {
            publish(row);
        }
    }

    /**
     * 投递单条消息：发送「取消订单 X」到目标队列，并等待 broker 确认。
     *
     * @param row 已到期的本地消息表记录
     */
    private void publish(OrderTimeoutOutbox row) {
        Message message = MessageBuilder
                .withBody(row.getOrderId().toString().getBytes(StandardCharsets.UTF_8))
                .build();
        try {
            // send() 返回 CompletableFuture<Boolean>：broker accept 为 true，nack 为 false
            Boolean accepted = amqpClient.to(OrderTimeoutMqConfig.QUEUE_ADDRESS)
                    .message(message)
                    .send()
                    .get(CONFIRM_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);

            if (Boolean.TRUE.equals(accepted)) {
                outboxService.markSent(row.getId());
                log.info("订单超时取消消息已投递：orderId={}", row.getOrderId());
            } else {
                outboxService.markPublishFailed(row.getId());
                log.warn("订单超时取消消息被 broker nack：orderId={}", row.getOrderId());
            }
        } catch (Exception e) {
            // 确认超时 / 连接异常：保留 PENDING，下轮重试（fail-safe，不影响下单主流程）
            outboxService.markPublishFailed(row.getId());
            log.warn("订单超时取消消息投递失败，保留 PENDING 待重试：orderId={}", row.getOrderId(), e);
        }
    }
}
