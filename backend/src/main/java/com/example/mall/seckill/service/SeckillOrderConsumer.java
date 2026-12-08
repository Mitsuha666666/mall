package com.example.mall.seckill.service;

import com.example.mall.order.OrderStatus;
import com.example.mall.order.entity.Order;
import com.example.mall.order.entity.OrderItem;
import com.example.mall.order.mapper.OrderItemMapper;
import com.example.mall.order.mapper.OrderMapper;
import com.example.mall.product.entity.Sku;
import com.example.mall.product.entity.Spu;
import com.example.mall.product.mapper.SkuMapper;
import com.example.mall.product.mapper.SpuMapper;
import com.example.mall.seckill.entity.SeckillActivity;
import com.example.mall.seckill.mapper.SeckillActivityMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 秒杀队列消费者 —— 削峰的下半场。
 *
 * 抢购请求只负责"抢资格"（Redis 微秒级），真正的订单落库由这个定时任务
 * 按自己的节奏慢慢做 —— MySQL 面对的永远是"一批一批的小请求"，不是洪峰。
 *
 * 【为什么用定时任务不用 MQ？】
 *   生产上这一层通常是 RabbitMQ/RocketMQ/Kafka（可靠、能横向扩消费者）。
 *   学习项目用 Redis List + @Scheduled 模拟同样的"生产者-消费者"模型：
 *   核心思想一致 —— 把"接单"和"落库"解耦，让两端各按各的速度跑。
 *   简历上可以写"基于 Redis List 的轻量级消息队列实现异步削峰"。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SeckillOrderConsumer {

    private final SeckillActivityMapper activityMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final SkuMapper skuMapper;
    private final SpuMapper spuMapper;
    private final StringRedisTemplate redis;

    /** 每次最多消费多少条：批太大 = 一次砸 MySQL 太重；批太小 = 消费不过来队列积压 */
    private static final int BATCH_SIZE = 20;

    /**
     * 定时消费入口：每 2 秒扫一遍所有活动的队列。
     * fixedDelay = 上一次跑完后再等 2 秒 —— 不会叠加执行，
     * 上一批还没消费完时新 tick 不会插进来（防止并发消费把顺序搞乱）。
     */
    @Scheduled(fixedDelay = 2000)
    public void consume() {
        // 活动表通常就几十行，整表查出来遍历成本可忽略。
        // 【为什么不去 Redis 扫队列 key？】KEYS/SCAN 遍历 Redis 是大忌（阻塞单线程），
        // 用 DB 的活动列表反推"该消费哪些队列"更稳。
        List<SeckillActivity> activities = activityMapper.selectList(null);
        for (SeckillActivity act : activities) {
            consumeQueue(act);
        }
    }

    private void consumeQueue(SeckillActivity act) {
        String queueKey = "seckill:queue:" + act.getId();
        for (int i = 0; i < BATCH_SIZE; i++) {
            // RPOP：从队列尾取一条（和 LPUSH 配对 = 先进先出）。
            // 【消息可靠性点到为止】RPOP 取出后消息就没了，如果落库前进程崩了，这条会丢。
            // 生产方案：RPOPLPUSH 到"处理中队列"，落库成功才 LREM 删除（ack 机制）；
            // 或直接用 MQ 的手动 ack。学习项目先用 RPOP，知道有这个坑即可。
            String msg = redis.opsForList().rightPop(queueKey);
            if (msg == null) {
                return;   // 队列空了，这个活动消费完，看下一个
            }
            try {
                createSeckillOrder(act, msg);
            } catch (Exception e) {
                // 落库失败（比如数据库抖了一下）：记日志 + 挪进"死信队列"，人工排查。
                // 【为什么不塞回原队列？】塞回去如果还失败就无限循环，把队列堵死；
                // 死信队列 = 认输但留证据，宁可少一张单，不可卡死整条管道。
                log.error("秒杀订单落库失败，转入死信队列: activityId={}, msg={}, err={}",
                        act.getId(), msg, e.getMessage());
                redis.opsForList().leftPush("seckill:queue:dead", act.getId() + ":" + msg);
            }
        }
    }

    /**
     * 把一条"抢购资格"落成真订单。
     * 消息格式：userId:时间戳。时间戳在这里可以做"下单时间"参考，也为排查留痕。
     *
     * 【注意】这里是定时任务线程，没有请求上下文，
     * UserContext（ThreadLocal）是空的 —— 所以 userId 必须从消息里解出来，
     * 不能像 controller 那样 UserContext.getUserId()（会 NPE，经典坑）。
     */
    private void createSeckillOrder(SeckillActivity act, String msg) {
        String[] parts = msg.split(":");
        Long userId = Long.valueOf(parts[0]);

        // 取商品信息做快照（Phase 4 的老规矩：成交时的名称/规格/价格拍照存进明细）
        Sku sku = skuMapper.selectById(act.getSkuId());
        Spu spu = spuMapper.selectById(act.getSpuId());

        String orderNo = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + ThreadLocalRandom.current().nextInt(100000, 999999);

        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setStatus(OrderStatus.WAIT_PAY.getCode());
        order.setTotalAmount(act.getSeckillPrice());   // 秒杀单：1 件，总价 = 秒杀价
        // 收货信息用占位符：秒杀是"先抢后填"——抢购接口只抢资格不带地址，
        // 用户支付前补填（真实电商还有"15 分钟不填不付则资格作废回补库存"）。
        // 这里用占位符绕过 NOT NULL 约束，字段含义不变。
        order.setReceiverName("待填写");
        order.setReceiverPhone("待填写");
        order.setReceiverAddress("待填写");
        orderMapper.insert(order);

        OrderItem item = new OrderItem();
        item.setOrderId(order.getId());
        item.setSkuId(act.getSkuId());
        item.setSpuId(act.getSpuId());
        item.setSpuName(spu != null ? spu.getName() : "商品已删除");
        item.setSpecs(sku != null ? sku.getSpecs() : "");
        item.setMainImage(spu != null ? spu.getMainImage() : null);
        // 【关键】成交价 = 活动秒杀价快照，不是 sku.price！
        // 活动结束后这张单依然显示 7499 —— 快照的意义 Phase 4 讲过，一模一样。
        item.setPrice(act.getSeckillPrice());
        item.setCount(1);
        item.setSubtotal(act.getSeckillPrice());
        orderItemMapper.insert(item);

        log.info("秒杀订单落库成功: orderNo={}, userId={}, activityId={}, price={}",
                orderNo, userId, act.getId(), act.getSeckillPrice());
    }
}
