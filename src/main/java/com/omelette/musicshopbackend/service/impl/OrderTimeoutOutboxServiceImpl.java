package com.omelette.musicshopbackend.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.domain.OrderTimeoutOutbox;
import com.omelette.musicshopbackend.mapper.OrderTimeoutOutboxMapper;
import com.omelette.musicshopbackend.service.OrderTimeoutOutboxService;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.util.Date;
import java.util.List;

/**
 * 订单超时取消本地消息表（Outbox）实现。
 */
@Service
public class OrderTimeoutOutboxServiceImpl extends ServiceImpl<OrderTimeoutOutboxMapper, OrderTimeoutOutbox>
        implements OrderTimeoutOutboxService {

    /** 待投递 */
    private static final String STATUS_PENDING = "PENDING";

    /** 已投递 */
    private static final String STATUS_SENT = "SENT";

    @Override
    public void savePending(BigInteger orderId, Date deliverAt) {
        OrderTimeoutOutbox row = new OrderTimeoutOutbox();
        row.setOrderId(orderId);
        row.setDeliverAt(deliverAt);
        row.setStatus(STATUS_PENDING);
        row.setRetryCount(0);
        save(row);
    }

    @Override
    public List<OrderTimeoutOutbox> listDue(int limit) {
        return list(new LambdaQueryWrapper<OrderTimeoutOutbox>()
                .eq(OrderTimeoutOutbox::getStatus, STATUS_PENDING)
                .le(OrderTimeoutOutbox::getDeliverAt, new Date())
                .orderByAsc(OrderTimeoutOutbox::getDeliverAt)
                // 限制单批条数，避免 backlog 过大时一次性取走过多；limit 为内部常量，无注入风险
                .last("LIMIT " + limit));
    }

    @Override
    public void markSent(BigInteger id) {
        update(new LambdaUpdateWrapper<OrderTimeoutOutbox>()
                .eq(OrderTimeoutOutbox::getId, id)
                .set(OrderTimeoutOutbox::getStatus, STATUS_SENT));
    }

    @Override
    public void markPublishFailed(BigInteger id) {
        update(new LambdaUpdateWrapper<OrderTimeoutOutbox>()
                .eq(OrderTimeoutOutbox::getId, id)
                .setSql("retry_count = retry_count + 1"));
    }
}
