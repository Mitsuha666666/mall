package com.example.mall.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.mall.common.BizException;
import com.example.mall.common.UserContext;
import com.example.mall.user.dto.LoginRequest;
import com.example.mall.user.dto.RegisterRequest;
import com.example.mall.user.dto.UserVO;
import com.example.mall.user.entity.User;
import com.example.mall.user.mapper.UserMapper;
import com.example.mall.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * 用户业务层 —— 注册 / 登录 / 验证码 / 当前用户 / 退出。
 * （@RequiredArgsConstructor = Lombok 帮忙生成"全字段构造方法"，配合 final 完成构造器注入）
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final StringRedisTemplate redis;
    private final JwtUtil jwtUtil;

    // BCrypt 每次加密结果都不一样（自带随机盐），所以声明成单例没问题
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private static final String CAPTCHA_KEY_PREFIX = "auth:captcha:";
    private static final String TOKEN_KEY_PREFIX = "auth:token:";

    // ==================== 图形验证码 ====================

    /**
     * 生成图形验证码：画图 → base64 给前端展示 → 答案存 Redis（TTL 5 分钟）。
     * 为什么答案放 Redis 不放 session/内存？——服务端可以多台部署，Redis 是共享的；
     * 而且 TTL 自动过期，"5 分钟内有效、过后作废"一行代码都不用写。
     */
    public Map<String, String> generateCaptcha() {
        // 字符集去掉易混淆的 0/O/1/I —— 验证码是给人看的，体验优先
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        Random random = new Random();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            code.append(chars.charAt(random.nextInt(chars.length())));
        }

        // 用 JDK 自带的 BufferedImage 画图（不引第三方库）
        BufferedImage image = new BufferedImage(120, 40, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 120, 40);

        // 5 条随机干扰线：让机器OCR识别费劲，人眼不受影响
        for (int i = 0; i < 5; i++) {
            g.setColor(new Color(random.nextInt(200), random.nextInt(200), random.nextInt(200)));
            g.drawLine(random.nextInt(120), random.nextInt(40), random.nextInt(120), random.nextInt(40));
        }

        // 4 个字符，每个随机旋转一点角度，更像"手写"
        for (int i = 0; i < 4; i++) {
            g.setColor(new Color(random.nextInt(120), random.nextInt(120), random.nextInt(120)));
            g.setFont(new Font("Arial", Font.BOLD, 28));
            AffineTransform old = g.getTransform();
            g.rotate(Math.toRadians(random.nextInt(40) - 20), 30L * i + 15, 20);
            g.drawString(String.valueOf(code.charAt(i)), 30 * i + 8, 30);
            g.setTransform(old);
        }
        g.dispose();

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            String captchaId = java.util.UUID.randomUUID().toString().replace("-", "");

            // ★ 今天学的 TTL 用在真实场景：验证码 5 分钟后自动失效
            redis.opsForValue().set(CAPTCHA_KEY_PREFIX + captchaId, code.toString(), 5, TimeUnit.MINUTES);

            Map<String, String> result = new HashMap<>();
            result.put("captchaId", captchaId);
            // data:image/png;base64 前缀让浏览器 <img src> 直接显示
            result.put("imageBase64", "data:image/png;base64,"
                    + Base64.getEncoder().encodeToString(out.toByteArray()));
            return result;
        } catch (IOException e) {
            throw new BizException("验证码生成失败");
        }
    }

    /** 校验验证码：对了放行（顺手删掉，一次性），错了/过期了抛业务异常 */
    private void checkCaptcha(String captchaId, String captchaCode) {
        String key = CAPTCHA_KEY_PREFIX + captchaId;
        String expected = redis.opsForValue().get(key);
        if (expected == null) {
            throw new BizException("验证码已过期，请刷新");
        }
        redis.delete(key);   // ★ 一次性使用：验证完立刻删，防止同一个码反复用
        if (!expected.equalsIgnoreCase(captchaCode)) {
            throw new BizException("验证码错误");
        }
    }

    // ==================== 注册 / 登录 ====================

    public void register(RegisterRequest req) {
        checkCaptcha(req.getCaptchaId(), req.getCaptchaCode());

        // ★ LambdaQueryWrapper：MyBatis-Plus 的"条件构造器"——
        //   等价 SQL：SELECT COUNT(*) FROM user WHERE username = ?
        //   User::getUsername 是方法引用（编译期能检查字段名写错，比字符串 "username" 安全）
        Long count = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));
        if (count > 0) {
            throw new BizException("用户名已存在");
        }

        User user = new User();
        user.setUsername(req.getUsername());
        // ★ BCrypt：单向哈希，"加密"了就再也解不回明文（登录时是把明文再算一遍来对比）
        //   同一个密码每次加密结果都不同（内含随机盐），所以彩虹表攻击无效
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setNickname(req.getNickname() == null || req.getNickname().isBlank()
                ? req.getUsername() : req.getNickname());
        user.setRole(0);
        user.setStatus(1);
        userMapper.insert(user);   // 新增成功后，自增主键自动回填到 user.getId()
    }

    public Map<String, Object> login(LoginRequest req) {
        checkCaptcha(req.getCaptchaId(), req.getCaptchaCode());

        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));

        // ★ 用户名不存在 / 密码错，报同一句话："用户名或密码错误"
        //   为什么？分开报会泄露"这个用户名存不存在"，给撞库者提供信息
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            throw new BizException("用户名或密码错误");
        }
        if (user.getStatus() == 0) {
            throw new BizException("账号已被禁用");
        }

        String token = jwtUtil.createToken(user.getId());

        // ★ token 存 Redis（TTL 与令牌有效期一致）：
        //   JWT 本身"签出去就收不回"（无状态的代价），存一份在 Redis 里，
        //   退出登录时删掉它 → 立刻失效；想"强制下线某用户"也只要删这一条。
        redis.opsForValue().set(TOKEN_KEY_PREFIX + token,
                String.valueOf(user.getId()), jwtUtil.getExpireSeconds(), TimeUnit.SECONDS);

        Map<String, Object> result = new HashMap<>();
        result.put("token", token);
        result.put("user", toVO(user));
        return result;
    }

    // ==================== 当前用户 / 退出 ====================

    public UserVO me() {
        // 拦截器已经把 userId 放进 UserContext，这里直接取，不用再解析 token
        User user = userMapper.selectById(UserContext.getUserId());
        if (user == null) {
            throw new BizException(40100, "用户不存在");
        }
        return toVO(user);
    }

    public void logout() {
        // 删掉 Redis 里的 token → 下次请求带着它来也过不了拦截器
        redis.delete(TOKEN_KEY_PREFIX + UserContext.getToken());
    }

    /** 实体 → VO：BeanUtils 按属性名拷贝同名字段（VO 少了 password，自然带不出去） */
    private UserVO toVO(User user) {
        UserVO vo = new UserVO();
        BeanUtils.copyProperties(user, vo);
        return vo;
    }
}
