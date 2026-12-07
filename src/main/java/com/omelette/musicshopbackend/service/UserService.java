package com.omelette.musicshopbackend.service;


import com.baomidou.mybatisplus.spring.service.IService;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.dto.LoginRequest;
import com.omelette.musicshopbackend.dto.RegisterRequest;
import com.omelette.musicshopbackend.dto.UpdateProfileRequest;
import com.omelette.musicshopbackend.vo.SelfVO;
import com.omelette.musicshopbackend.vo.UserVO;
import jakarta.servlet.http.HttpSession;

import java.math.BigInteger;

/**
* @author 20532
* @description 针对表【user(用户表)】的数据库操作Service
* @createDate 2026-12-02 18:03:53
*/
public interface UserService extends IService<User> {
    UserVO register(RegisterRequest request);
    UserVO login(LoginRequest request, HttpSession session);

    /**
     * 查询用户公开主页（不含 email/passwordHash 等敏感字段）。
     *
     * @param id 用户ID
     * @return 公开资料；用户不存在抛 40400
     */
    UserVO getUserProfile(BigInteger id);

    /**
     * 编辑本人资料（仅昵称/简介/头像，其余字段不可改）。
     *
     * @param userId  当前登录用户ID
     * @param request 编辑资料请求参数
     * @return 更新后的本人完整信息（含 email）
     */
    SelfVO updateProfile(BigInteger userId, UpdateProfileRequest request);
}
