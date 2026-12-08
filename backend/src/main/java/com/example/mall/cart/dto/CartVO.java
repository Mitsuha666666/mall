package com.example.mall.cart.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 购物车整体视图 —— 一次请求把"车里有什么 + 合计多少"全给前端。
 */
@Data
public class CartVO {

    /** 车里的商品行（已关联商品名/图/单价） */
    private List<CartItemVO> items;

    /** 合计金额（只算勾选的 —— 和淘宝一致：勾掉的不算钱） */
    private BigDecimal totalAmount;

    /** 勾选商品的总件数 */
    private Integer totalCount;

    @Data
    public static class CartItemVO {
        private Long skuId;
        private Long spuId;

        /** 以下三项来自 sku/spu 表 —— 购物车里只存了 skuId+数量，展示信息是"关联"出来的 */
        private String name;
        private String mainImage;
        private String specs;
        private BigDecimal price;      // 单价：实时查库，不用缓存价（合计要算钱，见一致性课）

        private Integer count;         // 加购数量（来自 Hash）
        private Boolean selected;      // 是否勾选（来自 Set）
        private BigDecimal subtotal;   // 小计 = price × count
    }
}
