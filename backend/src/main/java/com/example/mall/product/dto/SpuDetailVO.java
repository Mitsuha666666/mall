package com.example.mall.product.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 商品详情 VO —— SPU 公共信息 + 可选规格（SKU）列表。
 * 这个对象就是下节课"缓存整块 JSON"的主角：product:spu:{id} 存的就是它序列化后的样子。
 */
@Data
public class SpuDetailVO {

    private Long id;
    private Long categoryId;
    private String name;
    private String subtitle;
    private String mainImage;
    private String detail;     // 图文详情 HTML（详情页才用，列表页不查它）

    /** 规格列表：下单时选一个 */
    private List<SkuVO> skus;

    @Data
    public static class SkuVO {
        private Long id;
        private String specs;
        private BigDecimal price;
        private Integer stock;
    }
}
