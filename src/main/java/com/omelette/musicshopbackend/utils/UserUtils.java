package com.omelette.musicshopbackend.utils;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 用户相关工具类
 *
 * <p>提供密码加密等与用户相关的通用静态方法。
 */
public class UserUtils {

    /** session 中存放已登录用户 ID 的属性名（登录接口写入、鉴权拦截器读取） */
    public static final String SESSION_KEY_USER_ID = "userId";

    /** session 中存放用户登录时间的属性名（登录接口写入、会话有效期拦截器校验并刷新） */
    public static final String SESSION_KEY_LOGIN_TIME = "loginTime";

    /**
     * BCrypt 加密器。
     *
     * <p>BCryptPasswordEncoder 内部会为每次加密自动生成随机的盐（salt），
     * 因此相同的明文每次加密得到的密文都不相同，安全性更高。
     * 该实例线程安全，可作为静态常量复用。
     */
    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();

    /** 私有构造方法，禁止实例化。 */
    private UserUtils() {}

    /**
     * 将明文密码加密为 BCrypt 密文。
     *
     * <p>BCrypt 是一种基于 Blowfish 的哈希算法，自带盐值且计算开销可配置，
     * 是目前主流的密码存储方案。默认强度为 10（2^10 次迭代）。
     *
     * @param rawPassword 明文密码，不能为空
     * @return 加密后的 BCrypt 密文（格式形如 $2a$10$...）
     * @throws IllegalArgumentException 当 rawPassword 为 null 或空字符串时抛出
     */
    public static String encodePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.isEmpty()) {
            throw new IllegalArgumentException("明文密码不能为空");
        }
        return PASSWORD_ENCODER.encode(rawPassword);
    }

    /**
     * 校验明文密码是否与已存储的 BCrypt 密文匹配。
     *
     * @param rawPassword     待校验的明文密码
     * @param encodedPassword 已存储的 BCrypt 密文
     * @return 匹配返回 true，否则返回 false
     */
    public static boolean matchesPassword(String rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null) {
            return false;
        }
        return PASSWORD_ENCODER.matches(rawPassword, encodedPassword);
    }
}
