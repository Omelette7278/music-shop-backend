package com.omelette.musicshopbackend.interceptor;

import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.Response;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器。
 * <p>
 * 通过 {@link RestControllerAdvice} 注解注册为全局异常切面：
 * 该注解包含 {@code @Component}，会被 Spring 组件扫描自动注册，因此无需在 config 包中重复声明 Bean。
 * 分别兜底处理业务异常 {@link BusinessException} 与未捕获的运行时异常 {@link RuntimeException}。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 服务端未知异常的错误码 */
    private static final int CODE_SERVER_ERROR = 50000;

    /** 服务端未知异常对外提示信息 */
    private static final String MSG_SERVER_ERROR = "服务器内部错误";

    /**
     * 处理业务异常，直接返回业务错误码与提示信息。
     *
     * @param e 业务异常
     */
    @ExceptionHandler(BusinessException.class)
    public Response<Void> handleBusinessException(BusinessException e) {
        return Response.error(e.getCode(), e.getMessage());
    }

    /**
     * 兜底处理未捕获的运行时异常，记录日志并返回通用错误信息，避免异常细节泄露给前端。
     *
     * @param e 运行时异常
     */
    @ExceptionHandler(RuntimeException.class)
    public Response<Void> handleRuntimeException(RuntimeException e) {
        log.error("未捕获的运行时异常", e);
        return Response.error(CODE_SERVER_ERROR, MSG_SERVER_ERROR);
    }
}
