package com.example.mall.order;

import lombok.Getter;

/**
 * 订单状态机 —— 状态不是随便改的数字，只能按"合法路径"流转。
 *
 * 【为什么需要状态机？】
 *   status 是个 TINYINT，如果代码里随便 set，迟早出现灵异事件：
 *   已取消的订单被支付、没支付的订单被发货……
 *   状态机 = 把"谁能变成谁"写成一张明确的表，流转前先问它一句 canTransitionTo。
 *
 * 合法流转图：
 *
 *   待支付(10) ──支付──→ 已支付(20) ──发货──→ 已发货(30) ──确认──→ 已完成(40)
 *       │
 *       └──取消──→ 已取消(50)     （终态：不能再变）
 *
 *   终态 = 已完成 / 已取消：到了就到头了。
 */
@Getter
public enum OrderStatus {

    WAIT_PAY(10, "待支付"),
    PAID(20, "已支付"),
    SHIPPED(30, "已发货"),
    DONE(40, "已完成"),
    CANCELLED(50, "已取消");

    private final int code;
    private final String desc;

    OrderStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /** 数字 → 枚举（从数据库读出来时用） */
    public static OrderStatus of(int code) {
        for (OrderStatus s : values()) {
            if (s.code == code) {
                return s;
            }
        }
        throw new IllegalArgumentException("未知订单状态: " + code);
    }

    /**
     * 状态流转守卫：this 状态能不能变成 target？
     * 用 Map/switch 把合法路径写死，其余一律拒绝 —— 这就是"状态机"的机。
     */
    public boolean canTransitionTo(OrderStatus target) {
        return switch (this) {
            case WAIT_PAY -> target == PAID || target == CANCELLED;  // 待支付：只能去支付或取消
            case PAID -> target == SHIPPED;                          // 已支付：只能等发货
            case SHIPPED -> target == DONE;                          // 已发货：只能确认收货
            case DONE, CANCELLED -> false;                           // 终态：哪也去不了
        };
    }
}
