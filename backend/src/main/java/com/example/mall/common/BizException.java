package com.example.mall.common;

import lombok.Getter;

/**
 * 业务异常 —— "预期内的失败"，比如：用户名已存在、验证码错误、密码不对。
 *
 * 为什么不用 new RuntimeException("用户名已存在")？
 *   1. 带错误码：全局异常处理器能转成 Result.fail(code, message) 给前端
 *   2. 意图明确：看到 BizException 就知道这是业务规则拒绝，不是程序 bug
 *   3. 区别对待：系统异常要打堆栈报警，业务异常只记一行 warn（后面 GlobalExceptionHandler 里看）
 */
@Getter
public class BizException extends RuntimeException {

    /** 业务错误码，默认 1 = 通用业务失败 */
    private final int code;

    public BizException(String message) {
        this(1, message);
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }
}
