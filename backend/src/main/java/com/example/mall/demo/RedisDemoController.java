package com.example.mall.demo;

import com.example.mall.common.Result;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Redis 入门体验接口（Phase 0 专用，正式业务上线前删掉）。
 *
 * 目的：用 4 个接口把 Redis 最核心的 4 个动作亲手跑一遍——
 *   写入(SET) / 读取(GET) / 看剩余寿命(TTL) / 删除(DEL)
 *
 * 用的是 StringRedisTemplate（Spring Boot 自带，专门操作字符串类型的 value）。
 * 为什么演示用它而不是我们自己配的 RedisTemplate？
 *   Redis 入门阶段所有值都是字符串，它最简单直接；
 *   等 Phase 2 要缓存整个对象时，再换我们配置的 JSON 版本，一对比就懂了。
 */
@RestController
@RequestMapping("/redis-demo")
public class RedisDemoController {

    // Spring Boot 自动装配好的 Redis 客户端，拿来就用
    private final StringRedisTemplate redis;

    // 构造器注入：Spring 看到唯一构造方法，会自动把 StringRedisTemplate 的 Bean 塞进来
    // （对比 @Autowired 字段注入，构造器注入更利于测试、依赖一眼看清）
    public RedisDemoController(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * 1. 写入 —— 对应 Redis 命令： SET key value EX 60
     *    例：POST /redis-demo?key=hello&value=world&ttlSeconds=60
     */
    @PostMapping
    public Result<Map<String, Object>> set(@RequestParam String key,
                                           @RequestParam String value,
                                           @RequestParam(defaultValue = "60") long ttlSeconds) {
        // opsForValue() = 操作"字符串类型"的 value（Redis 5 种数据结构之一）
        // 一行代码干了两件事：写入 key=value，并设置 ttlSeconds 秒后自动过期
        redis.opsForValue().set(key, value, ttlSeconds, TimeUnit.SECONDS);

        Map<String, Object> data = new HashMap<>();
        data.put("key", key);
        data.put("value", value);
        data.put("ttlSeconds", ttlSeconds);
        return Result.ok(data);
    }

    /**
     * 2. 读取 —— 对应 Redis 命令： GET key
     *    例：GET /redis-demo?key=hello
     *    注意：key 不存在或已过期，GET 返回的是 null，不是报错 —— 这是 Redis 的常态，
     *         业务里都要按"可能为 null"来写（Phase 2 讲缓存时会反复用到这点）。
     */
    @GetMapping
    public Result<Map<String, Object>> get(@RequestParam String key) {
        String value = redis.opsForValue().get(key);

        Map<String, Object> data = new HashMap<>();
        data.put("key", key);
        data.put("value", value);                                   // 可能为 null
        data.put("exists", value != null);
        data.put("ttlSeconds", redis.getExpire(key, TimeUnit.SECONDS)); // -1=永不过期，-2=不存在
        return Result.ok(data);
    }

    /**
     * 3. 删除 —— 对应 Redis 命令： DEL key
     *    例：DELETE /redis-demo?key=hello
     */
    @DeleteMapping
    public Result<Map<String, Object>> delete(@RequestParam String key) {
        Boolean deleted = redis.delete(key);

        Map<String, Object> data = new HashMap<>();
        data.put("key", key);
        data.put("deleted", Boolean.TRUE.equals(deleted));
        return Result.ok(data);
    }
}
