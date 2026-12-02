package com.omelette.musicshopbackend.controller;

import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.Response;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 测试控制器，用于验证基础链路（健康检查、全局异常处理）。
 */
@RestController
public class TestController {

    /**
     * 健康检查接口：返回最简单的成功响应，code 为 0。
     */
    @GetMapping("/health")
    public Response<Void> health() {
        return Response.ok();
    }

    /**
     * 测试全局异常处理：主动抛出业务异常，code 为 40000。
     */
    @GetMapping("/panic")
    public Response<Void> panic() {
        throw new BusinessException(40000, "业务异常测试");
    }
}
