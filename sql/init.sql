-- ============================================================
-- 数据库初始化脚本（MySQL 容器首次启动时自动执行）
-- ============================================================

USE mall;

-- ---------------- 用户表（Phase 1） ----------------
-- 为什么 password 用 VARCHAR(100)？存的不是明文！是 BCrypt 加密后的 60 位定长字符串
-- 为什么 username 加 UNIQUE？数据库层面兜底"用户名唯一"，不全靠代码判断
CREATE TABLE IF NOT EXISTS `user` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `username`   VARCHAR(50)  NOT NULL COMMENT '登录名（唯一）',
  `password`   VARCHAR(100) NOT NULL COMMENT '密码（BCrypt 加密存储，不可逆）',
  `nickname`   VARCHAR(50)  DEFAULT NULL COMMENT '昵称',
  `phone`      VARCHAR(20)  DEFAULT NULL COMMENT '手机号',
  `avatar`     VARCHAR(255) DEFAULT NULL COMMENT '头像URL',
  `role`       TINYINT      NOT NULL DEFAULT 0 COMMENT '角色：0=普通用户 1=管理员',
  `status`     TINYINT      NOT NULL DEFAULT 1 COMMENT '状态：0=禁用 1=正常',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';
