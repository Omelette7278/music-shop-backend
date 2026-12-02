package com.omelette.musicshopbackend.service.impl;


import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.omelette.musicshopbackend.domain.Product;
import com.omelette.musicshopbackend.service.ProductService;
import com.omelette.musicshopbackend.mapper.ProductMapper;
import org.springframework.stereotype.Service;

/**
* @author 20532
* @description 针对表【product(商品表)】的数据库操作Service实现
* @createDate 2026-12-02 20:45:00
*/
@Service
public class ProductServiceImpl extends ServiceImpl<ProductMapper, Product>
    implements ProductService {

}
