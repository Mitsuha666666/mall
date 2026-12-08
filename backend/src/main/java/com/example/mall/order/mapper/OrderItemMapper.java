package com.example.mall.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.mall.order.entity.OrderItem;
import org.apache.ibatis.annotations.Mapper;

/** 订单明细 Mapper：插入快照、按 order_id 查明细，全是 BaseMapper 白送的方法。 */
@Mapper
public interface OrderItemMapper extends BaseMapper<OrderItem> {
}
