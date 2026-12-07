package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.constant.ErrCode;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.dto.LoginRequest;
import com.omelette.musicshopbackend.dto.RegisterRequest;
import com.omelette.musicshopbackend.dto.UpdateProfileRequest;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.mapper.UserMapper;
import com.omelette.musicshopbackend.utils.StringUtils;
import com.omelette.musicshopbackend.utils.UserUtils;
import com.omelette.musicshopbackend.vo.SelfVO;
import com.omelette.musicshopbackend.vo.UserVO;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.time.LocalDateTime;
import java.util.List;

/**
* @author 20532
* @description 针对表【user(用户表)】的数据库操作Service实现
* @createDate 2026-12-02 18:03:53
*/
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User>
    implements UserService {
    /** Redis 登录失败计数 key 前缀，完整 key 形如 login:fail:{username} */
    private static final String LOGIN_FAIL_KEY_PREFIX = "login:fail:";

    /** 连续登录失败次数阈值，达到后锁定账号 */
    private static final int MAX_FAIL_COUNT = 5;

    /** 失败计数固定窗口时长（分钟），窗口内计数不归零，到期自动过期 */
    private static final long FAIL_WINDOW_MINUTES = 15;

    /** 失败计数固定窗口时长（秒），作为 Lua 脚本 EXPIRE 的参数 */
    private static final long FAIL_WINDOW_SECONDS = FAIL_WINDOW_MINUTES * 60;

    /**
     * 原子执行「INCR + 首次 EXPIRE」的 Lua 脚本，用于登录失败计数。
     *
     * <p>把 INCR 与首次设置过期时间合并为一次服务端原子执行，消除二者之间的空窗，
     * 保证计数 key 一定带有过期时间（否则可能出现无 TTL 的 key，导致账号被永久锁定）。
     */
    private static final DefaultRedisScript<Long> INCR_AND_EXPIRE_SCRIPT = new DefaultRedisScript<>(
            "local count = redis.call('INCR', KEYS[1]); " +
            "if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]); end; " +
            "return count;",
            Long.class);

    /** 用户名最大长度，与 users 表 username 列定义保持一致 */
    private static final int USERNAME_MAX_LENGTH = 32;

    /** 昵称最大长度，与 users 表 nickname 列定义保持一致 */
    private static final int NICKNAME_MAX_LENGTH = 32;

    /** 简介最大长度，与 users 表 bio 列定义保持一致 */
    private static final int BIO_MAX_LENGTH = 255;

    /** 头像最大长度，与 users 表 avatar 列定义保持一致 */
    private static final int AVATAR_MAX_LENGTH = 32;

    /** 密码最小长度 */
    private static final int PASSWORD_MIN_LENGTH = 6;

    /** 密码最大长度（BCrypt 单次最多处理 72 字节明文） */
    private static final int PASSWORD_MAX_LENGTH = 72;

    /** 邮箱最大长度，与 users 表 email 列定义保持一致 */
    private static final int EMAIL_MAX_LENGTH = 128;

    /** 邮箱格式校验正则（宽松校验，避免误伤合法地址） */
    private static final String EMAIL_PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";

    /** Redis 字符串操作模板，用于登录失败计数 */
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 注册接口：校验参数后，将 BCrypt 哈希后的密码写入 users 表。
     *
     * @param request 注册请求参数
     * @return 创建成功的用户公开资料
     */
    @Override
    public UserVO register(RegisterRequest request) {
        // 去除首尾空白，空白字符串视为未填写
        String username = StringUtils.trimToNull(request.getUsername());
        String password = request.getPassword();
        String nickname = StringUtils.trimToNull(request.getNickname());
        String email = StringUtils.trimToNull(request.getEmail());

        validateRegister(username, password, nickname, email);

        // 唯一性校验：username、email 均存在唯一索引
        if (this.count(new LambdaQueryWrapper<User>().eq(User::getUsername, username)) > 0) {
            throw new BusinessException(ErrCode.CODE_USER_EXISTS, "用户名已存在");
        }
        if (email != null && this.count(new LambdaQueryWrapper<User>().eq(User::getEmail, email)) > 0) {
            throw new BusinessException(ErrCode.CODE_USER_EXISTS, "邮箱已存在");
        }

        // 组装用户实体，密码使用 BCrypt 加盐哈希后存储
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(UserUtils.encodePassword(password));
        user.setNickname(nickname);
        user.setEmail(email);
        // avatar / bio / createdAt / updatedAt / isDeleted 均由数据库默认值填充，无需手动设置

        try {
            this.save(user);
        } catch (DuplicateKeyException e) {
            // 并发场景下唯一索引兜底，返回业务冲突错误码
            throw new BusinessException(ErrCode.CODE_USER_EXISTS, "用户名或邮箱已存在");
        }

        // 重新查询，取回数据库默认填充的创建时间等字段
        User created = this.getById(user.getId());
        if (created == null) {
            throw new BusinessException(ErrCode.CODE_INTERNAL_ERROR, "注册失败");
        }
        return UserVO.from(created);
    }

    /**
     * 登录接口：校验用户名与密码，成功后签发 session 并清零失败计数。
     *
     * @param request 登录请求参数
     * @param session 当前会话，用于在登录成功后写入用户 ID
     * @return 登录用户的公开资料
     */
    @Override
    public UserVO login(LoginRequest request, HttpSession session) {
        String username = StringUtils.trimToNull(request.getUsername());
        String password = request.getPassword();

        if (username == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "用户名不能为空");
        }
        if (password == null || password.isEmpty()) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "密码不能为空");
        }

        String failKey = LOGIN_FAIL_KEY_PREFIX + username;

        // 先检查当前账号是否已因连续失败被锁定
        int failCount = parseFailCount(stringRedisTemplate.opsForValue().get(failKey));
        if (failCount >= MAX_FAIL_COUNT) {
            throw new BusinessException(ErrCode.CODE_ACCOUNT_LOCKED, "连续失败次数过多，账号已锁定，请稍后再试");
        }

        // 查询用户并校验密码（用户名不存在与密码错误返回同一提示，避免泄露账号是否存在）
        User user = this.getOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, username), false);
        if (user == null || !UserUtils.matchesPassword(password, user.getPasswordHash())) {
            long newFailCount = recordLoginFailure(username);
            // 本次失败刚好达到阈值时，直接返回锁定提示
            if (newFailCount >= MAX_FAIL_COUNT) {
                throw new BusinessException(ErrCode.CODE_ACCOUNT_LOCKED, "连续失败次数过多，账号已锁定，请稍后再试");
            }
            throw new BusinessException(ErrCode.CODE_BAD_CREDENTIALS, "用户名或密码错误");
        }

        // 登录成功：清除失败计数，并在 session 中记录用户 ID 与本次登录时间
        stringRedisTemplate.delete(failKey);
        session.setAttribute(UserUtils.SESSION_KEY_USER_ID, user.getId());
        session.setAttribute(UserUtils.SESSION_KEY_LOGIN_TIME, LocalDateTime.now());

        return UserVO.from(user);
    }

    /**
     * 查询用户公开主页。
     *
     * @param id 用户ID
     * @return 不含 email/passwordHash 等敏感字段的公开资料；用户不存在抛 40400
     */
    @Override
    public UserVO getUserProfile(BigInteger id) {
        User user = this.getById(id);
        if (user == null) {
            throw new BusinessException(ErrCode.CODE_USER_NOT_FOUND, "用户不存在");
        }
        return UserVO.from(user);
    }

    /**
     * 编辑本人资料（仅昵称/简介/头像，其余字段不可改）。
     *
     * @param userId  当前登录用户ID
     * @param request 编辑资料请求参数
     * @return 更新后的本人完整信息（含 email）
     */
    @Override
    public SelfVO updateProfile(BigInteger userId, UpdateProfileRequest request) {
        // 拦截器已保证登录，但需确认用户仍存在
        if (this.getById(userId) == null) {
            throw new BusinessException(ErrCode.CODE_UNAUTHORIZED, "未登录或会话已过期");
        }

        // 昵称必填，去除首尾空白后校验长度
        String nickname = StringUtils.trimToNull(request.getNickname());
        if (nickname == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "昵称不能为空");
        }
        if (nickname.length() > NICKNAME_MAX_LENGTH) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "昵称长度不能超过 " + NICKNAME_MAX_LENGTH + " 个字符");
        }

        // bio 可选：未提供（null）保持不变；提供则校验并更新，空串视为清空（置 null）
        String rawBio = request.getBio();
        boolean bioProvided = rawBio != null;
        String bio = null;
        if (bioProvided) {
            String trimmedBio = rawBio.trim();
            if (trimmedBio.length() > BIO_MAX_LENGTH) {
                throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "简介长度不能超过 " + BIO_MAX_LENGTH + " 个字符");
            }
            bio = trimmedBio.isEmpty() ? null : trimmedBio;
        }

        // avatar 可选：未提供或空串保持不变；提供则校验并更新
        String avatar = StringUtils.trimToNull(request.getAvatar());
        if (avatar != null && avatar.length() > AVATAR_MAX_LENGTH) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "头像长度不能超过 " + AVATAR_MAX_LENGTH + " 个字符");
        }

        // 仅更新昵称/简介/头像三个字段，其余字段一律不写入（满足最小暴露与不可改约束）
        LambdaUpdateWrapper<User> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(User::getId, userId)
                .set(User::getNickname, nickname);
        if (bioProvided) {
            wrapper.set(User::getBio, bio);
        }
        if (avatar != null) {
            wrapper.set(User::getAvatar, avatar);
        }
        this.update(wrapper);

        // 重新查询，返回更新后的本人完整信息
        User updated = this.getById(userId);
        if (updated == null) {
            throw new BusinessException(ErrCode.CODE_UNAUTHORIZED, "未登录或会话已过期");
        }
        return SelfVO.from(updated);
    }

    /**
     * 注册参数校验，校验失败抛出 {@code 40001} 参数错误。
     */
    private void validateRegister(String username, String password, String nickname, String email) {
        if (username == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "用户名不能为空");
        }
        if (username.length() > USERNAME_MAX_LENGTH) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "用户名长度不能超过 " + USERNAME_MAX_LENGTH + " 个字符");
        }
        if (password == null || password.isEmpty()) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "密码不能为空");
        }
        if (password.length() < PASSWORD_MIN_LENGTH || password.length() > PASSWORD_MAX_LENGTH) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST,
                    "密码长度需在 " + PASSWORD_MIN_LENGTH + " 到 " + PASSWORD_MAX_LENGTH + " 之间");
        }
        if (nickname == null) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "昵称不能为空");
        }
        if (nickname.length() > NICKNAME_MAX_LENGTH) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "昵称长度不能超过 " + NICKNAME_MAX_LENGTH + " 个字符");
        }
        if (email != null && (email.length() > EMAIL_MAX_LENGTH || !email.matches(EMAIL_PATTERN))) {
            throw new BusinessException(ErrCode.CODE_BAD_REQUEST, "邮箱格式不正确");
        }
    }

    /**
     * 记录一次登录失败：用 Lua 脚本原子执行 INCR + 首次 EXPIRE，形成固定窗口。
     *
     * @param username 用户名
     * @return 自增后的失败次数
     */
    private long recordLoginFailure(String username) {
        String key = LOGIN_FAIL_KEY_PREFIX + username;
        // 原子执行 INCR + 首次 EXPIRE：计数 key 一定带有过期时间，窗口到期自动清零，避免永久锁定
        Long count = stringRedisTemplate.execute(
                INCR_AND_EXPIRE_SCRIPT,
                List.of(key),
                String.valueOf(FAIL_WINDOW_SECONDS));
        return count == null ? 0L : count;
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


}




