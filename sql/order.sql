-- ============================================================
-- Phase 4：订单两张表（orders / order_item）
-- 手动执行（数据卷已存在，initdb.d 不会重跑）：
--   docker exec -i mall-mysql mysql -uroot -proot123 --default-character-set=utf8mb4 mall < sql/order.sql
-- ============================================================

USE mall;

-- ---------------- 订单主表 ----------------
-- 为什么表名用 orders 不叫 order？—— order 是 MySQL 的保留关键字
-- （SELECT ... ORDER BY 里的 ORDER），当表名要加反引号转义，自找麻烦。
-- （注意 -- 注释后面必须跟空格，否则 MySQL 把它当语法——刚踩的坑就是这个）
CREATE TABLE IF NOT EXISTS `orders` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '订单ID',
  `order_no`     VARCHAR(32)   NOT NULL COMMENT '订单号（对外业务单号）',
  `user_id`      BIGINT        NOT NULL COMMENT '下单用户ID',
  `status`       TINYINT       NOT NULL DEFAULT 10 COMMENT '状态：10待支付 20已支付 30已发货 40已完成 50已取消',
  `total_amount` DECIMAL(10,2) NOT NULL COMMENT '订单总金额（元）',
  -- 收货地址也是"快照"：用户后来改了地址簿，历史订单的收货信息不能跟着变（发货要按下单时的地址）
  `receiver_name`    VARCHAR(50)  NOT NULL COMMENT '收货人姓名（快照）',
  `receiver_phone`   VARCHAR(20)  NOT NULL COMMENT '收货电话（快照）',
  `receiver_address` VARCHAR(255) NOT NULL COMMENT '收货地址（快照）',
  `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),  -- 订单号唯一：既是查单依据，也是幂等的"数据库兜底"（后面讲）
  KEY `idx_user_id` (`user_id`)           -- 最高频查询："我的订单列表" 按 user_id 翻页
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单主表';

-- ---------------- 订单明细表 ----------------
-- 一个订单可以买多件不同的商品 → 一主多从（orders 1 ── n order_item）
CREATE TABLE IF NOT EXISTS `order_item` (
  `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '明细ID',
  `order_id`    BIGINT        NOT NULL COMMENT '所属订单ID',
  `sku_id`      BIGINT        NOT NULL COMMENT 'SKU ID（回溯用：还能查到现在的商品）',
  `spu_id`      BIGINT        NOT NULL COMMENT 'SPU ID（订单页跳回商品详情用）',
  -- ↓↓↓ 以下全是【快照】：下单那一刻的商品长相，之后商品改名/改价/换图一概不影响 ↓↓↓
  `spu_name`    VARCHAR(120)  NOT NULL COMMENT '商品名称快照',
  `specs`       VARCHAR(200)  NOT NULL COMMENT '规格快照（如：黑色/256G）',
  `main_image`  VARCHAR(255)  DEFAULT NULL COMMENT '主图快照',
  `price`       DECIMAL(10,2) NOT NULL COMMENT '成交单价快照（下单时的价格）',
  `count`       INT           NOT NULL COMMENT '购买数量',
  `subtotal`    DECIMAL(10,2) NOT NULL COMMENT '小计 = price * count',
  `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`)   -- 查"某个订单的所有明细"
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单明细表（商品快照）';

-- 为什么不给 order_item 再建个 sku_id 的索引？——本项目没有"按商品查历史订单"的需求，
-- 索引不是越多越好：每个索引都是一棵要维护的 B+ 树，拖慢写入。够用就停。

-- ============================================================
-- 测试数据不预置 —— 订单是"买"出来的，等接口写完用 curl 下真单
-- ============================================================
