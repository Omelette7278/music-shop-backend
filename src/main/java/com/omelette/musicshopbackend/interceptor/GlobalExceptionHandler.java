package com.omelette.musicshopbackend.interceptor;

import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.Response;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器。
 * <p>
 * 通过 {@link RestControllerAdvice} 注解注册为全局异常切面：
 * 该注解包含 {@code @Component}，会被 Spring 组件扫描自动注册，因此无需在 config 包中重复声明 Bean。
 * 分别兜底处理业务异常 {@link BusinessException}、请求体解析异常 {@link HttpMessageNotReadableException}
 * 与未捕获的运行时异常 {@link RuntimeException}。
 * <p>
 * 返回值统一使用 {@link ResponseEntity}，同时设置响应体中的业务码 {@code code} 与 HTTP 状态码，
 * 二者保持一致（业务码为 5 位，除以 100 即为其对应的 HTTP 状态码，如 {@code 40101 -> 401}）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 服务端未知异常的错误码 */
    private static final int CODE_SERVER_ERROR = 50000;

    /** 请求体格式错误的错误码（JSON 解析失败） */
    private static final int CODE_BAD_BODY = 40002;

    /** 服务端未知异常对外提示信息 */
    private static final String MSG_SERVER_ERROR = "服务器内部错误";

    /** 请求体格式错误对外提示信息 */
    private static final String MSG_BAD_BODY = "请求体格式错误";

    /**
     * 处理业务异常，返回业务错误码与提示信息，并设置对应的 HTTP 状态码。
     *
     * @param e 业务异常
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Response<Void>> handleBusinessException(BusinessException e) {
        // 业务码为 5 位，除以 100 得到对应的 HTTP 状态码（如 40101 -> 401）
        int httpStatus = e.getCode() / 100;
        return ResponseEntity.status(httpStatus)
                .body(Response.error(e.getCode(), e.getMessage()));
    }

    /**
     * 处理请求体解析失败（如 JSON 格式错误），统一返回 {@code 40002}。
     *
     * @param e 请求体不可读异常
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Response<Void>> handleHttpMessageNotReadableException(HttpMessageNotReadableException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Response.error(CODE_BAD_BODY, MSG_BAD_BODY));
    }

    /**
     * 兜底处理未捕获的运行时异常，记录日志并返回通用错误信息，避免异常细节泄露给前端。
     *
     * @param e 运行时异常
     */
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Response<Void>> handleRuntimeException(RuntimeException e) {
        log.error("未捕获的运行时异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Response.error(CODE_SERVER_ERROR, MSG_SERVER_ERROR));
    }
}
