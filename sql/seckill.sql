-- ============================================================
-- Phase 5：秒杀模块
-- 执行方式：手动执行（initdb.d 只在容器首次建库时跑，老规矩）
--   docker exec -i mall-mysql mysql -uroot -proot123 mall < sql/seckill.sql
-- ============================================================

-- 秒杀活动表：一场秒杀 = 一行记录
-- 【为什么不直接改 sku 表？】
--   ① 活动有生命周期（未开始/进行中/已结束），SKU 本身没有"起止时间"概念
--   ② 活动价是临时的，结束后自动恢复原价——原价还在 sku.price 里，动都不用动
--   ③ 活动库存是独立的一批货（比如专门拨 10 件做秒杀），和日常库存分开算
CREATE TABLE IF NOT EXISTS seckill_activity (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    spu_id      BIGINT         NOT NULL COMMENT '活动商品 SPU',
    sku_id      BIGINT         NOT NULL COMMENT '活动规格 SKU（一场活动只抢一个规格，简化模型）',
    title       VARCHAR(128)   NOT NULL COMMENT '活动标题，如"iPhone 17 秒杀专场"',
    seckill_price DECIMAL(10,2) NOT NULL COMMENT '秒杀价',
    total_stock INT            NOT NULL COMMENT '活动库存（独立于 sku.stock 的一批货）',
    start_time  DATETIME       NOT NULL COMMENT '开始时间',
    end_time    DATETIME       NOT NULL COMMENT '结束时间',
    status      TINYINT        NOT NULL DEFAULT 1 COMMENT '1=启用 0=停用（管理员手动下线）',
    created_at  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sku (sku_id),
    KEY idx_time (start_time, end_time)
) COMMENT '秒杀活动';

-- 【为什么库存不在这里扣？】
-- total_stock 只是"登记的活动库存"，真正的扣减走 Redis（预扣），
-- 这张表本身在秒杀进行中几乎只读——这正是"让 MySQL 少干活"的体现。
-- 最终落库时才把 Redis 的扣减结果同步成订单。

INSERT INTO seckill_activity (spu_id, sku_id, title, seckill_price, total_stock, start_time, end_time, status) VALUES
(1, 1, 'iPhone 17 Pro 秒杀专场', 7499.00, 10, '2026-10-04 00:00:00', '2026-12-31 23:59:59', 1),
(1, 2, 'iPhone 17 Pro 512G 秒杀', 8999.00, 5, '2026-10-04 00:00:00', '2026-12-31 23:59:59', 1);
