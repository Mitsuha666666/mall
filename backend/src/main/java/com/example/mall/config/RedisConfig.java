package com.example.mall.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Redis 配置类 —— 解决一个具体问题：【存进 Redis 的内容"长什么样"】。
 *
 * 背景：Java 对象是内存里的二进制结构，Redis 里只认"字节流"，
 *      所以存之前要把对象 → 字节（序列化），取的时候字节 → 对象（反序列化）。
 *      用哪种格式序列化，决定了你在 Redis 里看到什么：
 *
 *   默认 JDK 序列化：\xac\xed\x00\x05... 一串乱码 —— 人没法读，也没法用 redis-cli 调试
 *   本配置 JSON 序列化：{"id":1,"name":"iPhone"} —— 肉眼可读！排查问题全靠它
 *
 * RedisTemplate<String, Object> 和 Spring 自带的 StringRedisTemplate 的分工：
 *   - StringRedisTemplate：value 就是纯字符串（验证码、计数器）—— Phase 0 演示用它
 *   - 本类的 RedisTemplate：value 是 Java 对象（商品缓存等）—— Phase 2 开始用它
 */
@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory factory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);

        // key 用字符串序列化：Redis 里看到的是 "user:1001" 而不是乱码
        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        // value 用 JSON 序列化：对象存进去是可读的 JSON，取回来自动还原成对象
        GenericJackson2JsonRedisSerializer jsonSerializer = new GenericJackson2JsonRedisSerializer();

        // key 和 hash 的 field 都用字符串（我们设计的 key 都是 "xxx:yyy:zzz" 形式）
        template.setKeySerializer(stringSerializer);
        template.setHashKeySerializer(stringSerializer);
        template.setValueSerializer(jsonSerializer);
        template.setHashValueSerializer(jsonSerializer);

        template.afterPropertiesSet();   // 校验配置完整性，Spring 官方要求调一下
        return template;
    }
}
