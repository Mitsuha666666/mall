package com.example.mall.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.mall.order.entity.Order;
import org.apache.ibatis.annotations.Mapper;

/**
 * 订单主表 Mapper。
 * 插入后需要用生成的订单 id 去挂明细，所以要用 MyBatis-Plus 的 insert 后回填主键能力
 *（实体上 @TableId(type = IdType.AUTO) + insert() 后 entity.getId() 自动有值——MP 白送的）。
 */
@Mapper
public interface OrderMapper extends BaseMapper<Order> {
}
