package com.omelette.musicshopbackend.controller;

import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.dto.CartAddRequest;
import com.omelette.musicshopbackend.dto.CartUpdateRequest;
import com.omelette.musicshopbackend.service.CartItemService;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.CartVO;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;

/**
 * 购物车控制器，提供查看购物车与增删改条目接口（CLAUDE.md §3.4）：
 * <ul>
 *     <li>{@code GET /cart} —— 查看购物车（登录）</li>
 *     <li>{@code POST /cart/items} —— 加入购物车（登录，重复加购数量合并）</li>
 *     <li>{@code PUT /cart/items/{id}} —— 修改条目数量（登录）</li>
 *     <li>{@code DELETE /cart/items/{id}} —— 删除条目（登录）</li>
 * </ul>
 *
 * <p>控制器仅负责从 session 读取登录用户并转发到服务层，业务逻辑、参数校验与归属校验均在
 * {@link CartItemService} 中完成。
 */
@RestController
@RequestMapping("/cart")
public class CartController {

    /** 购物车业务服务 */
    @Autowired
    private CartItemService cartItemService;

    /**
     * 查看当前用户购物车。
     *
     * @param session 当前会话，用于获取登录用户ID
     * @return 购物车视图（条目列表 + 总数量 + 总金额）
     */
    @RequireLogin
    @GetMapping
    public Response<CartVO> getCart(HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(cartItemService.getCart(userId));
    }

    /**
     * 加入购物车。
     *
     * <p>同一用户对同一商品仅保留一条记录，重复加购数量合并；合并后数量超库存返回 40902。
     *
     * @param request 加购请求参数（商品ID + 数量）
     * @param session 当前会话
     * @return 加购后的完整购物车
     */
    @RequireLogin
    @PostMapping("/items")
    public Response<CartVO> addItem(@RequestBody CartAddRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(cartItemService.addItem(userId, request));
    }

    /**
     * 修改购物车条目数量。
     *
     * @param id      购物车条目ID
     * @param request 目标数量请求参数
     * @param session 当前会话
     * @return 更新后的完整购物车
     */
    @RequireLogin
    @PutMapping("/items/{id}")
    public Response<CartVO> updateItem(@PathVariable BigInteger id, @RequestBody CartUpdateRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(cartItemService.updateItem(userId, id, request));
    }

    /**
     * 删除购物车条目。
     *
     * @param id      购物车条目ID
     * @param session 当前会话
     * @return 成功响应（data 为 null，其余条目仍在）
     */
    @RequireLogin
    @DeleteMapping("/items/{id}")
    public Response<Void> removeItem(@PathVariable BigInteger id, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        cartItemService.removeItem(userId, id);
        return Response.ok();
    }
}
