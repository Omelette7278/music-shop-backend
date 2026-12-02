package com.omelette.musicshopbackend.domain;

import com.baomidou.mybatisplus.annotation.*;

import java.math.BigInteger;
import java.util.Date;
import lombok.Data;

/**
 * 用户表
 * @TableName user
 */
@TableName(value ="users")
@Data
public class User {
    /**
     * 用户ID
     */
    @TableId(type = IdType.AUTO)
    private BigInteger id;

    /**
     * 用户名（登录名，唯一）
     */
    private String username;

    /**
     * BCrypt 密码哈希
     */
    private String passwordHash;

    /**
     * 昵称
     */
    private String nickname;

    /**
     * 邮箱（可选，唯一）
     */
    private String email;

    /**
     * 头像占位（颜色/emoji）
     */
    private String avatar;

    /**
     * 个人简介
     */
    private String bio;

    /**
     * 注册时间
     */
    private Date createdAt;

    /**
     * 更新时间
     */
    private Date updatedAt;

    /**
     *
     */
    @TableLogic
    private Integer isDeleted;
}
