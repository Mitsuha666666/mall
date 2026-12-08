-- ============================================================
-- Phase 2：商品模块三张表（category / spu / sku）
-- 手动执行（数据卷已存在，initdb.d 不会重跑）：
--   docker exec -i mall-mysql mysql -uroot -proot123 --default-character-set=utf8mb4 mall < sql/product.sql
-- ============================================================

USE mall;

-- ---------------- 商品分类（树形结构） ----------------
-- 为什么 parent_id 不用外键约束？——互联网项目惯例：外键只在数据量小的系统用，
-- 高并发下外键检查是性能负担，且分库分表后跨库外键根本没法用。"父分类存在"由代码保证。
-- 为什么 parent_id 默认 0 表示根节点？——0 不会是任何一行的自增 id，天然"无父"，
-- 比用 NULL 好：NULL 参与比较/索引的行为很反直觉（NULL = NULL 是 false！）
CREATE TABLE IF NOT EXISTS `category` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '分类ID',
  `parent_id`  BIGINT      NOT NULL DEFAULT 0 COMMENT '父分类ID，0=顶级分类',
  `name`       VARCHAR(50) NOT NULL COMMENT '分类名（如：手机数码）',
  `level`      TINYINT     NOT NULL DEFAULT 1 COMMENT '层级：1=一级 2=二级 3=三级',
  `sort`       INT         NOT NULL DEFAULT 0 COMMENT '排序号（同级内升序展示）',
  `status`     TINYINT     NOT NULL DEFAULT 1 COMMENT '状态：0=隐藏 1=显示',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_parent_id` (`parent_id`)   -- 查"某分类的子分类"、"整棵树"都会按 parent_id 找
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品分类表';

-- ---------------- 商品 SPU（一款商品） ----------------
-- 存"这款商品"的公共信息：名字、卖点、图片、图文详情。
-- 价格和库存不在这！它们属于具体的 SKU 规格。
CREATE TABLE IF NOT EXISTS `spu` (
  `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'SPU ID',
  `category_id` BIGINT        NOT NULL COMMENT '所属分类ID（挂叶子分类）',
  `name`        VARCHAR(120)  NOT NULL COMMENT '商品名称',
  `subtitle`    VARCHAR(200)  DEFAULT NULL COMMENT '副标题/卖点（列表页那行小字）',
  `main_image`  VARCHAR(255)  DEFAULT NULL COMMENT '主图URL',
  `detail`      TEXT          COMMENT '图文详情（HTML，学习阶段存文本即可）',
  `status`      TINYINT       NOT NULL DEFAULT 1 COMMENT '状态：0=下架 1=上架',
  `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_category_id` (`category_id`),  -- 列表页"按分类筛选商品"的查询路径
  KEY `idx_status` (`status`)             -- 只查上架商品时用
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品SPU表';

-- ---------------- 商品 SKU（一种规格） ----------------
-- 为什么 price 用 DECIMAL 不用 DOUBLE？——钱！DOUBLE 是浮点数，
-- 0.1+0.2=0.30000000000000004，对账对不平。DECIMAL 是定点数，一分不差。
-- 为什么 stock 是 INT 不做乐观锁字段？——Phase 2 先建模，防超卖（乐观锁/预扣）是 Phase 4/5 的课。
CREATE TABLE IF NOT EXISTS `sku` (
  `id`         BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'SKU ID',
  `spu_id`     BIGINT        NOT NULL COMMENT '所属SPU ID',
  `specs`      VARCHAR(200)  NOT NULL COMMENT '规格描述（如：黑色/256G）',
  `price`      DECIMAL(10,2) NOT NULL COMMENT '价格（元）',
  `stock`      INT           NOT NULL DEFAULT 0 COMMENT '库存',
  `status`     TINYINT       NOT NULL DEFAULT 1 COMMENT '状态：0=停售 1=在售',
  `created_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_spu_id` (`spu_id`)   -- 查"这款商品的所有规格"；批量查多个SPU的最低价也走它
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商品SKU表';

-- ============================================================
-- 测试数据（先喂点料，接口写完就能看到效果）
-- ============================================================

-- 分类：3 个一级 + 每个下面 2 个二级（parent_id 用固定 ID 1~9，方便理解；生产用 ON DUPLICATE 或查后插入）
INSERT INTO `category` (`id`, `parent_id`, `name`, `level`, `sort`) VALUES
  (1, 0, '手机数码', 1, 1),
  (2, 0, '服饰鞋包', 1, 2),
  (3, 0, '食品生鲜', 1, 3),
  (4, 1, '手机',     2, 1),
  (5, 1, '耳机',     2, 2),
  (6, 2, '男装',     2, 1),
  (7, 2, '运动鞋',   2, 2),
  (8, 3, '水果',     2, 1),
  (9, 3, '零食',     2, 2);

-- SPU：6 款商品，覆盖不同分类
INSERT INTO `spu` (`id`, `category_id`, `name`, `subtitle`, `main_image`, `detail`, `status`) VALUES
  (1, 4, 'iPhone 15 Pro',      '钛金属设计，A17 Pro 芯片',     'https://img.example.com/iphone15pro.jpg',  '<p>iPhone 15 Pro 详情图文</p>', 1),
  (2, 4, '小米 14',             '徕卡光学，骁龙8Gen3',          'https://img.example.com/mi14.jpg',        '<p>小米 14 详情图文</p>',       1),
  (3, 5, 'AirPods Pro 2',      '自适应降噪，USB-C',            'https://img.example.com/airpods.jpg',     '<p>AirPods Pro 2 详情图文</p>', 1),
  (4, 6, '纯棉基础T恤',          '重磅300g，不起球',             'https://img.example.com/tshirt.jpg',      '<p>T恤 详情图文</p>',           1),
  (5, 7, 'Air Zoom 跑鞋',      '轻量缓震，日常慢跑',           'https://img.example.com/runshoes.jpg',    '<p>跑鞋 详情图文</p>',          1),
  (6, 8, '智利进口车厘子 2斤',   'JJ级大果，冷链直达',           'https://img.example.com/cherry.jpg',      '<p>车厘子 详情图文</p>',        0);

-- SKU：价格和库存挂在规格上（注意每款的最低价不同——列表页"起价"就是 MIN(price)）
INSERT INTO `sku` (`id`, `spu_id`, `specs`, `price`, `stock`) VALUES
  (1, 1, '原色钛金属/256G', 7999.00, 100),
  (2, 1, '原色钛金属/512G', 9999.00, 50),
  (3, 1, '蓝色钛金属/256G', 7999.00, 80),
  (4, 2, '黑色/256G',       3999.00, 200),
  (5, 2, '白色/512G',       4599.00, 120),
  (6, 3, '标准版',          1799.00, 300),
  (7, 4, '白色/L',           99.00, 500),
  (8, 4, '黑色/XL',          99.00, 400),
  (9, 5, '黑色/42',         599.00, 150),
  (10, 5, '白色/43',        599.00, 150),
  (11, 6, '2斤装',          129.00, 80);
