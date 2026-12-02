package com.omelette.musicshopbackend.common;

/**
 * 业务异常。
 * <p>
 * 用于在业务逻辑中主动抛出可预期的错误，携带业务错误码 {@code code} 与提示信息 {@code message}，
 * 由全局异常处理器 {@code GlobalExceptionHandler} 统一捕获并转换为 {@link Response}。
 */
public class BusinessException extends RuntimeException {

    /** 业务错误码 */
    private final Integer code;

    /** 错误提示信息 */
    private final String message;

    /**
     * 构造业务异常。
     *
     * @param code    业务错误码
     * @param message 错误提示信息
     */
    public BusinessException(Integer code, String message) {
        super(message);
        this.code = code;
        this.message = message;
    }

    /**
     * 获取业务错误码。
     */
    public Integer getCode() {
        return code;
    }

    /**
     * 获取错误提示信息。
     */
    @Override
    public String getMessage() {
        return message;
    }
}
