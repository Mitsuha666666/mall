package com.example.mall.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商品分类实体 —— 树形结构靠 parentId 自指，不是每层一个类。
 *
 * 为什么树形数据不用递归类（Category 里放 List<Category> children）当实体？
 *   实体只映射"表里的一行"，children 不是表里的列。
 *   "组装成树"是业务逻辑，放在 VO + Service 里做（见 CategoryVO / CategoryService）。
 */
@Data
@TableName("category")
public class Category {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 父分类ID，0=顶级（不用 NULL 的原因见 product.sql 注释） */
    private Long parentId;

    private String name;

    /** 1=一级 2=二级 3=三级 */
    private Integer level;

    /** 同级内排序（升序展示） */
    private Integer sort;

    /** 0=隐藏 1=显示 */
    private Integer status;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
