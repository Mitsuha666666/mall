package com.example.mall.product.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.example.mall.common.Result;
import com.example.mall.product.dto.SpuDetailVO;
import com.example.mall.product.dto.SpuPageVO;
import com.example.mall.product.service.SpuService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

/**
 * 商品接口 —— 逛商品免登录（白名单见 WebConfig）。
 *
 * 接口清单：
 *   GET /api/spu/page   商品分页列表（?pageNum=1&pageSize=10&categoryId=4&keyword=iPhone）
 *   GET /api/spu/{id}   商品详情（含 SKU 列表）
 */
@RestController
@RequestMapping("/api/spu")
@RequiredArgsConstructor
public class SpuController {

    private final SpuService spuService;

    /**
     * pageNum/pageSize 用 @RequestParam(defaultValue) 兜底 —— 前端不传也不能报 400。
     * categoryId/keyword 是可选筛选条件，不传 = 查全部。
     */
    @GetMapping("/page")
    public Result<IPage<SpuPageVO>> page(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String keyword) {
        return Result.ok(spuService.page(categoryId, keyword, pageNum, pageSize));
    }

    @GetMapping("/{id}")
    public Result<SpuDetailVO> detail(@PathVariable Long id) {
        return Result.ok(spuService.detail(id));
    }

    /**
     * 改 SKU 价格（管理动作，需登录；正式项目会加管理员权限校验）。
     * 接口的存在意义不只是"能改价"，更是演示【先写库、后删缓存】的一致性写法。
     */
    @PutMapping("/sku/{skuId}/price")
    public Result<Void> updateSkuPrice(@PathVariable Long skuId, @RequestParam BigDecimal price) {
        spuService.updateSkuPrice(skuId, price);
        return Result.ok();
    }
}
