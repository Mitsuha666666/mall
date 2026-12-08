package com.example.mall.product.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.mall.product.dto.CategoryVO;
import com.example.mall.product.entity.Category;
import com.example.mall.product.mapper.CategoryMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 分类业务层 —— 核心是"内存组装树"，外加 Redis 缓存（分类几乎不变，是缓存的理想对象）。
 */
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryMapper categoryMapper;
    private final StringRedisTemplate redis;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 整棵树一把梭的缓存 key（实验 B：仿照商品详情做的 cache-aside） */
    private static final String TREE_CACHE_KEY = "category:tree";

    /** TTL 给 60 分钟：分类变动极少，缓存久一点命中率更高 */
    private static final long TREE_TTL_MINUTES = 60;

    /**
     * 查整棵分类树 —— Cache-Aside 三步走（和商品详情同款套路）：
     *   ① 查 Redis，命中直接返回
     *   ② 未命中 → 查库拼树（原逻辑）
     *   ③ 写回 Redis（TTL 60 分钟）
     *
     * 为什么分类树不需要三兄弟防护？
     *   穿透：这个接口没有"用户传的 id"，key 是固定的 category:tree —— 没有"查不存在的东西"这回事
     *   击穿：key 过期瞬间并发回源，最坏也只是多查【一条】全表 SQL —— 本来就很便宜
     *   雪崩：整个分类树就一个 key，谈不上"大批 key 集体过期"
     *   结论：防护是有成本的，只给真正疼的地方上药 —— 这也是设计能力的体现。
     */
    public List<CategoryVO> tree() {
        // ---- ① 查缓存 ----
        String json = redis.opsForValue().get(TREE_CACHE_KEY);
        if (json != null) {
            try {
                // List<CategoryVO> 是"带泛型的类型"，反序列化要 TypeReference 帮忙保住泛型
                // （泛型在 JVM 里是擦除的，readValue(json, List.class) 会得到 List 裸类型）
                return objectMapper.readValue(json, new TypeReference<List<CategoryVO>>() {});
            } catch (JsonProcessingException e) {
                redis.delete(TREE_CACHE_KEY);   // 缓存坏了就删掉，走下面的查库路径自愈
            }
        }

        // ---- ② 回源：查库拼树 ----
        // 1) 拉全表，按 sort 排序 —— 同级分类的展示顺序就定死了，前端不用再排
        List<Category> all = categoryMapper.selectList(
                new LambdaQueryWrapper<Category>()
                        .orderByAsc(Category::getSort)
                        .orderByAsc(Category::getId));

        // 2) 归桶：parentId -> 该父分类下的所有子分类
        Map<Long, List<Category>> byParent = all.stream()
                .collect(Collectors.groupingBy(Category::getParentId));

        // 3) 从根（parentId=0 的桶）开始挂树
        List<CategoryVO> tree = buildChildren(0L, byParent);

        // ---- ③ 写回缓存 ----
        try {
            redis.opsForValue().set(TREE_CACHE_KEY, objectMapper.writeValueAsString(tree),
                    TREE_TTL_MINUTES, TimeUnit.MINUTES);
        } catch (JsonProcessingException e) {
            // 序列化失败不影响本次返回
        }
        return tree;
    }

    /** 递归：取 parentId=pid 的桶，逐个转成 VO 并挂上各自的子树。递归深度=树层级（3），无栈溢出风险 */
    private List<CategoryVO> buildChildren(Long pid, Map<Long, List<Category>> byParent) {
        List<Category> children = byParent.getOrDefault(pid, List.of());
        List<CategoryVO> voList = new ArrayList<>();
        for (Category c : children) {
            CategoryVO vo = new CategoryVO();
            vo.setId(c.getId());
            vo.setName(c.getName());
            vo.setLevel(c.getLevel());
            vo.setSort(c.getSort());
            vo.setChildren(buildChildren(c.getId(), byParent));  // 递归点
            voList.add(vo);
        }
        return voList;
    }
}
