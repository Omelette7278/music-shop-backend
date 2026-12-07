package com.omelette.musicshopbackend.constant;

public interface ErrCode {

    /** 参数错误业务码（40001 / 100 -> HTTP 400） */
    int CODE_BAD_REQUEST = 40001;

    /** 未登录或会话已过期业务码（40100 / 100 -> HTTP 401） */
    int CODE_UNAUTHORIZED = 40100;

    /** 用户名或密码错误业务码（40101 / 100 -> HTTP 401） */
    int CODE_BAD_CREDENTIALS = 40101;

    /** 账号已锁定业务码（40102 / 100 -> HTTP 401） */
    int CODE_ACCOUNT_LOCKED = 40102;

    /** 无权操作该商品业务码（40301 / 100 -> HTTP 403） */
    int CODE_FORBIDDEN = 40301;

    /** 资源不存在（用户等）业务码（40400 / 100 -> HTTP 404） */
    int CODE_USER_NOT_FOUND = 40400;

    /** 商品不存在或已下架业务码（40401 / 100 -> HTTP 404） */
    int CODE_PRODUCT_NOT_FOUND = 40401;

    /** 资源不存在（通用 404）业务码（40400 / 100 -> HTTP 404） */
    int CODE_NOT_FOUND = 40400;

    /** 用户名或邮箱已存在业务码（40901 / 100 -> HTTP 409） */
    int CODE_USER_EXISTS = 40901;

    /** 库存不足业务码（40902 / 100 -> HTTP 409） */
    int CODE_STOCK_NOT_ENOUGH = 40902;

    /** 服务器内部错误业务码（50000 / 100 -> HTTP 500） */
    int CODE_INTERNAL_ERROR = 50000;

}
