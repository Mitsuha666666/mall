package com.example.mall.seckill.service;

import com.example.mall.common.BizException;
import com.example.mall.common.UserContext;
import com.example.mall.seckill.dto.SeckillActivityVO;
import com.example.mall.seckill.dto.SeckillBuyVO;
import com.example.mall.seckill.entity.SeckillActivity;
import com.example.mall.seckill.mapper.SeckillActivityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 秒杀业务层 —— Phase 5 的心脏。
 * 核心思想（面试直接背）：
 *   能在 Redis 挡掉的请求，绝不让它走到 MySQL。
 */
@Service
@RequiredArgsConstructor
public class SeckillService {

    private final SeckillActivityMapper activityMapper;
    private final StringRedisTemplate redis;

    /**
     * 活动库存放在 Redis 的 key —— seckill:stock:{activityId} → 剩余库存数字。
     * 【为什么库存要放 Redis？】见 doSeckill 的预扣逻辑，那里是主战场。
     */
    public static String stockKey(Long activityId) {
        return "seckill:stock:" + activityId;
    }

    // ==================== 活动查询 ====================

    /**
     * 活动详情：DB 拿登记信息 + Redis 拿实时剩余库存。
     * 【为什么剩余库存读 Redis 不读 DB？】
     *   秒杀进行中扣库存全发生在 Redis（见 doSeckill），DB 里的 total_stock 不动，
     *   读 DB 永远显示"还有 10 件"，而 Redis 里可能已经抢光了 —— 页面库存必须读 Redis。
     */
    public SeckillActivityVO detail(Long activityId) {
        SeckillActivity act = activityMapper.selectById(activityId);
        if (act == null) {
            throw new BizException("秒杀活动不存在");
        }

        SeckillActivityVO vo = new SeckillActivityVO();
        vo.setId(act.getId());
        vo.setSpuId(act.getSpuId());
        vo.setSkuId(act.getSkuId());
        vo.setTitle(act.getTitle());
        vo.setSeckillPrice(act.getSeckillPrice());
        vo.setTotalStock(act.getTotalStock());
        vo.setStartTime(act.getStartTime());
        vo.setEndTime(act.getEndTime());
        vo.setRemainStock(getRemainStock(act));
        vo.setStatus(computeStatus(act));
        vo.setStatusDesc(switch (vo.getStatus()) {
            case 0 -> "未开始";
            case 1 -> "进行中";
            default -> "已结束";
        });
        return vo;
    }

    /**
     * 读活动剩余库存。
     * 【为什么 setIfAbsent 初始化？】—— 首次访问时把 DB 的 total_stock 灌进 Redis，
     * 之后所有读写都以 Redis 为准。setIfAbsent（SETNX）保证并发下只灌一次，
     * 不会两个请求同时初始化把已扣掉的库存又刷回 10（那就会超卖！）。
     * 【为什么值用 String？】—— Redis 的 INCR/DECR 系列只对"整数字符串"生效，
     * 这是后面原子扣减的前提。StringRedisTemplate 天然全是 String，正好。
     */
    private int getRemainStock(SeckillActivity act) {
        String key = stockKey(act.getId());
        Boolean first = redis.opsForValue().setIfAbsent(key, String.valueOf(act.getTotalStock()));
        String val = redis.opsForValue().get(key);
        return val == null ? 0 : Integer.parseInt(val);
    }

    /**
     * 活动状态：按"当前时间 vs 起止时间"算。
     * 【为什么不用 status 字段存"进行中"？】—— 时间是连续流动的，
     * 让一个定时任务每秒去改 DB 状态字段是跟时间赛跑，必然有误差窗口；
     * 而"用当前时间实时判断"永远准确，status 字段只留给管理员手动停用。
     */
    private int computeStatus(SeckillActivity act) {
        if (act.getStatus() != 1) {
            return 2;   // 管理员停用 → 对外当作已结束
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(act.getStartTime())) {
            return 0;
        }
        if (now.isAfter(act.getEndTime())) {
            return 2;
        }
        return 1;
    }

    // ==================== 抢购主流程（Phase 5 核心） ====================

    /** 每个用户每秒最多请求 5 次：防手抖连点 + 防脚本刷接口 */
    private static final int RATE_LIMIT = 5;

    /**
     * 抢购 —— 四道闸门，一道比一道贵，能早挡就早挡：
     *
     *   ① 限流（Redis INCR）        ← 最便宜，先挡恶意刷子
     *   ② 活动校验（1 次 DB 查询）    ← 挡"活动没开始/已结束"的
     *   ③ 一人一单（Redis SETNX）    ← 挡重复抢购的
     *   ④ 预扣库存（Redis DECR）     ← 最关键，只放 total_stock 个人过
     *   ⑤ 进队列（Redis LPUSH）      ← 抢到资格的排队等落库，削峰
     *
     * ④⑤ 全程不碰 MySQL —— 10000 个请求打进来，MySQL 只会在后台被消费到 10 次。
     */
    public SeckillBuyVO doSeckill(Long activityId) {
        Long userId = UserContext.getUserId();

        // ---- ① 限流：INCR 计数，超限拒绝 ----
        // key 带上"秒级时间窗"，所以每秒一个独立计数器，天然滑动窗口的近似。
        // 【为什么 INCR 能做限流？】INCR 是原子的：10000 个请求同时 +1，
        // Redis 单线程排队执行，结果一定是精确的 10000，绝不会两个请求读到同一个值都判断"才第 5 次"。
        // 先 INCR 再 EXPIRE：首次访问时给 key 设 60s 寿命，之后每秒的计数器到期自动消失。
        // （生产级做法是 Lua 脚本把 INCR+EXPIRE 合成原子操作，学习阶段点到为止。）
        String rateKey = "rate:buy:" + userId + ":" + LocalDateTime.now().getSecond();
        Long count = redis.opsForValue().increment(rateKey);
        if (count != null && count == 1) {
            redis.expire(rateKey, Duration.ofSeconds(60));
        }
        if (count != null && count > RATE_LIMIT) {
            throw new BizException("手速太快了，请歇一秒再试");
        }

        // ---- ② 活动校验：存在 + 进行中 ----
        SeckillActivity act = activityMapper.selectById(activityId);
        if (act == null) {
            throw new BizException("秒杀活动不存在");
        }
        if (computeStatus(act) != 1) {
            throw new BizException("活动未开始或已结束");
        }

        // ---- ③ 一人一单：SETNX 抢"购买资格证" ----
        // 和 Phase 4 下单幂等的 submitToken 同一个套路：key 不存在才写入成功。
        // 不过这里资格证【永久有效】（不过期）：一场活动一个人只允许中一次，
        // 过期了就又能抢，等于白设。活动结束后这些 key 可以整批清理（省空间）。
        String boughtKey = "seckill:bought:" + activityId + ":" + userId;
        Boolean firstBuy = redis.opsForValue().setIfAbsent(boughtKey, "1");
        if (Boolean.FALSE.equals(firstBuy)) {
            throw new BizException("您已抢购过该活动，请勿重复抢购");
        }

        // ---- ④ 预扣库存：DECR 原子减 ----
        // 【为什么这里是 DECR 而不是 Phase 4 的 UPDATE ... WHERE stock>=1？】
        //   秒杀的瓶颈是"每秒几万次请求 vs MySQL 每秒几千次写入"。
        //   Redis 单机 QPS 10万+，一个 DECR 微秒级完成，MySQL 一条 UPDATE 要走网络+磁盘日志，毫秒级。
        //   差 100 倍以上 —— 秒杀场景必须把"判断够不够"这一步搬到 Redis 做。
        // 【为什么 DECR 是原子的？】Redis 单线程执行命令，DECR 就是一条命令：
        //   10000 个请求排队减 1，结果一定是精确的 -9990，绝不会两个请求同时读到 10 都减成 9。
        //   这就是"Redis 预扣库存"五个字的全部秘密。
        String stockKey = stockKey(activityId);
        Long remain = redis.opsForValue().decrement(stockKey);
        if (remain == null || remain < 0) {
            // 扣成负数 = 库存没了。加回去（抵消刚才那一扣），退还资格证，拒绝。
            // 【为什么要加回去？】DECR 已经把 0 减成 -1 了，不还回去，
            // 下次活动初始化时读到 -1，库存凭空少一个。
            if (remain != null) {
                redis.opsForValue().increment(stockKey);
            }
            redis.delete(boughtKey);
            throw new BizException("手慢了，已被抢光");
        }

        // ---- ⑤ 进队列：把"抢购资格"塞进 Redis List，等后台慢慢落库 ----
        // 【为什么不直接在这写 MySQL 订单？】—— 这就是"异步削峰"：
        //   假设 100 人抢到，同步落库 = 100 个请求各带 5 条 SQL 同时砸 MySQL；
        //   进队列 = 这 100 个请求 3 毫秒内全部返回"抢到了"，
        //   后台定时任务按自己的节奏（比如一次 20 条）慢慢落库 —— MySQL 表示很舒服。
        // 【Redis List 为什么能当队列？】LPUSH 左进 RPOP 右出 = 先进先出，
        // 两个命令都是 O(1) 原子操作，谁先 LPUSH 谁先被 RPOP，绝不错序。
        String queueKey = "seckill:queue:" + activityId;
        String msg = userId + ":" + System.currentTimeMillis();   // 谁 + 什么时刻抢到的
        redis.opsForList().leftPush(queueKey, msg);

        SeckillBuyVO vo = new SeckillBuyVO();
        vo.setResult("SUCCESS");
        vo.setMessage("抢购成功！订单正在加急生成中");
        vo.setCount(1);
        return vo;
    }
}
