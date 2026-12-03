package com.omelette.musicshopbackend.service;


import com.baomidou.mybatisplus.spring.service.IService;
import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.domain.Order;
import com.omelette.musicshopbackend.vo.OrderCreateResultVO;
import com.omelette.musicshopbackend.vo.OrderDetailVO;
import com.omelette.musicshopbackend.vo.OrderVO;

import java.math.BigInteger;

/**
 * 针对表【orders(订单主表)】的数据库操作Service，并承载订单业务逻辑。
 *
 * <p>下单、支付、发货、确认收货、取消等状态流转与归属校验均在 Service 层完成，
 * 支付与下单涉及多表写入，使用 {@code @Transactional} 保证事务一致性（CLAUDE.md §5.3、§6.3）。
 */
public interface OrderService extends IService<Order> {

    /**
     * 结算下单：读取当前用户购物车，按卖家拆单生成订单，成功后清空对应购物车条目。
     *
     * @param userId  当前登录用户（买家）ID
     * @param address 收货地址（原始字符串，未去空白）
     * @return 本次生成的订单列表与数量
     */
    OrderCreateResultVO createOrders(BigInteger userId, String address);

    /**
     * 订单列表（分页 + 角色/状态过滤）。
     *
     * @param userId   当前登录用户ID
     * @param role     角色：buyer(我买到的，默认) / seller(我卖出的)
     * @param status   订单状态过滤，可为空
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @return 分页后的订单列表
     */
    PageResult<OrderVO> listOrders(BigInteger userId, String role, String status, int page, int pageSize);

    /**
     * 订单详情（仅买家或卖家可见，否则 40302）。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 订单详情
     */
    OrderDetailVO getOrderDetail(BigInteger userId, BigInteger orderId);

    /**
     * 模拟支付：校验 PENDING_PAYMENT 后逐明细条件扣库存/加销量，状态置 PAID（仅买家）。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    OrderDetailVO payOrder(BigInteger userId, BigInteger orderId);

    /**
     * 卖家发货：状态 PAID -> SHIPPED（仅卖家）。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    OrderDetailVO shipOrder(BigInteger userId, BigInteger orderId);

    /**
     * 买家确认收货：状态 SHIPPED -> COMPLETED（仅买家）。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    OrderDetailVO confirmOrder(BigInteger userId, BigInteger orderId);

    /**
     * 取消订单：状态 PENDING_PAYMENT -> CANCELED（仅买家，未扣库存无需回补）。
     *
     * @param userId  当前登录用户ID
     * @param orderId 订单ID
     * @return 更新后的订单详情
     */
    OrderDetailVO cancelOrder(BigInteger userId, BigInteger orderId);

    /**
     * 自动取消超时未支付的订单并回补库存（由定时任务调用）。
     *
     * <p>扫描 {@code PENDING_PAYMENT} 且下单超过支付超时时长（10 分钟）仍未支付的订单，
     * 逐单原子流转为 {@code CANCELED} 并回补下单时预扣的库存，避免长期未支付订单占用库存。
     *
     * @return 本次成功自动取消（并回补库存）的订单数量
     */
    int cancelExpiredOrders();
}
