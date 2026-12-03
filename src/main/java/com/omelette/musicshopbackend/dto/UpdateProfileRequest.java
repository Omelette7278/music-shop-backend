package com.omelette.musicshopbackend.dto;

import lombok.Data;

/**
 * 编辑本人资料请求参数。
 *
 * <p>对应 {@code PUT /users/me} 的请求体，仅允许修改昵称、简介、头像三个字段，
 * 其余敏感字段（用户名、密码、邮箱、时间戳、逻辑删除标记等）由服务端保证不可修改。
 */
@Data
public class UpdateProfileRequest {

    /** 昵称，必填，长度 1-32 */
    private String nickname;

    /** 个人简介，可选，长度不超过 255，可空 */
    private String bio;

    /** 头像占位（颜色 hex 如 #2b6cb0 或 emoji），可选，默认 default */
    private String avatar;
}
