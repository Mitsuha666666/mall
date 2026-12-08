package com.example.mall.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品 SKU 实体 —— "一种规格"，下单时真正买的东西。
 * 库存扣的是 sku.stock，价格是 sku.price（DECIMAL，钱不能用浮点）。
 */
@Data
@TableName("sku")
public class Sku {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属 SPU */
    private Long spuId;

    /** 规格描述，如 "黑色/256G" */
    private String specs;

    /** 价格：BigDecimal 是"对象化的 DECIMAL"，精确到分，float/double 表示不了 0.1 */
    private BigDecimal price;

    private Integer stock;

    /** 0=停售 1=在售 */
    private Integer status;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
