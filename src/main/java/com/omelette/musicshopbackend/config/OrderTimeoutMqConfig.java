package com.omelette.musicshopbackend.config;

import org.springframework.amqp.client.AmqpConnectionFactory;
import org.springframework.amqp.client.config.MethodAmqpMessageListenerContainerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 订单支付超时消息的 RabbitMQ（AMQP 1.0）配置。
 *
 * <p>说明：本项目运行在 Spring Boot 4.2.0 上，其 AMQP 客户端为 {@code spring-amqp-client}
 * （基于 Qpid Proton / AMQP 1.0，见 {@code org.springframework.amqp.client.*}），
 * 不再是经典 {@code spring-rabbit} 的 {@code @RabbitListener}/{@code RabbitTemplate}。
 *
 * <p>拓扑模型相应变化：
 * <ul>
 *     <li>无 {@code Exchange/Queue/Binding} 声明与 {@code AmqpAdmin}——队列需由 broker 侧
 *         预置（本仓库提供 {@code rabbitmq/definitions.json}，由 docker-compose 首次启动导入，
 *         声明主队列 + 死信交换 + 死信队列）。</li>
 *     <li>无 DLX+TTL「延迟队列」能力——延迟改由 {@code OrderTimeoutMessageRelay} 按
 *         {@code deliver_at} 到期时间门控投递实现。</li>
 *     <li>发送用 {@code AmqpClient}，消费用 {@code @AmqpListener} + {@code AmqpAcknowledgment}
 *         手动确认。</li>
 * </ul>
 */
@Configuration
public class OrderTimeoutMqConfig {

    /** 超时取消消息目标队列（AMQP 1.0 地址，对应 definitions.json 中声明的同名队列） */
    public static final String QUEUE_ADDRESS = "order.timeout.queue";

    /** 死信队列地址（消费失败兜底，同样由 definitions.json 声明） */
    public static final String DLQ_ADDRESS = "order.timeout.dlq";

    /**
     * 手动 ack 容器工厂：{@code autoAccept=false} 让消费者通过 {@code AmqpAcknowledgment}
     * 显式 ACCEPT / REJECT；拒绝后不重新入队（REJECT 交由队列的 x-dead-letter-exchange
     * 路由到死信队列）。
     *
     * @param connectionFactory Spring Boot 自动配置的 AMQP 1.0 连接工厂
     */
    @Bean
    public MethodAmqpMessageListenerContainerFactory orderTimeoutContainerFactory(
            AmqpConnectionFactory connectionFactory) {
        MethodAmqpMessageListenerContainerFactory factory =
                new MethodAmqpMessageListenerContainerFactory(connectionFactory);
        factory.setAutoAccept(false);
        factory.setDefaultRequeueRejected(false);
        return factory;
    }
}
