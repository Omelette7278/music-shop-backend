package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.domain.OrderItem;
import com.omelette.musicshopbackend.service.OrderItemService;
import com.omelette.musicshopbackend.mapper.OrderItemMapper;
import org.springframework.stereotype.Service;

/**
* @author 20532
* @description 针对表【orderItem(订单明细表（商品快照）)】的数据库操作Service实现
* @createDate 2026-12-02 20:45:00
*/
@Service
public class OrderItemServiceImpl extends ServiceImpl<OrderItemMapper, OrderItem>
    implements OrderItemService {

}
