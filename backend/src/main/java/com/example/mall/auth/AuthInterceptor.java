package com.example.mall.auth;

import com.example.mall.common.UserContext;
import com.example.mall.util.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录拦截器 —— 所有需要登录的接口，进来先过这一关。
 *
 * 流程：取 Authorization 请求头 → 验 JWT 拿 userId → 查 Redis 确认 token 没被注销
 *      → 通过：把 userId 放进 UserContext 继续走业务
 *      → 不过：直接返回"未登录"，业务代码根本不会执行
 *
 * 【为什么 JWT 有效还要查一次 Redis？】
 *   JWT 是无状态的：只要签名对、没过期，它一直有效——这是优点也是缺点：
 *   用户点了"退出登录"、或被管理员封号，JWT 本身收不回来。
 *   解决：登录时我们在 Redis 存了 token（见 UserService.login），
 *        这里每请求查一次，Redis 里没有 = 已注销，拒之门外。
 *        代价是每请求多一次 Redis GET（约 0.x 毫秒），换"可控的登录状态"，值得。
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final StringRedisTemplate redis;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // CORS 预检请求（OPTIONS）不带业务数据，直接放行
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String header = request.getHeader("Authorization");
        // 前端约定：请求头带 "Authorization: Bearer xxx.yyy.zzz"
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                Long userId = jwtUtil.parseUserId(token);   // 签名错/过期会抛异常
                String alive = redis.opsForValue().get("auth:token:" + token);
                // Redis 里还在 = 没注销过
                if (alive != null && alive.equals(String.valueOf(userId))) {
                    UserContext.set(userId, token);   // 交给业务层使用
                    return true;                      // 放行
                }
            } catch (Exception ignored) {
                // 解析失败一律按未登录处理（往下统一返回，不细说原因防探测）
            }
        }

        // 未登录：直接写响应体结束请求（不再进 Controller）
        // HTTP 状态码保持 200，用业务码 40100 表达"未登录"——和 Result 体系一致，前端只看 code
        response.setStatus(200);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":40100,\"message\":\"未登录或登录已过期\",\"data\":null}");
        return false;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        // ★ 必须清理！Tomcat 线程池复用线程，不清 ThreadLocal 会把上个用户"带给"下个请求
        UserContext.clear();
    }
}
