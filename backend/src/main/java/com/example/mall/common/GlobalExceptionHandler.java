package com.example.mall.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器 —— Controller 里不用写 try-catch，任何异常到这里统一转成 Result。
 *
 * @RestControllerAdvice = 所有 @RestController 的"切面"：
 *   只要控制器抛出的异常命中下面某个 @ExceptionHandler，就走这里返回。
 *
 * 这就是前端永远拿到 {"code":..., "message":...} 格式的原因 —— 连报错都统一。
 */
@Slf4j   // Lombok：自动生成 log 对象（底层是 slf4j），不用手写 LoggerFactory.getLogger
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 业务异常：预期内的失败，warn 级别记一行就行，不用打堆栈吓人 */
    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException e) {
        log.warn("业务异常: {}", e.getMessage());
        return Result.fail(e.getCode(), e.getMessage());
    }

    /** 参数校验失败（@Valid 没过）：把字段错误拼成一句话给前端 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleValid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .findFirst()
                .orElse("参数不合法");
        return Result.fail(40001, msg);
    }

    /** 兜底：未知异常 = 真 bug，error 级别打完整堆栈（方便排查），给用户的话要"脱敏" */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleOther(Exception e) {
        log.error("系统异常", e);
        return Result.fail(50000, "系统繁忙，请稍后重试");
    }
}
