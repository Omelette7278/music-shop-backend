package com.omelette.musicshopbackend.mq;

import com.omelette.musicshopbackend.config.OrderTimeoutMqConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.client.annotation.AmqpListener;
import org.springframework.amqp.core.AmqpAcknowledgment;
import org.springframework.amqp.core.Message;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * 死信队列消费者：仅记录错误日志并确认，作为「死信兜底」的可观测点。
 *
 * <p>生产环境此处应接入告警（监控死信队列深度、钉钉/邮件告警），由人工介入排查；
 * 本实现只记录日志后 {@code ACCEPT}，避免死信消息被无限重投。
 */
@Slf4j
@Component
public class OrderTimeoutDeadLetterConsumer {

    @AmqpListener(addresses = OrderTimeoutMqConfig.DLQ_ADDRESS, containerFactory = "orderTimeoutContainerFactory")
    public void onDeadLetter(Message message, AmqpAcknowledgment acknowledgment) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        log.error("订单超时取消消息进入死信队列，需人工处理：orderId={}", body);
        acknowledgment.acknowledge(AmqpAcknowledgment.Status.ACCEPT);
    }
}
