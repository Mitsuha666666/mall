package com.example.mall.common;

import lombok.Data;

/**
 * 统一返回格式 —— 所有接口都长这个样子：
 *   成功：{"code": 0, "message": "ok", "data": {...}}
 *   失败：{"code": 1, "message": "错误原因", "data": null}
 *
 * 为什么第一天就定这个？
 *   前端写一个拦截器就能统一处理所有接口的结果和错误，
 *   而不是每个接口返回的格式都不一样、前端每个都要单独判断。
 *   这是企业开发的事实标准，面试也常问"你们接口返回格式怎么定的"。
 *
 * 为什么 code=0 是成功？
 *   跟 HTTP 状态码（200 成功）保持同款直觉：0/200 = 一切正常。
 */
@Data
public class Result<T> {

    /** 0=成功；非 0=业务错误（如 1=通用失败，40100=未登录，后续按需扩充） */
    private int code;

    /** 提示信息，失败时前端直接弹给用户看 */
    private String message;

    /** 真正的业务数据 */
    private T data;

    public static <T> Result<T> ok(T data) {
        Result<T> r = new Result<>();
        r.code = 0;
        r.message = "ok";
        r.data = data;
        return r;
    }

    /** 不需要返回数据时用：Result.ok() */
    public static <T> Result<T> ok() {
        return ok(null);
    }

    public static <T> Result<T> fail(int code, String message) {
        Result<T> r = new Result<>();
        r.code = code;
        r.message = message;
        return r;
    }
}
