package com.omelette.musicshopbackend.common;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 通用响应包装类。
 * <p>
 * 所有接口统一返回该结构，通过业务码 {@code code} 区分处理结果：
 * <ul>
 *     <li>{@code 0} —— 成功</li>
 *     <li>{@code 4xxxx} —— 业务异常（客户端/业务侧错误）</li>
 *     <li>{@code 5xxxx} —— 服务端异常</li>
 * </ul>
 *
 * @param <T> 业务数据类型
 */
@Data
@AllArgsConstructor
public class Response<T> {

    /** 成功状态码 */
    private static final int CODE_SUCCESS = 0;

    /** 服务端未知异常默认状态码 */
    private static final int CODE_SERVER_ERROR = 50000;

    /** 成功时默认提示信息 */
    private static final String MSG_SUCCESS = "ok";

    /** 业务状态码，0 表示成功 */
    private Integer code;

    /** 业务数据，可为空 */
    private T data;

    /** 提示信息 */
    private String message;

    /**
     * 成功（无数据），code 为 0。
     */
    public static <T> Response<T> ok() {
        return new Response<>(CODE_SUCCESS, null, MSG_SUCCESS);
    }

    /**
     * 成功（携带数据），code 为 0。
     *
     * @param data 业务数据
     */
    public static <T> Response<T> ok(T data) {
        return new Response<>(CODE_SUCCESS, data, MSG_SUCCESS);
    }

    /**
     * 失败（自定义错误码与提示信息）。
     *
     * @param code    错误码
     * @param message 提示信息
     */
    public static <T> Response<T> error(Integer code, String message) {
        return new Response<>(code, null, message);
    }

    /**
     * 服务端异常（使用默认 5xxxx 错误码）。
     *
     * @param message 提示信息
     */
    public static <T> Response<T> error(String message) {
        return new Response<>(CODE_SERVER_ERROR, null, message);
    }
}
