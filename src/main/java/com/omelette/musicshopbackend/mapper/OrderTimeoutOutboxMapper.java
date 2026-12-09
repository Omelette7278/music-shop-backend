package com.omelette.musicshopbackend.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.omelette.musicshopbackend.domain.OrderTimeoutOutbox;

/**
 * 针对表【order_timeout_outbox(订单超时取消本地消息表)】的数据库操作 Mapper。
 */
public interface OrderTimeoutOutboxMapper extends BaseMapper<OrderTimeoutOutbox> {
}
