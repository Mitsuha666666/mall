package com.example.mall.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** 订单视图 —— 接口返回给前端的形状（含明细快照）。 */
@Data
public class OrderVO {

    private String orderNo;
    private Integer status;
    private String statusDesc;
    private BigDecimal totalAmount;

    private String receiverName;
    private String receiverPhone;
    private String receiverAddress;

    private LocalDateTime createdAt;

    private List<OrderItemVO> items;

    @Data
    public static class OrderItemVO {
        private Long skuId;
        private Long spuId;
        private String spuName;
        private String specs;
        private String mainImage;
        private BigDecimal price;
        private Integer count;
        private BigDecimal subtotal;
    }
}
