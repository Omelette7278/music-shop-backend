package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.domain.User;
import com.omelette.musicshopbackend.service.UserService;
import com.omelette.musicshopbackend.mapper.UserMapper;
import org.springframework.stereotype.Service;

/**
* @author 20532
* @description 针对表【user(用户表)】的数据库操作Service实现
* @createDate 2026-12-02 18:03:53
*/
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User>
    implements UserService {

}




