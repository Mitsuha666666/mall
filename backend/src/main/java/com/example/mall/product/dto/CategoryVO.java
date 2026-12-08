package com.example.mall.product.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 分类树节点 VO —— 返回给前端的形状。
 *
 * 为什么需要 VO，不直接把实体 Category 丢给前端？
 *   1. 形状不同：树需要 children 字段，实体没有（也不该有，见 Category 注释）
 *   2. 隔离：哪天表加了内部字段（比如删除标记），不会一不小心泄漏给前端
 *   VO = View Object，"只服务于展示层的数据形状"，这是分层的规矩。
 */
@Data
public class CategoryVO {

    private Long id;

    private String name;

    private Integer level;

    private Integer sort;

    /** 子分类列表 —— JSON 序列化后就是嵌套的树 */
    private List<CategoryVO> children = new ArrayList<>();
}
