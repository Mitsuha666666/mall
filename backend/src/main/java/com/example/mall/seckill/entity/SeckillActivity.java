package com.example.mall.seckill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 秒杀活动实体 —— 一场秒杀 = 一行记录。
 * 注意：这里只存"登记信息"（活动价/活动库存/起止时间），
 * 秒杀进行中的库存扣减在 Redis 里发生，这张表几乎只读。
 */
@Data
@TableName("seckill_activity")
public class SeckillActivity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long spuId;
    private Long skuId;

    private String title;

    /** 秒杀价（活动结束自动失效，因为下单时校验"当前时间在活动内"才用这个价） */
    private BigDecimal seckillPrice;

    /** 活动库存：独立于 sku.stock 的一批货，启动时加载进 Redis */
    private Integer totalStock;

    private LocalDateTime startTime;
    private LocalDateTime endTime;

    /** 1=启用 0=停用 */
    private Integer status;

    private LocalDateTime createdAt;
}
