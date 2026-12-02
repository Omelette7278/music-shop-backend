package com.omelette.musicshopbackend.mapper;

import com.omelette.musicshopbackend.domain.OrderLog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
* @author 20532
* @description 针对表【orderLog(订单状态流转审计日志表（触发器写入）)】的数据库操作Mapper
* @createDate 2026-12-02 20:30:00
* @Entity com.omelette.musicshopbackend.domain.OrderLog
*/
public interface OrderLogMapper extends BaseMapper<OrderLog> {

}
