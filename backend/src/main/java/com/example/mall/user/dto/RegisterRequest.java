package com.example.mall.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 注册请求参数（前端发来的 JSON 对应这个类）。
 *
 * 为什么单独建 DTO 而不是直接收 User 实体？
 *   1. 最小暴露：只拿前端该传的字段（id、role 这些绝不让前端指定，防止"自己给自己升管理员"）
 *   2. 校验集中：@NotBlank 等注解 + @Valid 自动校验，不合格直接 40001
 */
@Data
public class RegisterRequest {

    @NotBlank(message = "用户名不能为空")
    @Size(min = 4, max = 20, message = "用户名长度需为4-20位")
    private String username;

    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 32, message = "密码长度需为6-32位")
    private String password;

    private String nickname;   // 昵称选填，不填就用用户名

    @NotBlank(message = "验证码ID不能为空")
    private String captchaId;

    @NotBlank(message = "验证码不能为空")
    private String captchaCode;
}
