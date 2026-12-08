# mall-lite 轻量电商商城

一个前后端分离的全栈电商项目，用于 Java 后端实习面试展示。覆盖用户登录、商品浏览、购物车、下单、秒杀等核心流程，重点实践 Redis 缓存、JWT 鉴权与秒杀高并发方案。

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Spring Boot 3.5、MyBatis-Plus 3.5、JWT（jjwt） |
| 数据库 | MySQL 8 |
| 缓存 | Redis 7（缓存、分布式锁、秒杀队列、token 存储） |
| 前端 | Vue 3 + Element Plus + Pinia + Vue Router + Vite |
| 部署 | Docker Compose + Nginx |

## 功能

- 用户注册 / 登录：JWT 无状态认证，token 存 Redis 支持主动失效
- 商品分类、SPU/SKU 商品列表与详情
- 购物车
- 下单与订单查询
- 秒杀活动：Redis 预扣库存 + 请求削峰 + 异步下单

## 项目结构

```
project-1
├── backend            -- Spring Boot 后端
├── frontend           -- Vue 3 前端
├── sql                -- 建表与初始化脚本
├── docker-compose.yml -- 一键编排 MySQL / Redis / 后端 / 前端
├── DESIGN.md          -- 项目设计文档
├── CODE.md            -- 代码说明
└── 核心代码详解.md     -- 核心逻辑讲解
```

## 技术亮点

1. **缓存击穿**：热点 key 失效瞬间用 `SETNX` 互斥锁只放一个请求回源查库，其余请求短暂等待后重试，避免数据库被打穿。
2. **防 N+1**：商品列表用一次 `IN` 查询批量取回所有 SKU，再在内存里分组求最低价，列表接口固定 2 条 SQL。
3. **秒杀削峰**：下单请求先写入 Redis List 缓冲，异步消费者落库，避免瞬时流量直接压到数据库。
4. **JWT + Redis**：接口鉴权本身无状态，同时把 token 存入 Redis，实现登出即失效、强制下线。

## 本地运行

### 方式一：Docker Compose 一键启动

```bash
docker compose up -d
```

### 方式二：分别启动

```bash
# 1. 启动 MySQL / Redis
docker compose up -d mysql redis

# 2. 导入表结构（端口、账号见下方配置说明）
mysql -h127.0.0.1 -P3307 -uroot -proot123 mall < sql/init.sql

# 3. 后端
cd backend && mvn spring-boot:run

# 4. 前端
cd frontend && npm install && npm run dev
```

前端默认地址 `http://localhost:5173`，接口经 Vite 代理到 `http://localhost:8080`。

## 配置说明

`backend/src/main/resources/application.yml` 中为**本地开发默认配置**：

| 项 | 默认值 |
|---|---|
| MySQL | `localhost:3307`，账号 `root / root123` |
| Redis | `localhost:6379`，无密码 |
| JWT 密钥 | 开发默认值，生产通过 `MALL_JWT_SECRET` 环境变量覆盖 |

`docker-compose.yml` 中的 MySQL 密码与上面保持一致。**生产环境请务必修改所有默认密码与密钥。**
