package com.example.mall.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.mall.product.entity.Category;
import org.apache.ibatis.annotations.Mapper;

/**
 * 分类表 Mapper —— 单表 CRUD 白送（查全表拼树只需要 selectList，一个自定义 SQL 都不用写）。
 */
@Mapper
public interface CategoryMapper extends BaseMapper<Category> {
}
