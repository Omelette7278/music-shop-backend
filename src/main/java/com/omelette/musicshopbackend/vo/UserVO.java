package com.omelette.musicshopbackend.vo;

import com.omelette.musicshopbackend.domain.User;
import lombok.Data;

import java.math.BigInteger;
import java.util.Date;

/**
 * 用户公开资料视图对象。
 *
 * <p>用于对外返回用户的基础公开信息，<b>不包含</b> {@code email}、{@code passwordHash}
 * 等敏感字段，避免泄露隐私数据。
 */
@Data
public class UserVO {

    /** 用户ID */
    private BigInteger id;

    /** 用户名 */
    private String username;

    /** 昵称 */
    private String nickname;

    /** 头像占位（颜色/emoji） */
    private String avatar;

    /** 个人简介 */
    private String bio;

    /** 注册时间 */
    private Date createdAt;

    /**
     * 将用户实体转换为公开资料视图对象。
     *
     * @param user 用户实体
     * @return 不含敏感字段的公开资料视图对象
     */
    public static UserVO from(User user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        vo.setAvatar(user.getAvatar());
        vo.setBio(user.getBio());
        vo.setCreatedAt(user.getCreatedAt());
        return vo;
    }
}
