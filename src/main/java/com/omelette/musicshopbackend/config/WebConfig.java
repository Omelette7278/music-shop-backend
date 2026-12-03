package com.omelette.musicshopbackend.config;

import com.omelette.musicshopbackend.interceptor.AuthInterceptor;
import com.omelette.musicshopbackend.interceptor.SessionExpireInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置。
 * <p>
 * 注册两个拦截器，均作用于所有请求路径：
 * <ul>
 *     <li>{@link SessionExpireInterceptor} —— 登录会话有效期拦截器，先执行</li>
 *     <li>{@link AuthInterceptor} —— 登录鉴权拦截器，后执行</li>
 * </ul>
 * 是否真正需要鉴权由拦截器内部依据 {@code @RequireLogin} 注解与 session 状态自行判断，故无需在此指定细粒度路径。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** 登录会话有效期拦截器 */
    private final SessionExpireInterceptor sessionExpireInterceptor;

    /** 登录鉴权拦截器 */
    private final AuthInterceptor authInterceptor;

    /**
     * 构造注入两个拦截器。
     *
     * @param sessionExpireInterceptor 会话有效期拦截器（Spring 管理的单例 Bean）
     * @param authInterceptor          登录鉴权拦截器（Spring 管理的单例 Bean）
     */
    @Autowired
    public WebConfig(SessionExpireInterceptor sessionExpireInterceptor, AuthInterceptor authInterceptor) {
        this.sessionExpireInterceptor = sessionExpireInterceptor;
        this.authInterceptor = authInterceptor;
    }

    /**
     * 将两个拦截器按顺序注册到拦截器链。
     *
     * <p>order 数值越小越先执行：会话有效期拦截器必须先行，
     * 以便在会话过期失效后，鉴权拦截器能立即拦截到未登录请求。
     *
     * @param registry 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(sessionExpireInterceptor).addPathPatterns("/**").order(0);
        registry.addInterceptor(authInterceptor).addPathPatterns("/**").order(1);
    }
}
