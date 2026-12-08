package com.example.mall.cart.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.mall.cart.dto.CartActionRequest;
import com.example.mall.cart.dto.CartVO;
import com.example.mall.common.BizException;
import com.example.mall.common.UserContext;
import com.example.mall.product.entity.Sku;
import com.example.mall.product.entity.Spu;
import com.example.mall.product.mapper.SkuMapper;
import com.example.mall.product.mapper.SpuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 购物车业务层 —— 数据整个存在 Redis 里，MySQL 只在"展示时关联商品信息"出场。
 *
 * 【为什么购物车不落库？】（面试常问的设计取舍）
 *   对照 DESIGN.md 的分工："MySQL 存不能丢的数据，Redis 存丢了也没关系但要求快的数据"。
 *   购物车丢了会怎样？用户重新加购即可 —— 损失极小；但它的读写频率极高（每次加购/改量都是一次写），
 *   而且要求秒回。放 Redis Hash 换 O(1) 读写，是行业普遍做法（下单时才把数据持久化进订单表，Phase 4）。
 */
@Service
@RequiredArgsConstructor
public class CartService {

    private final SkuMapper skuMapper;
    private final SpuMapper spuMapper;
    private final StringRedisTemplate redis;

    // ==================== key 设计（多用户靠 userId 隔离） ====================
    // cart:u:1  → Hash: skuId -> 数量
    // cart:sel:u:1 → Set: 已勾选的 skuId
    private String cartKey() {
        return "cart:u:" + UserContext.getUserId();
    }

    private String selKey() {
        return "cart:sel:u:" + UserContext.getUserId();
    }

    // ==================== 加购 ====================

    /**
     * 加购：同一件商品重复加购 = 数量累加（和淘宝一致，不是覆盖）。
     * 新加的商品默认勾选（SADD）—— 直接就能去结算，体验顺手。
     */
    public void add(CartActionRequest req) {
        checkSkuOnSale(req.getSkuId());

        // HINCRBY：原子的"取出-加N-放回"一步完成 —— 两个请求同时 +1 不会丢件（这就是原子命令的价值）
        redis.opsForHash().increment(cartKey(), String.valueOf(req.getSkuId()), req.getCount());
        // 默认勾选（已勾选的再 SADD 也是幂等的，返回 0，无副作用）
        redis.opsForSet().add(selKey(), String.valueOf(req.getSkuId()));
    }

    /** 改数量：count = 改成几件；0 = 移出购物车 */
    public void updateCount(CartActionRequest req) {
        String skuId = String.valueOf(req.getSkuId());
        if (req.getCount() == 0) {
            remove(req.getSkuId());
            return;
        }
        // HSET 覆盖写（改数量是"设为 N"，不是"加 N"，所以不用 HINCRBY）
        redis.opsForHash().put(cartKey(), skuId, String.valueOf(req.getCount()));
    }

    /** 删除商品：Hash 删数量 + Set 删勾选状态，两处一起清 */
    public void remove(Long skuId) {
        redis.opsForHash().delete(cartKey(), String.valueOf(skuId));
        redis.opsForSet().remove(selKey(), String.valueOf(skuId));
    }

    // ==================== 勾选 ====================

    /** 单个勾选/取消 */
    public void select(Long skuId, boolean selected) {
        String skuIdStr = String.valueOf(skuId);
        if (selected) {
            redis.opsForSet().add(selKey(), skuIdStr);
        } else {
            redis.opsForSet().remove(selKey(), skuIdStr);
        }
    }

    /** 全选/全不选 */
    public void selectAll(boolean selected) {
        if (selected) {
            // 全选 = 把车里所有 skuId 塞进 Set（一次 SADD 多个成员）
            // 注意 keys() 返回 Set<Object>（字段集合，本来就不该有重复）
            Set<Object> allSkuIds = redis.opsForHash().keys(cartKey());
            if (!allSkuIds.isEmpty()) {
                redis.opsForSet().add(selKey(), allSkuIds.stream().map(String::valueOf).toArray(String[]::new));
            }
        } else {
            // 全不选 = 整个勾选集合删掉，最干净
            redis.delete(selKey());
        }
    }

    // ==================== 下单对接（Phase 4） ====================

    /**
     * 取出【勾选】的商品和数量 —— 下单结算的就是这份数据。
     * 返回 Map<skuId, 数量>，和 list() 一样先做"字符串→Long"规范化（老坑，见 list 注释）。
     */
    public Map<Long, Integer> getSelectedItems() {
        Map<Object, Object> cartMap = redis.opsForHash().entries(cartKey());
        Set<String> selectedSet = redis.opsForSet().members(selKey());
        if (cartMap.isEmpty() || selectedSet == null || selectedSet.isEmpty()) {
            return Map.of();
        }
        Set<Long> selectedIds = selectedSet.stream().map(Long::valueOf).collect(Collectors.toSet());
        Map<Long, Integer> result = new LinkedHashMap<>();
        for (Map.Entry<Object, Object> e : cartMap.entrySet()) {
            Long skuId = Long.valueOf(e.getKey().toString());
            if (selectedIds.contains(skuId)) {
                result.put(skuId, Integer.parseInt(e.getValue().toString()));
            }
        }
        return result;
    }

    /** 下单成功后把买走的商品移出购物车（勾选集合一起清） */
    public void removeItems(Collection<Long> skuIds) {
        if (skuIds.isEmpty()) {
            return;
        }
        String[] ids = skuIds.stream().map(String::valueOf).toArray(String[]::new);
        redis.opsForHash().delete(cartKey(), (Object[]) ids);
        redis.opsForSet().remove(selKey(), (Object[]) ids);
    }

    // ==================== 列表（含合计） ====================

    /**
     * 购物车列表：Redis 拿"买了什么、几件、勾没勾"，MySQL 关联"叫什么、多少钱"。
     *
     * 又见防 N+1：车里 10 件商品，只发 2 条 SQL（sku 批量 + spu 批量），
     * 绝不 for 循环查 10 次 —— 和商品列表是同一个套路，第二次见就该眼熟了。
     */
    public CartVO list() {
        // ---- 1. 从 Redis 取原始购物车 ----
        Map<Object, Object> cartMap = redis.opsForHash().entries(cartKey());   // HGETALL
        Set<String> selectedSet = redis.opsForSet().members(selKey());          // SMEMBERS（String 模板下是 Set<String>）
        if (cartMap.isEmpty()) {
            CartVO empty = new CartVO();
            empty.setItems(List.of());
            empty.setTotalAmount(BigDecimal.ZERO);
            empty.setTotalCount(0);
            return empty;
        }

        // 【踩坑记录】Redis Hash 的 field 取回来一律是字符串（"4"），不是 Long（4）！
        // 直接拿 Long 去 cartMap.get() 会查不到（Long(4) != "4"）返回 null。
        // 所以第一步先把原始 Map 规范化成 Map<Long, Integer>，后面的代码只认 Long。
        Map<Long, Integer> countMap = new LinkedHashMap<>();
        for (Map.Entry<Object, Object> e : cartMap.entrySet()) {
            countMap.put(Long.valueOf(e.getKey().toString()), Integer.parseInt(e.getValue().toString()));
        }
        List<Long> skuIds = List.copyOf(countMap.keySet());
        Set<Long> selectedIds = selectedSet == null ? Set.of()
                : selectedSet.stream().map(Long::valueOf).collect(Collectors.toSet());

        // ---- 2. 批量关联商品信息（2 条 SQL） ----
        List<Sku> skus = skuMapper.selectList(new LambdaQueryWrapper<Sku>().in(Sku::getId, skuIds));
        Map<Long, Sku> skuMap = skus.stream().collect(Collectors.toMap(Sku::getId, s -> s));

        List<Long> spuIds = skus.stream().map(Sku::getSpuId).distinct().toList();
        Map<Long, Spu> spuMap = spuMapper.selectList(new LambdaQueryWrapper<Spu>().in(Spu::getId, spuIds))
                .stream().collect(Collectors.toMap(Spu::getId, s -> s));

        // ---- 3. 内存拼装 + 算钱 ----
        List<CartVO.CartItemVO> items = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;
        int totalCount = 0;

        for (Long skuId : skuIds) {
            Sku sku = skuMap.get(skuId);
            if (sku == null) {
                // 商品可能已被删除 —— 顺手清理"幽灵条目"，别让用户对着不存在的商品发呆
                redis.opsForHash().delete(cartKey(), String.valueOf(skuId));
                redis.opsForSet().remove(selKey(), String.valueOf(skuId));
                continue;
            }
            Spu spu = spuMap.get(sku.getSpuId());
            int count = countMap.get(skuId);
            boolean selected = selectedIds.contains(skuId);

            CartVO.CartItemVO item = new CartVO.CartItemVO();
            item.setSkuId(skuId);
            item.setSpuId(sku.getSpuId());
            item.setSpecs(sku.getSpecs());
            item.setPrice(sku.getPrice());
            item.setCount(count);
            item.setSelected(selected);
            // 小计：BigDecimal 相乘，钱的计算全程不用 double
            item.setSubtotal(sku.getPrice().multiply(BigDecimal.valueOf(count)));
            if (spu != null) {
                item.setName(spu.getName());
                item.setMainImage(spu.getMainImage());
            }
            items.add(item);

            // 合计只算勾选的（未勾选 = 用户暂时不想买）
            if (selected) {
                totalAmount = totalAmount.add(item.getSubtotal());
                totalCount += count;
            }
        }

        CartVO vo = new CartVO();
        vo.setItems(items);
        vo.setTotalAmount(totalAmount);
        vo.setTotalCount(totalCount);
        return vo;
    }

    /** 下单前的校验：商品必须存在且在售（价格/库存的进一步校验在 Phase 4 下单时做） */
    private void checkSkuOnSale(Long skuId) {
        Sku sku = skuMapper.selectById(skuId);
        if (sku == null || sku.getStatus() != 1) {
            throw new BizException("商品规格不存在或已停售");
        }
    }
}
