package com.example.mall.user.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录请求参数。
 * 为什么登录也要验证码？—— 防"撞库"：机器人拿几百万组用户名密码批量试登录，
 * 有了验证码（存在 Redis、5 分钟一次性），机器批量尝试的成本就上去了。
 */
@Data
public class LoginRequest {

    @NotBlank(message = "用户名不能为空")
    private String username;

    @NotBlank(message = "密码不能为空")
    private String password;

    @NotBlank(message = "验证码ID不能为空")
    private String captchaId;

    @NotBlank(message = "验证码不能为空")
    private String captchaCode;
}
