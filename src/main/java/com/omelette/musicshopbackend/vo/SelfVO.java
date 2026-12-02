package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.User;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;

/**
 * 本人完整信息视图对象。
 *
 * <p>仅用于 {@code GET /auth/me} 等“查看自己”的场景，在公开资料的基础上额外包含 {@code email}，
 * 仍不包含 {@code passwordHash}。
 */
@Data
public class SelfVO {

    /** 用户ID */
    private BigInteger id;

    /** 用户名 */
    private String username;

    /** 昵称 */
    private String nickname;

    /** 邮箱 */
    private String email;

    /** 头像占位（颜色/emoji） */
    private String avatar;

    /** 个人简介 */
    private String bio;

    /** 注册时间 */
    private Date createdAt;

    /**
     * 将用户实体转换为本人完整信息视图对象。
     *
     * @param user 用户实体
     * @return 包含邮箱的本人完整信息视图对象
     */
    public static SelfVO from(User user) {
        SelfVO vo = new SelfVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setEmail(user.getEmail());
        vo.setAvatar(user.getAvatar());
        vo.setBio(user.getBio());
        vo.setCreatedAt(user.getCreatedAt());
        return vo;
    }
}
