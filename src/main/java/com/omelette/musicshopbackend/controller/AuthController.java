package com.omelette.musicshopbackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.dto.LoginRequest;
import com.omelette.musicshopbackend.dto.RegisterRequest;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.utils.StringUtils;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.SelfVO;
import com.omelette.musicshopbackend.vo.UserVO;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 认证控制器，提供注册、登录、登出、查询当前用户四个接口。
 *
 * <p>登录失败锁定采用 Redis 计数实现：对 {@code login:fail:{username}} 执行原子自增（INCR），
 * 并设置固定窗口过期时间（EXPIRE），超过阈值后锁定账号，登录成功后删除计数清零。
 * 计数存储于 Redis，不污染 {@code users} 表。
 */
@RestController
@RequestMapping("/auth")
public class AuthController {


    /**
     * 用户服务接口
     * */
    @Autowired
    UserService userService;

    /**
     * 注册接口：校验参数后，将 BCrypt 哈希后的密码写入 users 表。
     *
     * @param request 注册请求参数
     * @return 创建成功的用户公开资料
     */
    @PostMapping("/register")
    public Response<UserVO> register(@RequestBody RegisterRequest request) {
        return Response.ok(userService.register(request));
    }

    /**
     * 登录接口：校验用户名与密码，成功后签发 session 并清零失败计数。
     *
     * @param request 登录请求参数
     * @param session 当前会话，用于在登录成功后写入用户 ID
     * @return 登录用户的公开资料
     */
    @PostMapping("/login")
    public Response<UserVO> login(@RequestBody LoginRequest request, HttpSession session) {
        return Response.ok(userService.login(request, session));
    }

    /**
     * 登出接口：使当前 session 失效。
     *
     * <p>购物车数据持久化存储在数据库，不随登出清空。
     *
     * @param session 当前会话
     * @return 成功响应
     */
    @PostMapping("/logout")
    public Response<Void> logout(HttpSession session) {
        // 使 session 失效即可，购物车等持久化数据不受影响
        session.invalidate();
        return Response.ok();
    }

    /**
     * 查询当前登录用户接口：按 session 中保存的用户 ID 查询本人完整信息。
     *
     * <p>通过 {@link RequireLogin} 注解声明需要登录，鉴权由 {@code AuthInterceptor} 完成，
     * 方法内无需再重复判断是否登录。
     *
     * @param session 当前会话
     * @return 本人完整信息（含 email）
     */
    @RequireLogin
    @GetMapping("/me")
    public Response<SelfVO> me(HttpSession session) {
        // 拦截器已保证登录，session 中必然存在用户 ID（由登录接口写入）
        BigInteger userId = (BigInteger) session.getAttribute(UserUtils.SESSION_KEY_USER_ID);
        User user = userService.getById(userId);
        if (user == null) {
            throw new BusinessException(40100, "未登录或会话已过期");
        }
        return Response.ok(SelfVO.from(user));
    }


}
