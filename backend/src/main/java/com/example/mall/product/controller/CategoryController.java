package com.example.mall.product.controller;

import com.example.mall.common.Result;
import com.example.mall.product.dto.CategoryVO;
import com.example.mall.product.service.CategoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 分类接口 —— 和 UserController 一样：收参数、调 Service、包 Result。
 *
 * 接口清单：
 *   GET /api/category/tree   分类树（免登录：逛商品不需要登录）
 */
@RestController
@RequestMapping("/api/category")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @GetMapping("/tree")
    public Result<List<CategoryVO>> tree() {
        return Result.ok(categoryService.tree());
    }
}
