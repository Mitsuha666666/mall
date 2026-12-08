package com.example.mall.config;

import com.example.mall.auth.AuthInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 配置 —— 把拦截器"装"进 Spring MVC 的请求处理链。
 *
 * 拦截器本身只是个类，不注册就不生效；这里声明：
 *   哪些路径【要过安检】（/api/**）
 *   哪些路径【免安检】（验证码、注册、登录 —— 这时候还没有"登录"这回事）
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")                 // 所有业务接口默认要登录
                .excludePathPatterns(                        // 白名单：还没登录就能调的
                        "/api/user/captcha",
                        "/api/user/register",
                        "/api/user/login",
                        // Phase 2：逛商品（分类/商品列表/详情）不需要登录 —— 和淘宝一样，
                        // 只有加购/下单（Phase 3 起）才强制登录
                        "/api/category/**",
                        "/api/spu/**",
                        // Phase 5：秒杀活动详情公开看（单段 * 只匹配 /api/seckill/1 这种，
                        // 匹配不到 /api/seckill/1/buy —— 抢购接口仍然要登录，精确白名单）
                        "/api/seckill/*"
                );
    }
}
