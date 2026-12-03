package com.omelette.musicshopbackend.interceptor;

import com.omelette.musicshopbackend.utils.UserUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.LocalDateTime;

/**
 * 登录会话有效期拦截器。
 * <p>
 * 拦截所有控制器方法，针对「已登录」的请求做会话滑动过期处理：
 * <ul>
 *     <li>session 不存在或没有登录状态 —— 直接放行</li>
 *     <li>登录态且距上次登录时间已超过 {@code LOGIN_EXPIRE_DAYS} 天 —— 使 session 失效，强制重新登录</li>
 *     <li>登录态且未过期 —— 将 session 中的登录时间刷新为当前时间</li>
 * </ul>
 * <p>
 * 本拦截器必须先于 {@link AuthInterceptor} 执行，确保会话过期失效后，鉴权拦截器能立即拦截到未登录请求。
 */
@Component
public class SessionExpireInterceptor implements HandlerInterceptor {

    /** 登录有效期（天）：超过该时长未访问即视为登录过期 */
    private static final long LOGIN_EXPIRE_DAYS = 7;

    /**
     * 在所有控制器方法执行前检查并刷新登录会话有效期。
     *
     * @param request  当前请求
     * @param response 当前响应
     * @param handler  目标处理器
     * @return true 放行；无论是否过期均返回 true，过期处理交给后续鉴权拦截器与业务逻辑
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 仅处理控制器方法，静态资源等其它 handler 直接放行
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        // 不新建 session；无 session 说明未登录，直接放行
        HttpSession session = request.getSession(false);
        if (session == null) {
            return true;
        }

        // session 中没有登录用户 ID，说明未登录（或已登出），直接放行
        if (session.getAttribute(UserUtils.SESSION_KEY_USER_ID) == null) {
            return true;
        }

        // 已登录：读取上次登录时间，判断是否已过期
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime loginTime = getLoginTime(session);

        // 登录时间缺失或已超过有效期，使 session 失效，强制重新登录
        if (loginTime == null || loginTime.isBefore(now.minusDays(LOGIN_EXPIRE_DAYS))) {
            session.invalidate();
            return true;
        }

        // 未过期：刷新登录时间为当前时间，实现滑动过期
        session.setAttribute(UserUtils.SESSION_KEY_LOGIN_TIME, now);
        return true;
    }

    /**
     * 从 session 中读取登录时间，缺失或类型异常时返回 null。
     *
     * @param session 当前会话
     * @return 登录时间，或 null
     */
    private LocalDateTime getLoginTime(HttpSession session) {
        Object attr = session.getAttribute(UserUtils.SESSION_KEY_LOGIN_TIME);
        return attr instanceof LocalDateTime time ? time : null;
    }
}
