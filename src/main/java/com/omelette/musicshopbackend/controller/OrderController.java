package com.omelette.musicshopbackend.controller;

import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.dto.OrderCreateRequest;
import com.omelette.musicshopbackend.service.OrderService;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.OrderCreateResultVO;
import com.omelette.musicshopbackend.vo.OrderDetailVO;
import com.omelette.musicshopbackend.vo.OrderVO;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;

/**
 * 订单控制器，提供下单与订单流转接口（CLAUDE.md §3.5）：
 * <ul>
 *     <li>{@code POST /orders} —— 结算下单（按卖家拆单，登录）</li>
 *     <li>{@code GET /orders} —— 订单列表（买家/卖家视角，登录）</li>
 *     <li>{@code GET /orders/{id}} —— 订单详情（登录 + 归属校验）</li>
 *     <li>{@code POST /orders/{id}/pay} —— 模拟支付（登录 + 仅买家）</li>
 *     <li>{@code POST /orders/{id}/ship} —— 卖家发货（登录 + 仅卖家）</li>
 *     <li>{@code POST /orders/{id}/confirm} —— 买家确认收货（登录 + 仅买家）</li>
 *     <li>{@code POST /orders/{id}/cancel} —— 取消订单（登录 + 仅买家）</li>
 * </ul>
 *
 * <p>控制器仅负责从 session 读取登录用户并转发到服务层，业务逻辑、归属校验与事务均在
 * {@link OrderService} 中完成（CLAUDE.md §5.3）。
 */
@RestController
@RequestMapping("/orders")
public class OrderController {

    /** 订单业务服务 */
    @Autowired
    private OrderService orderService;

    /**
     * 结算下单：读取当前用户购物车，按卖家拆单生成订单。
     *
     * @param request 下单请求参数（收货地址）
     * @param session 当前会话，用于获取登录用户ID
     * @return 生成的订单列表与数量
     */
    @RequireLogin
    @PostMapping
    public Response<OrderCreateResultVO> create(@RequestBody OrderCreateRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(orderService.createOrders(userId, request.getAddress()));
    }

    /**
     * 订单列表（分页）。
     *
     * @param role     角色：buyer(默认，我买到的) / seller(我卖出的)
     * @param status   订单状态过滤
     * @param page     页码，从 1 开始，默认 1
     * @param pageSize 每页条数，范围 [1, 24]，默认 12
     * @param session  当前会话，用于获取登录用户ID
     * @return 分页后的订单列表
     */
    @RequireLogin
    @GetMapping
    public Response<PageResult<OrderVO>> list(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int pageSize,
            HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(orderService.listOrders(userId, role, status, page, pageSize));
    }

    /**
     * 订单详情（仅买家或卖家可见）。
     *
     * @param id      订单ID
     * @param session 当前会话
     * @return 订单详情
     */
    @RequireLogin
    @GetMapping("/{id}")
    public Response<OrderDetailVO> detail(@PathVariable BigInteger id, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(orderService.getOrderDetail(userId, id));
    }

    /**
     * 模拟支付（仅买家）。
     *
     * @param id      订单ID
     * @param session 当前会话
     * @return 更新后的订单详情（status = PAID）
     */
    @RequireLogin
    @PostMapping("/{id}/pay")
    public Response<OrderDetailVO> pay(@PathVariable BigInteger id, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(orderService.payOrder(userId, id));
    }

    /**
     * 卖家发货（仅卖家）。
     *
     * @param id      订单ID
     * @param session 当前会话
     * @return 更新后的订单详情（status = SHIPPED）
     */
    @RequireLogin
    @PostMapping("/{id}/ship")
    public Response<OrderDetailVO> ship(@PathVariable BigInteger id, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(orderService.shipOrder(userId, id));
    }

    /**
     * 买家确认收货（仅买家）。
     *
     * @param id      订单ID
     * @param session 当前会话
     * @return 更新后的订单详情（status = COMPLETED）
     */
    @RequireLogin
    @PostMapping("/{id}/confirm")
    public Response<OrderDetailVO> confirm(@PathVariable BigInteger id, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(orderService.confirmOrder(userId, id));
    }

    /**
     * 取消订单（仅买家，仅待支付可取消）。
     *
     * @param id      订单ID
     * @param session 当前会话
     * @return 更新后的订单详情（status = CANCELED）
     */
    @RequireLogin
    @PostMapping("/{id}/cancel")
    public Response<OrderDetailVO> cancel(@PathVariable BigInteger id, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(orderService.cancelOrder(userId, id));
    }
}
