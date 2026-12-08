package com.example.mall.seckill.controller;

import com.example.mall.common.Result;
import com.example.mall.seckill.dto.SeckillActivityVO;
import com.example.mall.seckill.dto.SeckillBuyVO;
import com.example.mall.seckill.service.SeckillService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 秒杀接口。
 * 活动详情是公开的（想看活动不需要登录），先放进 WebConfig 白名单；
 * 抢购接口 /api/seckill/{id}/buy 必须登录，不进白名单，拦截器自动把守。
 */
@RestController
@RequestMapping("/api/seckill")
@RequiredArgsConstructor
public class SeckillController {

    private final SeckillService seckillService;

    /** 活动详情：标题/秒杀价/起止时间/剩余库存/状态 */
    @GetMapping("/{activityId}")
    public Result<SeckillActivityVO> detail(@PathVariable Long activityId) {
        return Result.ok(seckillService.detail(activityId));
    }

    /**
     * 抢购。必须登录（不在白名单）—— 要知道"你是谁"才能限流、判一人一单。
     * 注意路径：/api/seckill/1/buy 是两段，白名单的 /api/seckill/*（一段）匹配不到它。
     */
    @PostMapping("/{activityId}/buy")
    public Result<SeckillBuyVO> buy(@PathVariable Long activityId) {
        return Result.ok(seckillService.doSeckill(activityId));
    }
}
