package com.omelette.musicshopbackend.service;


import com.baomidou.mybatisplus.spring.service.IService;
import com.omelette.musicshopbackend.domain.OrderLog;

/**
* @author 20532
* @description 针对表【orderLog(订单状态流转审计日志表（触发器写入）)】的数据库操作Service
* @createDate 2026-12-02 20:45:00
*/
public interface OrderLogService extends IService<OrderLog> {

}
