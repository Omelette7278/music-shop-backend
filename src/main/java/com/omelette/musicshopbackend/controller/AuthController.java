package com.omelette.musicshopbackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.Response;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.dto.LoginRequest;
import com.omelette.musicshopbackend.dto.RegisterRequest;
import com.omelette.musicshopbackend.service.UserService;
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
import java.util.concurrent.TimeUnit;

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

    /** session 中存放已登录用户 ID 的属性名 */
    private static final String SESSION_KEY_USER_ID = "userId";

    /** Redis 登录失败计数 key 前缀，完整 key 形如 login:fail:{username} */
    private static final String LOGIN_FAIL_KEY_PREFIX = "login:fail:";

    /** 连续登录失败次数阈值，达到后锁定账号 */
    private static final int MAX_FAIL_COUNT = 5;

    /** 失败计数固定窗口时长（分钟），窗口内计数不归零，到期自动过期 */
    private static final long FAIL_WINDOW_MINUTES = 15;

    /** 用户名最大长度，与 users 表 username 列定义保持一致 */
    private static final int USERNAME_MAX_LENGTH = 32;

    /** 昵称最大长度，与 users 表 nickname 列定义保持一致 */
    private static final int NICKNAME_MAX_LENGTH = 32;

    /** 密码最小长度 */
    private static final int PASSWORD_MIN_LENGTH = 6;

    /** 密码最大长度（BCrypt 单次最多处理 72 字节明文） */
    private static final int PASSWORD_MAX_LENGTH = 72;

    /** 邮箱最大长度，与 users 表 email 列定义保持一致 */
    private static final int EMAIL_MAX_LENGTH = 128;

    /** 邮箱格式校验正则（宽松校验，避免误伤合法地址） */
    private static final String EMAIL_PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";

    /** 用户业务服务 */
    @Autowired
    private UserService userService;

    /** Redis 字符串操作模板，用于登录失败计数 */
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 注册接口：校验参数后，将 BCrypt 哈希后的密码写入 users 表。
     *
     * @param request 注册请求参数
     * @return 创建成功的用户公开资料
     */
    @PostMapping("/register")
    public Response<UserVO> register(@RequestBody RegisterRequest request) {
        // 去除首尾空白，空白字符串视为未填写
        String username = trimToNull(request.getUsername());
        String password = request.getPassword();
        String nickname = trimToNull(request.getNickname());
        String email = trimToNull(request.getEmail());

        validateRegister(username, password, nickname, email);

        // 唯一性校验：username、email 均存在唯一索引
        if (userService.count(new LambdaQueryWrapper<User>().eq(User::getUsername, username)) > 0) {
            throw new BusinessException(40901, "用户名已存在");
        }
        if (email != null && userService.count(new LambdaQueryWrapper<User>().eq(User::getEmail, email)) > 0) {
            throw new BusinessException(40901, "邮箱已存在");
        }

        // 组装用户实体，密码使用 BCrypt 加盐哈希后存储
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(UserUtils.encodePassword(password));
        user.setNickname(nickname);
        user.setEmail(email);
        // avatar / bio / createdAt / updatedAt / isDeleted 均由数据库默认值填充，无需手动设置

        try {
            userService.save(user);
        } catch (DuplicateKeyException e) {
            // 并发场景下唯一索引兜底，返回业务冲突错误码
            throw new BusinessException(40901, "用户名或邮箱已存在");
        }

        // 重新查询，取回数据库默认填充的创建时间等字段
        User created = userService.getById(user.getId());
        if (created == null) {
            throw new BusinessException(50000, "注册失败");
        }
        return Response.ok(UserVO.from(created));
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
        String username = trimToNull(request.getUsername());
        String password = request.getPassword();

        if (username == null) {
            throw new BusinessException(40001, "用户名不能为空");
        }
        if (password == null || password.isEmpty()) {
            throw new BusinessException(40001, "密码不能为空");
        }

        String failKey = LOGIN_FAIL_KEY_PREFIX + username;

        // 先检查当前账号是否已因连续失败被锁定
        int failCount = parseFailCount(stringRedisTemplate.opsForValue().get(failKey));
        if (failCount >= MAX_FAIL_COUNT) {
            throw new BusinessException(40102, "连续失败次数过多，账号已锁定，请稍后再试");
        }

        // 查询用户并校验密码（用户名不存在与密码错误返回同一提示，避免泄露账号是否存在）
        User user = userService.getOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, username), false);
        if (user == null || !UserUtils.matchesPassword(password, user.getPasswordHash())) {
            long newFailCount = recordLoginFailure(username);
            // 本次失败刚好达到阈值时，直接返回锁定提示
            if (newFailCount >= MAX_FAIL_COUNT) {
                throw new BusinessException(40102, "连续失败次数过多，账号已锁定，请稍后再试");
            }
            throw new BusinessException(40101, "用户名或密码错误");
        }

        // 登录成功：清除失败计数，并在 session 中记录用户 ID
        stringRedisTemplate.delete(failKey);
        session.setAttribute(SESSION_KEY_USER_ID, user.getId());

        return Response.ok(UserVO.from(user));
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
     * @param session 当前会话
     * @return 本人完整信息（含 email）
     */
    @GetMapping("/me")
    public Response<SelfVO> me(HttpSession session) {
        Object userId = session.getAttribute(SESSION_KEY_USER_ID);
        if (userId == null) {
            throw new BusinessException(40100, "未登录或会话已过期");
        }

        User user;
        try {
            user = userService.getById((BigInteger) userId);
        } catch (ClassCastException e) {
            // session 中存储的类型异常，视为无效登录态
            throw new BusinessException(40100, "未登录或会话已过期");
        }
        if (user == null) {
            throw new BusinessException(40100, "未登录或会话已过期");
        }

        return Response.ok(SelfVO.from(user));
    }

    /**
     * 注册参数校验，校验失败抛出 {@code 40001} 参数错误。
     */
    private void validateRegister(String username, String password, String nickname, String email) {
        if (username == null) {
            throw new BusinessException(40001, "用户名不能为空");
        }
        if (username.length() > USERNAME_MAX_LENGTH) {
            throw new BusinessException(40001, "用户名长度不能超过 " + USERNAME_MAX_LENGTH + " 个字符");
        }
        if (password == null || password.isEmpty()) {
            throw new BusinessException(40001, "密码不能为空");
        }
        if (password.length() < PASSWORD_MIN_LENGTH || password.length() > PASSWORD_MAX_LENGTH) {
            throw new BusinessException(40001,
                    "密码长度需在 " + PASSWORD_MIN_LENGTH + " 到 " + PASSWORD_MAX_LENGTH + " 之间");
        }
        if (nickname == null) {
            throw new BusinessException(40001, "昵称不能为空");
        }
        if (nickname.length() > NICKNAME_MAX_LENGTH) {
            throw new BusinessException(40001, "昵称长度不能超过 " + NICKNAME_MAX_LENGTH + " 个字符");
        }
        if (email != null && (email.length() > EMAIL_MAX_LENGTH || !email.matches(EMAIL_PATTERN))) {
            throw new BusinessException(40001, "邮箱格式不正确");
        }
    }

    /**
     * 记录一次登录失败：对 Redis 计数 key 原子自增，首次失败时设置固定窗口过期时间。
     *
     * @param username 用户名
     * @return 自增后的失败次数
     */
    private long recordLoginFailure(String username) {
        String key = LOGIN_FAIL_KEY_PREFIX + username;
        // INCR 原子自增；首次失败时设置 EXPIRE，形成固定窗口，窗口到期后计数自动清零
        Long count = stringRedisTemplate.opsForValue().increment(key);
        long newCount = count == null ? 0L : count;
        if (newCount == 1L) {
            stringRedisTemplate.expire(key, FAIL_WINDOW_MINUTES, TimeUnit.MINUTES);
        }
        return newCount;
    }

    /**
     * 将 Redis 中的失败计数字符串解析为整数，异常或为空时按 0 处理。
     */
    private int parseFailCount(String value) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 去除字符串首尾空白，空白字符串返回 null。
     */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
