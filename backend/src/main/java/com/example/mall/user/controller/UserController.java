package com.example.mall.user.controller;

import com.example.mall.common.Result;
import com.example.mall.common.UserContext;
import com.example.mall.user.dto.LoginRequest;
import com.example.mall.user.dto.RegisterRequest;
import com.example.mall.user.dto.UserVO;
import com.example.mall.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 用户接口层 —— 只做三件事：收参数、调 Service、包 Result。不写业务逻辑。
 *
 * 接口清单：
 *   GET  /api/user/captcha   取图形验证码（免登录）
 *   POST /api/user/register  注册（免登录）
 *   POST /api/user/login     登录（免登录）
 *   GET  /api/user/me        当前用户（需登录）
 *   POST /api/user/logout    退出登录（需登录）
 */
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping("/captcha")
    public Result<Map<String, String>> captcha() {
        return Result.ok(userService.generateCaptcha());
    }

    /** @Valid = 按 DTO 上的注解校验参数，不合格自动抛 MethodArgumentNotValidException（全局处理器接住） */
    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegisterRequest req) {
        userService.register(req);
        return Result.ok();
    }

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@Valid @RequestBody LoginRequest req) {
        return Result.ok(userService.login(req));
    }

    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(userService.me());
    }

    @PostMapping("/logout")
    public Result<Void> logout() {
        userService.logout();
        return Result.ok();
    }
}
