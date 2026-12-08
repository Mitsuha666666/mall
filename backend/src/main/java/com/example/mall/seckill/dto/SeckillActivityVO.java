package com.example.mall.seckill.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 秒杀活动详情（返回给前端）。
 * statusDesc 是后端算好的"人话状态"，前端不用自己拿时间做判断 —— 判断规则收在后端一处。
 */
@Data
public class SeckillActivityVO {

    private Long id;
    private Long spuId;
    private Long skuId;
    private String title;
    private BigDecimal seckillPrice;
    private Integer totalStock;

    /** 剩余活动库存（从 Redis 读，实时性最好；预扣全在 Redis 发生） */
    private Integer remainStock;

    private LocalDateTime startTime;
    private LocalDateTime endTime;

    /** 0=未开始 1=进行中 2=已结束 */
    private Integer status;
    private String statusDesc;
}
