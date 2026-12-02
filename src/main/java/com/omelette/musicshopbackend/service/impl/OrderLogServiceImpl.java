package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.domain.OrderLog;
import com.omelette.musicshopbackend.service.OrderLogService;
import com.omelette.musicshopbackend.mapper.OrderLogMapper;
import org.springframework.stereotype.Service;

/**
* @author 20532
* @description 针对表【orderLog(订单状态流转审计日志表（触发器写入）)】的数据库操作Service实现
* @createDate 2026-12-02 20:45:00
*/
@Service
public class OrderLogServiceImpl extends ServiceImpl<OrderLogMapper, OrderLog>
    implements OrderLogService {

}
