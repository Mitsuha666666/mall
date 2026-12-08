package com.example.mall.product.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.mall.common.BizException;
import com.example.mall.product.dto.SpuDetailVO;
import com.example.mall.product.dto.SpuPageVO;
import com.example.mall.product.entity.Category;
import com.example.mall.product.entity.Sku;
import com.example.mall.product.entity.Spu;
import com.example.mall.product.mapper.CategoryMapper;
import com.example.mall.product.mapper.SkuMapper;
import com.example.mall.product.mapper.SpuMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 商品业务层 —— 分页列表 + 详情（详情带 Redis 缓存）。
 */
@Service
@RequiredArgsConstructor
public class SpuService {

    private final SpuMapper spuMapper;
    private final SkuMapper skuMapper;
    private final CategoryMapper categoryMapper;
    private final StringRedisTemplate redis;

    /** JSON 序列化工具（Spring Boot 自带 Jackson，容器里拿一个单例） */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 商品详情缓存 key：product:spu:{id} —— 和 DESIGN.md 的 Redis 用法地图对齐 */
    private static final String SPU_CACHE_KEY = "product:spu:";

    /** 击穿防护用的互斥锁 key 前缀 */
    private static final String SPU_LOCK_KEY = "lock:product:spu:";

    /** 穿透防护：查不到的商品，在缓存里存这个"空标记"（合法 JSON，反序列化不成对象也能识别） */
    private static final String EMPTY_MARKER = "{}";

    private static final long CACHE_TTL_MINUTES = 30;

    /**
     * 商品分页列表（可按分类筛选、按名称搜索）。
     *
     * 两个"为什么"藏在这段代码里：
     *   1) select(...) 指定列 —— 不查 detail 大字段（理由见 SpuPageVO）
     *   2) 起价批量查，不循环单查 —— 防 N+1（下面有详细讲解）
     */
    public IPage<SpuPageVO> page(Long categoryId, String keyword, Integer pageNum, Integer pageSize) {
        // ---- 第 1 步：分页查 SPU ----
        // Page 对象 = "第几页 + 每页几条"这两个入参的封装；插件会把它改写成 LIMIT 语句
        Page<Spu> page = new Page<>(pageNum, pageSize);

        // 【分类筛选：点父分类也要能查到商品】
        // SPU 挂在叶子分类上（手机/连衣裙），但用户会点"手机数码"这种父分类。
        // 所以把 categoryId 展开成"自己 + 所有子孙分类"的 id 集合，用 IN 查。
        // （只有两级分类，找一层 children 就够；更深的树改成递归收集即可。）
        List<Long> categoryIds = null;
        if (categoryId != null) {
            categoryIds = new java.util.ArrayList<>();
            categoryIds.add(categoryId);
            List<Category> children = categoryMapper.selectList(
                    new LambdaQueryWrapper<Category>().eq(Category::getParentId, categoryId));
            for (Category child : children) {
                categoryIds.add(child.getId());
            }
        }

        LambdaQueryWrapper<Spu> wrapper = new LambdaQueryWrapper<Spu>()
                // 只查上架商品：下架的用户不该看到（数据库里还在，管理后台还能查）
                .eq(Spu::getStatus, 1)
                // 条件为 null 就不拼进 SQL —— MyBatis-Plus 的 wrapper 天生支持"可选条件"
                .in(categoryIds != null, Spu::getCategoryId, categoryIds)
                .like(keyword != null && !keyword.isBlank(), Spu::getName, keyword)
                // 只取列表页需要的列，把 detail（TEXT 大字段）排除在外
                .select(Spu::getId, Spu::getName, Spu::getSubtitle, Spu::getMainImage)
                .orderByDesc(Spu::getId);

        IPage<Spu> spuPage = spuMapper.selectPage(page, wrapper);

        // ---- 第 2 步：批量查起价 ----
        List<Spu> records = spuPage.getRecords();
        if (records.isEmpty()) {
            return spuPage.convert(s -> new SpuPageVO());   // 空页直接转换返回
        }

        List<Long> spuIds = records.stream().map(Spu::getId).toList();

        // 【防 N+1 重点】
        //   错误写法：for (Spu s : records) { 查一次 sku 算最低价 }  → 10 条商品发 11 条 SQL
        //   正确写法：一条 SQL 把 10 个 SPU 的 SKU 全查回来，内存里分组求最低价 → 2 条 SQL
        //   N+1 是列表类接口最常见的性能杀手，面试也常问"你的接口有没有 N+1"
        List<Sku> skus = skuMapper.selectList(
                new LambdaQueryWrapper<Sku>()
                        .in(Sku::getSpuId, spuIds)
                        .select(Sku::getSpuId, Sku::getPrice));

        // spuId -> 该 SPU 的最低价
        Map<Long, BigDecimal> minPriceMap = skus.stream()
                .collect(Collectors.groupingBy(
                        Sku::getSpuId,
                        Collectors.mapping(Sku::getPrice, Collectors.minBy(BigDecimal::compareTo))
                ))
                .entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().orElse(BigDecimal.ZERO)));

        // ---- 第 3 步：实体转 VO ----
        return spuPage.convert(spu -> {
            SpuPageVO vo = new SpuPageVO();
            vo.setId(spu.getId());
            vo.setName(spu.getName());
            vo.setSubtitle(spu.getSubtitle());
            vo.setMainImage(spu.getMainImage());
            vo.setMinPrice(minPriceMap.getOrDefault(spu.getId(), BigDecimal.ZERO));
            return vo;
        });
    }

    /**
     * 商品详情：SPU + 它的所有 SKU —— Cache-Aside + 缓存三兄弟防护。
     *
     * 流程全景（对照三兄弟药方看）：
     *   ① 查缓存 ── 命中正常值 → 直接返回
     *            └ 命中空标记 → 【穿透药方】直接报"不存在"，不碰数据库
     *   ② 未命中 → 【击穿药方】抢互斥锁：抢到的那个人回源重建，没抢到的等一下再查缓存
     *   ③ 回源查库 → 查不到 → 写空标记（短TTL）；查到了 → 写缓存
     *              → 【雪崩药方】TTL 加随机抖动，让过期时刻散开
     */
    public SpuDetailVO detail(Long id) {
        String key = SPU_CACHE_KEY + id;

        // ================= ① 查缓存 =================
        String json = redis.opsForValue().get(key);
        if (json != null) {
            // 【穿透药方】空标记也是缓存命中 —— "这个 id 不存在"本身就是值得缓存的信息
            if (EMPTY_MARKER.equals(json)) {
                throw new BizException("商品不存在或已下架");
            }
            return parseCache(key, json);
        }

        // ================= ② 击穿药方：互斥锁 =================
        // setIfAbsent = SET key value NX EX 10：key 不存在才设置成功 —— 抢锁就是这么朴素
        // 为什么锁要带 TTL（10 秒）？—— 持锁的进程万一崩溃没解锁，锁 10 秒后自动消失，别人不至于死等
        String lockKey = SPU_LOCK_KEY + id;
        boolean locked = Boolean.TRUE.equals(
                redis.opsForValue().setIfAbsent(lockKey, "1", 10, TimeUnit.SECONDS));

        if (!locked) {
            // 没抢到锁：说明有人正在回源重建，睡 50ms 让他把缓存写好，再查一次
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            json = redis.opsForValue().get(key);
            if (json != null) {
                if (EMPTY_MARKER.equals(json)) {
                    throw new BizException("商品不存在或已下架");
                }
                return parseCache(key, json);
            }
            // 极端兜底：等完还是没有（锁持有者太慢/挂了），不能把用户饿死 —— 直接查库
        }

        // ================= ③ 回源查库（只有抢到锁或兜底的线程走到这） =================
        try {
            Spu spu = spuMapper.selectById(id);
            if (spu == null || spu.getStatus() != 1) {
                // 【穿透药方】查不到：写空标记，TTL 只给 2 分钟 ——
                // 短是因为"商品可能马上上架"，空标记缓太久会让新上架商品"隐身"
                redis.opsForValue().set(key, EMPTY_MARKER, 2, TimeUnit.MINUTES);
                throw new BizException("商品不存在或已下架");
            }

            List<Sku> skus = skuMapper.selectList(
                    new LambdaQueryWrapper<Sku>()
                            .eq(Sku::getSpuId, id)
                            .orderByAsc(Sku::getPrice));

            SpuDetailVO vo = new SpuDetailVO();
            vo.setId(spu.getId());
            vo.setCategoryId(spu.getCategoryId());
            vo.setName(spu.getName());
            vo.setSubtitle(spu.getSubtitle());
            vo.setMainImage(spu.getMainImage());
            vo.setDetail(spu.getDetail());
            vo.setSkus(skus.stream().map(sku -> {
                SpuDetailVO.SkuVO skuVO = new SpuDetailVO.SkuVO();
                skuVO.setId(sku.getId());
                skuVO.setSpecs(sku.getSpecs());
                skuVO.setPrice(sku.getPrice());
                skuVO.setStock(sku.getStock());
                return skuVO;
            }).toList());

            // 【雪崩药方】TTL = 30 分钟 + 随机 0~10 分钟。
            // 如果所有缓存都是整齐的 30 分钟 TTL，批量初始化后会在同一秒集体过期 →
            // 那一秒全部回源 = "人为雪崩"。随机抖动把过期时刻摊开到 10 分钟窗口里。
            long ttlMinutes = CACHE_TTL_MINUTES + ThreadLocalRandom.current().nextLong(0, 11);
            try {
                redis.opsForValue().set(key, objectMapper.writeValueAsString(vo), ttlMinutes, TimeUnit.MINUTES);
            } catch (JsonProcessingException e) {
                // 序列化失败不影响本次返回（缓存只是加速器，不是必经之路）
            }
            return vo;
        } finally {
            // 只有真正拿到锁的人才解锁 —— 否则会把别人的锁删掉
            if (locked) {
                redis.delete(lockKey);
            }
        }
    }

    /** 缓存 JSON → 对象；反序列化失败视为缓存损坏，删掉后抛错（下次请求会回源自愈） */
    private SpuDetailVO parseCache(String key, String json) {
        try {
            return objectMapper.readValue(json, SpuDetailVO.class);
        } catch (JsonProcessingException e) {
            redis.delete(key);
            throw new BizException("缓存数据损坏，请重试");
        }
    }

    /**
     * 改 SKU 价格 —— 缓存一致性的标准姿势："先写库，后删缓存"。
     *
     * 为什么是【删缓存】而不是【更新缓存】？
     *   1) 删了之后，下次读会用最新数据重建 —— "懒加载"，简单可靠；
     *   2) 如果"更新缓存"：缓存的值要和库完全一致，中间任何一步失败都会留下脏数据；
     *      而且两个并发写（A改50 B改60）可能被"写缓存"的交错顺序搞反，删掉就没这问题。
     *
     * 为什么是【先写库，后删缓存】，不能反？
     *   如果先删缓存再写库：删完到写完之间来了一个读请求，会把【旧值】重新填进缓存，
     *   库改完了缓存却永远是旧的（要等 TTL）。先写库后删缓存，最坏情况只是
     *   "删缓存前的一瞬间有请求读到旧值"，且下一次读就自愈 —— 窗口极小。
     *
     * 删失败怎么办？（面试点到为止）
     *   ① TTL 兜底：最多错 30~40 分钟（这就是为什么 TTL 不能太长）
     *   ② 进阶：删除失败重试 / 订阅 MySQL binlog 异步删（大厂方案，先知道名字即可）
     */
    public void updateSkuPrice(Long skuId, BigDecimal price) {
        Sku sku = skuMapper.selectById(skuId);
        if (sku == null) {
            throw new BizException("商品规格不存在");
        }
        sku.setPrice(price);
        skuMapper.updateById(sku);                       // ① 先写库
        redis.delete(SPU_CACHE_KEY + sku.getSpuId());    // ② 后删缓存（懒重建）
    }
}
