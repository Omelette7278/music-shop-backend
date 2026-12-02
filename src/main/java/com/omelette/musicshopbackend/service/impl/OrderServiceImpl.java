package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.domain.Order;
import com.omelette.musicshopbackend.service.OrderService;
import com.omelette.musicshopbackend.mapper.OrderMapper;
import org.springframework.stereotype.Service;

/**
* @author 20532
* @description 针对表【order(订单主表)】的数据库操作Service实现
* @createDate 2026-12-02 20:45:00
*/
@Service
public class OrderServiceImpl extends ServiceImpl<OrderMapper, Order>
    implements OrderService {

}
