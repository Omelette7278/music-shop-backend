package com.omelette.musicshopbackend.mq;

import com.omelette.musicshopbackend.config.OrderTimeoutMqConfig;
import com.omelette.musicshopbackend.service.OrderService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.AmqpAcknowledgment;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.client.annotation.AmqpListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

/**
 * 订单支付超时消息消费者：收到消息后幂等地取消订单并回补库存。
 *
 * <p>可靠性要点（对应「MQ 的坑」）：
 * <ul>
 *     <li><b>手动确认</b>：{@code autoAccept=false}，成功处理显式 {@code ACCEPT}，重试耗尽
 *         {@code REJECT}（由队列的 {@code x-dead-letter-exchange} 路由到死信队列），避免无限重投。</li>
 *     <li><b>有限重试 + 指数退避</b>：DB 抖动等瞬时故障先重试若干次，仍失败才进死信队列。</li>
 *     <li><b>消费幂等</b>：复用在 DB 层的状态机抢占 {@code cancelAndRestock}
 *         （{@code UPDATE orders SET status='CANCELED' WHERE id=? AND status='PENDING_PAYMENT'}），
 *         只有抢占成功的一方回补库存。因此消息重复投递 / 重试 / 与买家手动取消并发，都不会重复回补；
 *         消息到达时订单已支付/已取消则直接 ACCEPT 跳过。</li>
 * </ul>
 */
@Slf4j
@Component
public class OrderTimeoutConsumer {

    /** 最大重试次数（含首次） */
    private static final int MAX_RETRY = 3;

    /** 重试退避基数（毫秒）：1s、2s、4s */
    private static final long BASE_BACKOFF_MILLIS = 1_000L;

    /** 订单业务服务（幂等取消） */
    @Autowired
    private OrderService orderService;

    /**
     * 处理超时取消消息。
     *
     * @param message       原始消息（body = 订单ID 字符串）
     * @param acknowledgment 手动确认对象（ACCEPT / REJECT / REQUEUE）
     */
    @AmqpListener(addresses = OrderTimeoutMqConfig.QUEUE_ADDRESS, containerFactory = "orderTimeoutContainerFactory")
    public void onTimeout(Message message, AmqpAcknowledgment acknowledgment) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        BigInteger orderId = new BigInteger(body);

        for (int attempt = 1; ; attempt++) {
            try {
                // 幂等取消：状态机抢占，已支付/已取消/不存在则返回 false，均视为「处理完成」
                orderService.cancelTimeoutOrder(orderId);
                acknowledgment.acknowledge(AmqpAcknowledgment.Status.ACCEPT);
                log.info("订单超时已自动取消并回补库存：orderId={}", orderId);
                return;
            } catch (Exception e) {
                if (attempt >= MAX_RETRY) {
                    // 重试耗尽：REJECT（不重新入队），由队列的 x-dead-letter-exchange 路由到死信队列
                    log.error("订单超时取消处理失败，转投死信队列：orderId={}", orderId, e);
                    acknowledgment.acknowledge(AmqpAcknowledgment.Status.REJECT);
                    return;
                }
                log.warn("订单超时取消处理异常，第 {} 次重试：orderId={}", attempt, orderId, e);
                sleep(attempt);
            }
        }
    }

    /** 指数退避：1s、2s、4s（重试次数有上限，避免长时间占用连接） */
    private void sleep(int attempt) {
        try {
            Thread.sleep(BASE_BACKOFF_MILLIS << (attempt - 1));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
