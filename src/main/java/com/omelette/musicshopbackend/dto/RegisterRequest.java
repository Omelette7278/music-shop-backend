package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 注册请求参数。
 *
 * <p>对应 {@code POST /auth/register} 的请求体，字段为前端提交的原始值，
 * 服务端在写入前会进行参数校验、唯一性校验，并将明文密码使用 BCrypt 加密后存储。
 */
@Data
public class RegisterRequest {

    /** 用户名（登录名，唯一），必填 */
    private String username;

    /** 明文密码，必填，服务端加密后存储 */
    private String password;

    /** 昵称，必填 */
    private String nickname;

    /** 邮箱（可选，唯一） */
    private String email;
}
