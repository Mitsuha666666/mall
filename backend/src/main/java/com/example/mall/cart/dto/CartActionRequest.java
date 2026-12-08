package com.example.mall.cart.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 加购/改数量的请求体。
 */
@Data
public class CartActionRequest {

    @NotNull(message = "skuId 不能为空")
    private Long skuId;

    /** 加购时 = 买几件（累加）；改数量时 = 改成几件（0 表示删除） */
    @Min(value = 0, message = "数量不能为负")
    private Integer count;
}
