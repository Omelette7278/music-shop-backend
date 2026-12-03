package com.omelette.musicshopbackend.common;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 登录鉴权注解。
 * <p>
 * 标注在控制器类或方法上，表示访问该资源需要已登录（服务端 session 中保存了用户 ID）。
 * 由 {@code AuthInterceptor} 在进入处理器方法前进行校验，未登录时抛出
 * {@link BusinessException}(40100)，由全局异常处理器统一返回 HTTP 401。
 * <p>
 * 支持两种标注粒度：
 * <ul>
 *     <li>类级 —— 作用于该控制器内全部方法</li>
 *     <li>方法级 —— 仅作用于单个方法（优先级高于类级）</li>
 * </ul>
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireLogin {
}
