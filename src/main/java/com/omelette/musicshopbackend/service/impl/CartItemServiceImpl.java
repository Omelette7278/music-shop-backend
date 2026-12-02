package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.domain.CartItem;
import com.omelette.musicshopbackend.service.CartItemService;
import com.omelette.musicshopbackend.mapper.CartItemMapper;
import org.springframework.stereotype.Service;

/**
* @author 20532
* @description 针对表【cartItem(购物车条目表)】的数据库操作Service实现
* @createDate 2026-12-02 20:45:00
*/
@Service
public class CartItemServiceImpl extends ServiceImpl<CartItemMapper, CartItem>
    implements CartItemService {

}
