package com.example.mall.cart.controller;

import com.example.mall.cart.dto.CartActionRequest;
import com.example.mall.cart.dto.CartVO;
import com.example.mall.cart.service.CartService;
import com.example.mall.common.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 购物车接口 —— 全部需要登录（不在 WebConfig 白名单里，先过 AuthInterceptor）。
 * 为什么购物车必须登录？key 是 cart:u:{userId}，不知道"你是谁"就不知道"谁的车"。
 *
 * 接口清单：
 *   POST   /api/cart/items                 加购（同 sku 累加数量）
 *   PUT    /api/cart/items                 改数量（count=0 移出）
 *   DELETE /api/cart/items/{skuId}         删除商品
 *   PUT    /api/cart/select/{skuId}        勾选/取消（?selected=true/false）
 *   PUT    /api/cart/select-all            全选/全不选（?selected=true/false）
 *   GET    /api/cart                       购物车列表（含合计）
 */
@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @PostMapping("/items")
    public Result<Void> add(@Valid @RequestBody CartActionRequest req) {
        cartService.add(req);
        return Result.ok();
    }

    @PutMapping("/items")
    public Result<Void> updateCount(@Valid @RequestBody CartActionRequest req) {
        cartService.updateCount(req);
        return Result.ok();
    }

    @DeleteMapping("/items/{skuId}")
    public Result<Void> remove(@PathVariable Long skuId) {
        cartService.remove(skuId);
        return Result.ok();
    }

    @PutMapping("/select/{skuId}")
    public Result<Void> select(@PathVariable Long skuId, @RequestParam boolean selected) {
        cartService.select(skuId, selected);
        return Result.ok();
    }

    @PutMapping("/select-all")
    public Result<Void> selectAll(@RequestParam boolean selected) {
        cartService.selectAll(selected);
        return Result.ok();
    }

    @GetMapping
    public Result<CartVO> list() {
        return Result.ok(cartService.list());
    }
}
