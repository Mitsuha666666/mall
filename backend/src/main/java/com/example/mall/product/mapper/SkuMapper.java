package com.example.mall.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.mall.product.entity.Sku;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * SKU 表 Mapper。
 * 后面会用 LambdaQueryWrapper 批量查"多个 SPU 的 SKU"来算列表页起价 —— 也全是白送的方法。
 */
@Mapper
public interface SkuMapper extends BaseMapper<Sku> {

    /**
     * 扣库存 —— 防超卖的核心 SQL（面试直接背这条）：
     *
     *   UPDATE sku SET stock = stock - #{count}
     *   WHERE id = #{skuId} AND stock >= #{count}
     *
     * 【为什么不在 Java 里先查再扣？（先查 stock=1，判断够，再 UPDATE stock=stock-1）】
     *   查和扣是两条 SQL，中间有时间窗：
     *     线程A查到 stock=1 → 线程B查到 stock=1 → 两人都判断"够" → 两人都扣 → stock=-1 超卖！
     *   把"判断"塞进 UPDATE 的 WHERE 里，让 MySQL 一条语句原子完成：
     *   够扣才扣，不够扣影响行数=0，什么都没发生。
     *
     * 【为什么这叫"乐观锁"？】
     *   悲观锁：先 SELECT ... FOR UPDATE 把行锁住，别人排队等（性能差）。
     *   乐观锁：不加锁，乐观地假设没人抢，扣完看影响行数验货——
     *   返回 0 = 有人抢先一步/库存不足 = 本次失败回滚。
     *   （另一种乐观锁写法是加 version 字段做 CAS：UPDATE ... SET stock=stock-1, version=version+1
     *    WHERE id=? AND version=?。库存场景用 stock>=? 条件更新更直接，少一个字段。）
     *
     * @return 影响行数：1=扣成功，0=库存不足（调用方必须检查！）
     */
    @Update("UPDATE sku SET stock = stock - #{count} WHERE id = #{skuId} AND stock >= #{count}")
    int deductStock(@Param("skuId") Long skuId, @Param("count") int count);

    /**
     * 回补库存 —— 取消订单/超时关单时还回去。
     * 为什么不用加 stock >= 0 条件？—— 回补只会加不会减，不存在超卖问题，直接加即可。
     */
    @Update("UPDATE sku SET stock = stock + #{count} WHERE id = #{skuId}")
    int restoreStock(@Param("skuId") Long skuId, @Param("count") int count);
}
