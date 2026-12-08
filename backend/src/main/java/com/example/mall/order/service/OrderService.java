package com.example.mall.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.mall.cart.service.CartService;
import com.example.mall.common.BizException;
import com.example.mall.common.UserContext;
import com.example.mall.order.OrderStatus;
import com.example.mall.order.dto.OrderCreateRequest;
import com.example.mall.order.dto.OrderVO;
import com.example.mall.order.entity.Order;
import com.example.mall.order.entity.OrderItem;
import com.example.mall.order.mapper.OrderItemMapper;
import com.example.mall.order.mapper.OrderMapper;
import com.example.mall.product.entity.Sku;
import com.example.mall.product.entity.Spu;
import com.example.mall.product.mapper.SkuMapper;
import com.example.mall.product.mapper.SpuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 订单业务层 —— Phase 4 的心脏：下单 = 事务 + 乐观锁防超卖 + 快照 + 幂等。
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final SkuMapper skuMapper;
    private final SpuMapper spuMapper;
    private final CartService cartService;
    private final StringRedisTemplate redis;

    // ==================== 下单 ====================

    /**
     * 下单主流程。整个方法是一个事务：里面的 SQL 要么全成功，要么全回滚。
     *
     * 五件事按顺序：
     *   ① 幂等检查（Redis SETNX）   —— 同一次提交只允许成功一次
     *   ② 读购物车勾选项并校验        —— 结算范围 = 勾选的商品
     *   ③ 拼订单 + 明细（快照）      —— 在内存里把数据准备好
     *   ④ 扣库存（乐观锁）+ 落库     —— 全在事务里，一步失败全回滚
     *   ⑤ 清购物车                  —— 成功后把买过的移出购物车
     */
    @Transactional(rollbackFor = Exception.class)
    public OrderVO createOrder(OrderCreateRequest req) {
        Long userId = UserContext.getUserId();

        // ---- ① 幂等检查：Redis SETNX 抢"提交资格证" ----
        // SETNX = SET if Not eXists：key 不存在才写入成功。天然适合"只允许第一个请求通过"。
        // 为什么用 Redis 不用数据库？—— 防重复要的是"快而准的拦截"，Redis 单线程原子执行，
        // 99% 的重复点击在这一行就被挡回去了，根本走不到数据库。
        // TTL 10 分钟：令牌是短时防抖用的，过期自动清理，不给 Redis 留垃圾。
        String submitKey = "lock:submit:" + userId + ":" + req.getSubmitToken();
        Boolean firstTime = redis.opsForValue().setIfAbsent(submitKey, "1", Duration.ofMinutes(10));
        if (Boolean.FALSE.equals(firstTime)) {
            throw new BizException("请勿重复提交订单");
        }

        try {
            return doCreate(userId, req);
        } catch (Exception e) {
            // 失败要退还"资格证"：不然用户下单失败（比如库存不足）后，
            // 10 分钟内连重试都被当成重复提交拦掉 —— 体验事故。
            // 注意：这条 DEL 不受 MySQL 事务管辖（Redis 和 MySQL 是两个系统），
            // 所以放在 catch 里手动做，而不是指望回滚。
            redis.delete(submitKey);
            throw e;
        }
    }

    private OrderVO doCreate(Long userId, OrderCreateRequest req) {
        // ---- ② 结算购物车里勾选的商品 ----
        Map<Long, Integer> cartItems = cartService.getSelectedItems();
        if (cartItems.isEmpty()) {
            throw new BizException("购物车没有勾选的商品，无法下单");
        }

        // 批量查 SKU（老朋友：防 N+1），一次拿全所有要买的规格
        List<Long> skuIds = new ArrayList<>(cartItems.keySet());
        List<Sku> skus = skuMapper.selectList(new LambdaQueryWrapper<Sku>().in(Sku::getId, skuIds));
        if (skus.size() != skuIds.size()) {
            throw new BizException("部分商品已下架，请刷新购物车");
        }

        List<Long> spuIds = skus.stream().map(Sku::getSpuId).distinct().toList();
        Map<Long, Spu> spuMap = spuMapper.selectList(new LambdaQueryWrapper<Spu>().in(Spu::getId, spuIds))
                .stream().collect(Collectors.toMap(Spu::getId, s -> s));

        // ---- ③ 内存里拼订单和明细（先别急着写库）----
        String orderNo = generateOrderNo();
        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setStatus(OrderStatus.WAIT_PAY.getCode());   // 状态机初始态：待支付
        order.setReceiverName(req.getReceiverName());
        order.setReceiverPhone(req.getReceiverPhone());
        order.setReceiverAddress(req.getReceiverAddress());

        List<OrderItem> items = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (Sku sku : skus) {
            int count = cartItems.get(sku.getId());
            if (sku.getStatus() != 1) {
                throw new BizException("商品[" + sku.getSpecs() + "]已停售");
            }

            OrderItem item = new OrderItem();
            item.setSkuId(sku.getId());
            item.setSpuId(sku.getSpuId());
            // ---- 快照：把此刻的商品信息"拍照"存进明细 ----
            Spu spu = spuMap.get(sku.getSpuId());
            item.setSpuName(spu != null ? spu.getName() : "商品已删除");
            item.setSpecs(sku.getSpecs());
            item.setMainImage(spu != null ? spu.getMainImage() : null);
            item.setPrice(sku.getPrice());               // 成交价快照 = 下单时的库价
            item.setCount(count);
            item.setSubtotal(sku.getPrice().multiply(BigDecimal.valueOf(count)));
            items.add(item);

            totalAmount = totalAmount.add(item.getSubtotal());
        }
        order.setTotalAmount(totalAmount);

        // ---- ④ 事务核心区：扣库存 → 插订单 → 插明细 ----
        // 顺序有讲究：先扣库存。如果库存不够，直接抛异常回滚，订单根本不会插进去。
        for (OrderItem item : items) {
            // 乐观锁条件更新：affected=0 就是没扣成功（库存不足）
            int affected = skuMapper.deductStock(item.getSkuId(), item.getCount());
            if (affected == 0) {
                // 抛异常 = 触发事务回滚 = 前面已经扣掉的库存全部自动还回去。
                // 这就是 @Transactional 的价值：不用手写"扣了3个，第4个失败，把前3个还回去"
                throw new BizException("库存不足：" + item.getSpuName() + " " + item.getSpecs());
            }
        }

        orderMapper.insert(order);   // MP 插入后自动回填 order.id（自增主键）

        // 明细挂上订单 id 再批量插（orderId 现在才有）
        for (OrderItem item : items) {
            item.setOrderId(order.getId());
            orderItemMapper.insert(item);
        }

        // ---- ⑤ 清购物车：买走的商品从车里移除（只移除勾选的，没勾选的留着） ----
        // 为什么放最后？—— 它是 Redis 操作，不参与 MySQL 事务。
        // 放最后能保证"只有订单真的落库了才清车"；放到扣库存前面的话，
        // 万一后面回滚了，用户的购物车却被清空了，损失不可接受。
        // （严格生产方案会用"事务提交后再清车"的回调，学习阶段点到为止。）
        cartService.removeItems(skuIds);

        return toVO(order, items);
    }

    /**
     * 订单号生成：yyyyMMddHHmmss + 6 位随机数。
     * 为什么不用自增 id 当订单号？—— 自增 id 会暴露"你们今天接了多少单"（商业机密），
     * 且分库分表后自增 id 会撞号。带时间的订单号还能一眼看出下单日期，客服好查。
     * （真正的分布式 ID 用雪花算法，学习阶段先用时间+随机。）
     */
    private String generateOrderNo() {
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        int rand = ThreadLocalRandom.current().nextInt(100000, 999999);
        return ts + rand;
    }

    // ==================== 支付 / 取消（状态机流转） ====================

    /** 模拟支付：待支付 → 已支付（真实项目在这调支付网关，回调改状态） */
    public void pay(String orderNo) {
        Order order = getOwnedOrder(orderNo);
        transition(order, OrderStatus.PAID);
    }

    /**
     * 取消订单：待支付 → 已取消，并【回补库存】。
     * 为什么只有待支付能取消？—— 已支付的取消涉及退款流程（调支付网关退款），
     * 状态机 canTransitionTo 会替我们挡住"已发货的订单被取消"这种灵异操作。
     */
    public void cancel(String orderNo) {
        Order order = getOwnedOrder(orderNo);
        transition(order, OrderStatus.CANCELLED);

        // 回补库存：把这件订单当时扣掉的库存还回去
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        for (OrderItem item : items) {
            skuMapper.restoreStock(item.getSkuId(), item.getCount());
        }
    }

    /** 状态流转的统一出口：先问状态机"能不能变"，能才落库 */
    private void transition(Order order, OrderStatus target) {
        OrderStatus current = OrderStatus.of(order.getStatus());
        if (!current.canTransitionTo(target)) {
            throw new BizException("订单状态不允许从[" + current.getDesc() + "]变到[" + target.getDesc() + "]");
        }
        order.setStatus(target.getCode());
        orderMapper.updateById(order);
    }

    // ==================== 查询 ====================

    /** 订单详情（含明细快照） */
    public OrderVO detail(String orderNo) {
        Order order = getOwnedOrder(orderNo);
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        return toVO(order, items);
    }

    /** 我的订单列表 */
    public List<OrderVO> listMyOrders() {
        List<Order> orders = orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, UserContext.getUserId())
                .orderByDesc(Order::getId));
        return orders.stream().map(o -> {
            List<OrderItem> items = orderItemMapper.selectList(
                    new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, o.getId()));
            return toVO(o, items);
        }).toList();
    }

    /**
     * 查单 + 归属校验：只能看/操作自己的订单。
     * 【安全细节】不校验归属 = 改个订单号就能看别人的订单（水平越权，CVE 级漏洞）。
     */
    private Order getOwnedOrder(String orderNo) {
        Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) {
            throw new BizException("订单不存在");
        }
        if (!order.getUserId().equals(UserContext.getUserId())) {
            throw new BizException("订单不存在");   // 故意说"不存在"而不是"不是你的"：不给攻击者确认订单号存在的机会
        }
        return order;
    }

    private OrderVO toVO(Order order, List<OrderItem> items) {
        OrderVO vo = new OrderVO();
        vo.setOrderNo(order.getOrderNo());
        vo.setStatus(order.getStatus());
        vo.setStatusDesc(OrderStatus.of(order.getStatus()).getDesc());
        vo.setTotalAmount(order.getTotalAmount());
        vo.setReceiverName(order.getReceiverName());
        vo.setReceiverPhone(order.getReceiverPhone());
        vo.setReceiverAddress(order.getReceiverAddress());
        vo.setCreatedAt(order.getCreatedAt());
        vo.setItems(items.stream().map(i -> {
            OrderVO.OrderItemVO item = new OrderVO.OrderItemVO();
            item.setSkuId(i.getSkuId());
            item.setSpuId(i.getSpuId());
            item.setSpuName(i.getSpuName());
            item.setSpecs(i.getSpecs());
            item.setMainImage(i.getMainImage());
            item.setPrice(i.getPrice());
            item.setCount(i.getCount());
            item.setSubtotal(i.getSubtotal());
            return item;
        }).toList());
        return vo;
    }
}
