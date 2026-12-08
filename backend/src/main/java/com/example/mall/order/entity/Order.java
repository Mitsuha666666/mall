package com.example.mall.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单主表实体 —— "谁、什么时候、花多少钱、寄到哪"。
 * 具体买了什么商品在 order_item，一主多从。
 *
 * 【为什么收货信息存在订单上，而不是存个 address_id 关联地址簿？】
 *   和商品快照同一个道理：用户后来改了地址簿里的手机号，历史订单不能跟着变。
 *   发货要按"下单那一刻"的地址寄 —— 所以抄一份进订单，这就是地址快照。
 */
@Data
@TableName("orders")
public class Order {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号：对外的业务单号（用户看到/客服查询用它，不暴露自增 id） */
    private String orderNo;

    private Long userId;

    /** 状态：10待支付 20已支付 30已发货 40已完成 50已取消 —— 流转规则在 OrderStatus 枚举里 */
    private Integer status;

    /** 订单总金额：BigDecimal，钱全程不用 double */
    private BigDecimal totalAmount;

    // ---- 收货地址快照（下单那一刻抄下来的） ----
    private String receiverName;
    private String receiverPhone;
    private String receiverAddress;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
