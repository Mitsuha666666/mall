package com.example.mall.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.mall.product.entity.Spu;
import org.apache.ibatis.annotations.Mapper;

/**
 * SPU 表 Mapper。分页用 BaseMapper.selectPage（分页插件见 WebConfig，下一步配）。
 */
@Mapper
public interface SpuMapper extends BaseMapper<Spu> {
}
