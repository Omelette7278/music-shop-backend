package com.omelette.musicshopbackend.controller;

import com.omelette.musicshopbackend.common.PageResult;
import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.dto.UpdateProfileRequest;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.ProductVO;
import com.omelette.musicshopbackend.vo.SelfVO;
import com.omelette.musicshopbackend.vo.UserVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;

/**
 * 用户个人主页控制器，提供三个接口：
 * <ul>
 *     <li>{@code GET /users/{id}} —— 用户公开主页（基础资料）</li>
 *     <li>{@code GET /users/{id}/products} —— 某用户在售商品列表（分页）</li>
 *     <li>{@code PUT /users/me} —— 编辑本人资料（登录）</li>
 * </ul>
 *
 * <p>控制器仅负责读取登录用户并转发到服务层，业务逻辑、参数校验与归属校验均在
 * {@link UserService} / {@link ProductService} 中完成。
 */
@RestController
@RequestMapping("/users")
public class UserController {

    /** 用户业务服务 */
    @Autowired
    private UserService userService;

    /** 商品业务服务（用于查询某用户的商品列表） */
    @Autowired
    private ProductService productService;

    /**
     * 查询用户公开主页。
     *
     * @param id 用户ID
     * @return 不含 email/passwordHash 等敏感字段的公开资料
     */
    @GetMapping("/{id}")
    public Response<UserVO> getUser(@PathVariable BigInteger id) {
        return Response.ok(userService.getUserProfile(id));
    }

    /**
     * 查询某用户的商品列表（分页）。
     *
     * <p>本人（当前登录用户）查看自己时返回全部商品（含已下架 {@code OFF_SHELF}，在售优先），
     * 供「我的商品」重新上/下架；他人或游客仅返回 {@code ON_SALE} 在售商品。
     *
     * @param id       卖家用户ID
     * @param page     页码，从 1 开始，默认 1
     * @param pageSize 每页条数，范围 [1, 24]，默认 12
     * @param request  当前请求，用于读取登录态（不新建 session）
     * @return 分页后的商品公开信息列表
     */
    @GetMapping("/{id}/products")
    public Response<PageResult<ProductVO>> getUserProducts(
            @PathVariable BigInteger id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int pageSize,
            HttpServletRequest request) {
        return Response.ok(productService.listBySeller(id, page, pageSize, request));
    }

    /**
     * 编辑本人资料。
     *
     * <p>仅允许修改昵称（必填）、简介（可选）、头像（可选）三个字段，其余敏感字段由服务端保证不可修改。
     *
     * @param request 编辑资料请求参数
     * @param session 当前会话，用于获取登录用户ID
     * @return 更新后的本人完整信息（含 email）
     */
    @RequireLogin
    @PutMapping("/me")
    public Response<SelfVO> updateMe(@RequestBody UpdateProfileRequest request, HttpSession session) {
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        return Response.ok(userService.updateProfile(userId, request));
    }
}
