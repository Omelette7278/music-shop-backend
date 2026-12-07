package com.omelette.musicshopbackend.mapper;

import com.omelette.musicshopbackend.domain.Order;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
* @author 20532
* @description 针对表【order(订单主表)】的数据库操作Mapper
* @createDate 2026-12-02 20:30:00
* @Entity com.omelette.musicshopbackend.domain.Order
*/
public interface OrderMapper extends BaseMapper<Order> {

    /**
     * 设置本次订单状态流转的操作者（MySQL 会话变量），供 order_log 触发器读取。
     *
     * <p>必须在与后续 UPDATE orders 相同的连接/事务内调用，否则触发器读取不到该变量。
     *
     * @param operator 操作者，取值 buyer / seller / system
     */
    @Update("SET @order_operator = #{operator}")
    void setOrderOperator(@Param("operator") String operator);

    /**
     * 清空操作者会话变量，避免连接池复用时残留脏值被后续请求读到。
     */
    @Update("SET @order_operator = NULL")
    void clearOrderOperator();
}
