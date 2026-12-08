package com.example.mall.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 订单明细 —— 一个订单里的一件商品，带【商品快照】。
 *
 * 【快照 = 下单那一刻给商品拍了张"照片"】
 *   spuName/specs/mainImage/price 都是抄下来的历史数据，不是外键关联查出来的。
 *   为什么？—— 成交合同不能变：今天 7999 成交，明天商家改价 8499，
 *   这个订单详情必须还显示 7999。如果只存 sku_id 实时去查商品表，价格就"漂"了。
 *   sku_id/spu_id 仍然保留：用于回溯（点商品跳详情页）和售后。
 */
@Data
@TableName("order_item")
public class OrderItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long orderId;

    private Long skuId;
    private Long spuId;

    // ---- 以下全是快照字段 ----
    private String spuName;
    private String specs;
    private String mainImage;

    /** 成交单价快照 */
    private BigDecimal price;
    private Integer count;
    /** 小计 = price × count（也是快照，方便查账） */
    private BigDecimal subtotal;
}
