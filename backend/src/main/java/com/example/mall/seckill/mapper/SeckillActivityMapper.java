package com.example.mall.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.mall.seckill.entity.SeckillActivity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 秒杀活动 Mapper。
 * 到了 Phase 5 我们 95% 的查询都靠 BaseMapper + Wrapper 白送的方法，
 * 自己写 SQL 只剩扣减/条件更新这种"必须原子"的场景 —— 这就是 MyBatis-Plus 的价值。
 */
@Mapper
public interface SeckillActivityMapper extends BaseMapper<SeckillActivity> {
}
