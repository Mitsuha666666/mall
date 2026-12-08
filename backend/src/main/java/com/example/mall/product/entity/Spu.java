package com.example.mall.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商品 SPU 实体 —— "一款商品"的公共信息。
 * 价格、库存不在这里（属于具体规格 SKU），这是上一课拆表的"为什么"。
 */
@Data
@TableName("spu")
public class Spu {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属分类（挂叶子分类，如"手机"而不是"手机数码"） */
    private Long categoryId;

    private String name;

    /** 副标题/卖点，列表页那行灰色小字 */
    private String subtitle;

    private String mainImage;

    /** 图文详情 HTML。TEXT 列可能很大 —— 列表页查询不要查它（后面分页会演示 select 指定列） */
    private String detail;

    /** 0=下架 1=上架 */
    private Integer status;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
