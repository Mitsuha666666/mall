package com.example.mall.order.dto;

import lombok.Data;

/**
 * 下单请求 —— 用户在结算页确认的信息。
 * 买什么不在这传：结算的就是购物车里【勾选】的商品（和淘宝一致），
 * 这样避免了"前端传价格"这种危险设计（价格必须以后端为准，前端传来的一律不信）。
 */
@Data
public class OrderCreateRequest {

    // ---- 收货信息（学习阶段手填，后续可接地址簿） ----
    private String receiverName;
    private String receiverPhone;
    private String receiverAddress;

    /**
     * 提交令牌 —— 接口幂等的钥匙。
     *
     * 【场景】用户点"提交订单"按钮，网络卡了没反应，狂点 3 下 → 前端发了 3 个一模一样的请求。
     * 没有幂等 = 生成 3 个订单、扣 3 次库存。
     *
     * 【做法】前端进入结算页时生成一个 uuid 带在请求里；同一个 uuid 只允许成功一次，
     * 后到的重复请求直接拒绝。服务端用 Redis SETNX 实现（见 OrderService）。
     */
    private String submitToken;
}
