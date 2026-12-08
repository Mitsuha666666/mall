package com.example.mall.product.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 商品列表页的"卡片" VO —— 一行 = 一张商品卡片。
 *
 * 为什么列表页和详情页要分两个 VO？
 *   列表页只需要：图、名、卖点、起价。图文详情 detail 是个大 TEXT，
 *   一页 10 条全查出来就是拖 10 篇 HTML 过网络——纯浪费。
 *   所以列表 VO 刻意"瘦身"（SQL 里也会演示只 select 需要的列）。
 */
@Data
public class SpuPageVO {

    private Long id;
    private String name;
    private String subtitle;
    private String mainImage;

    /** 起价 = 该 SPU 下所有 SKU 的最低价（列表页显示"¥3999 起"那个数） */
    private BigDecimal minPrice;
}
