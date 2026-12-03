package com.omelette.musicshopbackend.interceptor;

import com.omelette.musicshopbackend.common.BusinessException;
import com.omelette.musicshopbackend.common.RequireLogin;
import com.omelette.musicshopbackend.utils.UserUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录鉴权拦截器（Cookie + Session 方案）。
 * <p>
 * 拦截所有标注了 {@link RequireLogin} 的处理器方法（含类级标注），通过服务端
 * {@link HttpSession} 校验是否已登录：
 * <ul>
 *     <li>已登录 —— 放行</li>
 *     <li>未登录 —— 抛出 {@link BusinessException}(40100)，由全局异常处理器统一返回 HTTP 401</li>
 * </ul>
 * <p>
 * Session 的定位依赖 Cookie 中的 {@code JSESSIONID}，分离部署时需开启 CORS 并允许携带 Cookie。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    /** 未登录错误码，与全局异常处理约定一致（40100 / 100 -> HTTP 401） */
    private static final int CODE_UNAUTHORIZED = 40100;

    /** 未登录统一提示信息 */
    private static final String MSG_UNAUTHORIZED = "未登录或会话已过期";

    /**
     * 在处理器方法执行前鉴权。
     *
     * @param request  当前请求
     * @param response 当前响应
     * @param handler  目标处理器（Spring MVC 的控制器方法）
     * @return true 放行；未登录时抛出 {@link BusinessException} 而非返回 false，便于走统一异常处理
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 仅对 Spring MVC 的处理器方法（Controller 方法）鉴权，静态资源等其它 handler 直接放行
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        // 方法或所在类上标注了 @RequireLogin 才需要鉴权
        if (!isRequireLogin(handlerMethod)) {
            return true;
        }

        // 读取 session（不新建），session 不存在或未写入用户 ID 视为未登录
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute(UserUtils.SESSION_KEY_USER_ID) == null) {
            throw new BusinessException(CODE_UNAUTHORIZED, MSG_UNAUTHORIZED);
        }
        return true;
    }

    /**
     * 判断处理器方法是否需要登录鉴权：方法级注解优先，其次类级注解。
     *
     * @param handlerMethod 处理器方法
     * @return 需要鉴权返回 true
     */
    private boolean isRequireLogin(HandlerMethod handlerMethod) {
        if (handlerMethod.hasMethodAnnotation(RequireLogin.class)) {
            return true;
        }
        // 类级注解兜底，作用于控制器内所有方法
        return handlerMethod.getBeanType().isAnnotationPresent(RequireLogin.class);
    }
}
