package com.example.mall.common;

/**
 * 当前登录用户信息（请求级缓存）。
 *
 * 为什么需要它？
 *   拦截器解析完 token 知道了"你是谁"，但 Controller/Service 层不方便层层传参，
 *   于是放到 ThreadLocal —— 【当前这个请求的线程】里存一份，谁要用谁取。
 *
 * 为什么叫 ThreadLocal？
 *   每个请求占用一个线程处理；ThreadLocal 是"线程私有的小抽屉"，
 *   A 请求线程放的东西，B 请求线程看不到 —— 天然隔离，不需要加锁。
 *
 * 【面试高频坑】用完必须 clear()！
 *   Tomcat 的线程是复用的（线程池），请求结束后线程不销毁、回池里接下一个请求。
 *   不清理的话：下一个请求的线程还"记得"上一个用户的 userId —— 串号事故！
 *   所以 AuthInterceptor 的 afterCompletion 里无条件 clear()。
 */
public class UserContext {

    private static final ThreadLocal<Long> USER_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> TOKEN = new ThreadLocal<>();

    public static void set(Long userId, String token) {
        USER_ID.set(userId);
        TOKEN.set(token);
    }

    /** 当前登录用户 id（未登录时为 null） */
    public static Long getUserId() {
        return USER_ID.get();
    }

    /** 当前请求的原始 token（退出登录时要拿它去 Redis 删） */
    public static String getToken() {
        return TOKEN.get();
    }

    public static void clear() {
        USER_ID.remove();
        TOKEN.remove();
    }
}
