package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 登录请求参数。
 *
 * <p>对应 {@code POST /auth/login} 的请求体，服务端据此查询用户并校验密码。
 */
@Data
public class LoginRequest {

    /** 用户名 */
    private String username;

    /** 明文密码 */
    private String password;
}
