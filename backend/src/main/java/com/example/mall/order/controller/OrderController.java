package com.example.mall.order.controller;

import com.example.mall.common.Result;
import com.example.mall.order.dto.OrderCreateRequest;
import com.example.mall.order.dto.OrderVO;
import com.example.mall.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 订单接口。全部需要登录（/api/order/** 不在 WebConfig 白名单里，拦截器自动把守）。
 */
@RestController
@RequestMapping("/api/order")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    /** 下单：结算购物车勾选商品 */
    @PostMapping
    public Result<OrderVO> create(@RequestBody OrderCreateRequest req) {
        return Result.ok(orderService.createOrder(req));
    }

    /** 模拟支付 */
    @PostMapping("/{orderNo}/pay")
    public Result<Void> pay(@PathVariable String orderNo) {
        orderService.pay(orderNo);
        return Result.ok();
    }

    /** 取消订单（回补库存） */
    @PostMapping("/{orderNo}/cancel")
    public Result<Void> cancel(@PathVariable String orderNo) {
        orderService.cancel(orderNo);
        return Result.ok();
    }

    /** 订单详情 */
    @GetMapping("/{orderNo}")
    public Result<OrderVO> detail(@PathVariable String orderNo) {
        return Result.ok(orderService.detail(orderNo));
    }

    /** 我的订单列表 */
    @GetMapping
    public Result<List<OrderVO>> list() {
        return Result.ok(orderService.listMyOrders());
    }
}
