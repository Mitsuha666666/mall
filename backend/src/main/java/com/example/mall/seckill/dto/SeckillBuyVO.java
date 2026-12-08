package com.example.mall.seckill.dto;

import lombok.Data;

/**
 * 抢购结果。秒杀下单是【异步】的：这里返回的只是"抢购资格"，
 * 订单什么时候落库、订单号是多少，由查询接口另行告知（第 3 步）。
 * 【为什么不直接返回订单号？】—— 同步落库就等于让请求堵在 MySQL 门口，
 * 削峰的意义就没了。用户看到"抢到了，排队下单中"完全够用。
 */
@Data
public class SeckillBuyVO {

    /** SUCCESS=抢到资格 QUEUED=已进队列 / FAIL=没抢到 */
    private String result;

    /** 人话提示 */
    private String message;

    /** 抢到几件（本项目固定 1 件，简化模型） */
    private Integer count;
}
