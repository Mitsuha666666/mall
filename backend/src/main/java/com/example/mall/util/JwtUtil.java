package com.example.mall.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT 工具类 —— 登录令牌的"造"与"验"。
 *
 * 【30 秒看懂 JWT】
 *   登录成功后服务器发给客户端一个长字符串：xxx.yyy.zzz（用两个点分三段）
 *   xxx = 头部（算法名，base64）  yyy = 载荷（里面放 userId、过期时间，base64）
 *   zzz = 签名（用只有服务器知道的密钥对前两段算出来的）
 *
 *   为什么安全？客户端可以自己看 yyy（所以【绝不能放密码】），
 *  但改不动——改了任何一段，签名就对不上，服务器直接拒收。
 *   为什么流行？服务器不用存 session，客户端每次带上它就是"证明我是我"。
 *
 *   注意：base64 不是加密！载荷是"可读不可改"，不是"不可读"。
 */
@Component
public class JwtUtil {

    @Value("${mall.jwt.secret}")
    private String secret;

    @Value("${mall.jwt.expire-seconds}")
    private long expireSeconds;

    private SecretKey key() {
        // HS256 对称签名：造令牌和验令牌用同一把密钥（所以密钥绝不能泄露）
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /** 造令牌：载荷里只放 userId（最小化原则，想要啥信息查库就行） */
    public String createToken(Long userId) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))                       // 载荷主体 = userId                .issuedAt(now)                                            // 签发时间
                .expiration(new Date(now.getTime() + expireSeconds * 1000))  // 过期时间
                .signWith(key())                                       // 用密钥签名
                .compact();                                            // 拼成 xxx.yyy.zzz
    }

    /**
     * 验令牌并取出 userId。
     * 签名不对 / 被篡改 / 已过期 → jjwt 抛异常，调用方按"未登录"处理。
     */
    public Long parseUserId(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key())          // 验签
                .build()
                .parseSignedClaims(token)   // 解析（顺带校验过期时间）
                .getPayload();
        return Long.parseLong(claims.getSubject());
    }

    /** 令牌有效期（秒），Redis 存 token 时要用它设置同款 TTL */
    public long getExpireSeconds() {
        return expireSeconds;
    }
}
