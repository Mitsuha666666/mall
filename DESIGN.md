# mall-lite 轻量电商商城 — 项目设计文档

> 一个写进简历的全栈电商项目：Spring Boot + MyBatis-Plus + MySQL + Redis + Vue3 + Docker。
> 开发方式：跟着 Claude 一步步实现，每一步解释"写了什么、为什么这么写"。

---

## 1. 项目定位

| 项 | 内容 |
|---|---|
| 项目名 | mall-lite（轻量电商商城） |
| 目标 | **写进简历找工作**：功能完整、有技术亮点、能部署上线给面试官看 |
| 你已掌握 | Spring Boot、MyBatis、Vue、SQL、Docker 部署 |
| 本项目要补 | **Redis（零基础）**、MyBatis-Plus、JWT 鉴权、秒杀高并发方案、生产级部署 |
| 学习方式 | 先看用法（怎么写）→ 跑起来观察 → 再补原理 |

## 2. 技术栈 & 版本

| 层 | 技术 | 版本 | 说明 |
|---|---|---|---|
| 后端框架 | Spring Boot | 3.5.3 | 当前稳定版，Java 17 语法 |
| ORM | MyBatis-Plus | 3.5.7 | 你学的 MyBatis 的增强封装，减少样板代码 |
| 数据库 | MySQL | 8.0 | Docker 容器运行 |
| 缓存 | Redis | 7.x | Docker 容器运行，本项目的核心学习对象 |
| 认证 | JWT | — | 无状态登录，令牌存 Redis 可踢人 |
| 前端 | Vue3 + Element Plus + Pinia + Vite | — | 前后端分离 |
| 部署 | Docker Compose + Nginx | — | 一键编排：MySQL/Redis/后端/前端 |

## 3. 总体架构（单体分层）

前后端分离的**单体架构**。先做成单体——简历上"把单体做扎实"比"半吊子微服务"加分；
秒杀等高并发场景用 Redis 解决，不需要上微服务。

```
浏览器 (Vue3 SPA)
    │  HTTP + JSON（携带 JWT）
    ▼
Nginx（生产环境：托管前端静态文件 + 反向代理 /api → 后端）
    │
    ▼
Spring Boot 后端
┌─────────────────────────────────────────────┐
│ Controller 层   接收参数、返回统一 Result      │
│ Service 层      业务逻辑、事务边界            │
│ Mapper 层       MyBatis-Plus，只跟数据库说话   │
├─────────────────────────────────────────────┤
│ 通用设施：统一返回、全局异常、JWT 拦截器       │
└─────────────────────────────────────────────┘
    │                    │
    ▼                    ▼
  MySQL（持久化）      Redis（缓存/令牌/购物车/秒杀）
```

分层规矩（企业实际开发就是这么分的）：
- **Controller** 不写业务逻辑，只做参数校验和结果包装
- **Service** 写业务，事务加在这层
- **Mapper** 只写 SQL 相关，不写业务
- 依赖方向只能 Controller → Service → Mapper，不能反着来

## 4. 核心业务模块

| 模块 | 功能点 | 技术看点 |
|---|---|---|
| 用户 | 注册、登录、JWT 鉴权、收货地址 | 验证码存 Redis、密码 BCrypt 加密 |
| 商品 | 分类树、SPU/SKU、商品详情、分页搜索 | 商品详情 Redis 缓存、缓存三兄弟处理 |
| 购物车 | 加购、改数量、勾选、合计 | **Redis Hash** 结构实战 |
| 订单 | 下单、取消、订单状态机、订单快照 | 事务、防超卖、幂等设计 |
| 秒杀 | 秒杀活动、抢购 | **Redis 预扣库存 + 异步下单 + 防刷**（简历核心亮点） |
| 后台管理 | 商品/订单/活动管理 | 简单 CRUD + RBAC 留作进阶 |

### 数据库表清单（随开发逐步建）

```
user            用户表
address         收货地址（多对一 → user）
category        商品分类（树形结构）
spu             商品（SPU：如 iPhone15）
sku             商品规格（SKU：如 iPhone15 黑色 256G）
order           订单主表（含收货地址快照）
order_item      订单明细（商品快照：下单时的名称/价格/图片）
seckill_activity 秒杀活动（活动价、活动库存、起止时间）
```

ER 关系（文字版）：
```
user 1 ── n address
category 1 ── n spu（父分类 1 ── n 子分类）
spu 1 ── n sku
order 1 ── n order_item
seckill_activity n ── 1 sku
```

## 5. Redis 用法地图（本项目会用到的全部 Redis 场景）

> 这是给你预习的全景图：每个阶段碰到哪个，就深入学哪个。

| # | 场景 | 数据结构 | Key 设计示例 | 出现阶段 |
|---|---|---|---|---|
| 1 | 图形验证码 | String | `auth:captcha:{uuid}` → 验证码，TTL 5 分钟 | Phase 1 |
| 2 | 登录令牌 | String | `auth:token:{jwt}` → userId，TTL 2 小时 | Phase 1 |
| 3 | 商品详情缓存 | String(JSON) | `product:spu:{id}` → 商品 JSON，TTL 30 分钟 | Phase 2 |
| 4 | 购物车 | **Hash** | `cart:u:{userId}` → {skuId: 数量} | Phase 3 |
| 5 | 接口防刷/限流 | String(计数) | `rate:{userId}:{接口}` → 次数，TTL 1 分钟 | Phase 5 |
| 6 | 秒杀库存预扣 | String(原子减) | `seckill:stock:{activityId}` → 库存数 | Phase 5 |
| 7 | 防重复提交 | String(SET NX) | `lock:submit:{token}` | Phase 4/5 |

**Redis 一句话入门**（用之前先有个概念，细节边用边学）：
Redis 是一个**内存键值数据库**——所有数据都在内存里，读写速度是 MySQL 的百倍量级。
你给它一个 **key**（字符串），它帮你存一个 **value**（可以是字符串/哈希/列表等 5 种基本结构）。
它和 MySQL 的分工：**MySQL 存"不能丢的数据"，Redis 存"丢了也没关系但要求快的数据"**（缓存、令牌、购物车、计数器）。
还有一个杀手特性：**key 可以设置过期时间（TTL）**，到点自动消失——验证码、令牌这类"过一会就该失效"的数据就特别适合放它这。

## 6. 分阶段开发路线图

| 阶段 | 内容 | 学到什么 | 简历上怎么写 |
|---|---|---|---|
| **Phase 0** ✅ | 工程骨架 + Redis 初体验 | Docker Compose 编排、Redis 基本读写 | — |
| Phase 1 | 用户模块 | MyBatis-Plus、JWT、Redis 存验证码/令牌 | 用户认证鉴权模块 |
| Phase 2 | 商品模块 | 分页、缓存设计、缓存穿透/击穿/雪崩 | 商品详情缓存，QPS 提升明显 |
| Phase 3 | 购物车 | Redis Hash 结构、缓存与数据库一致性 | 基于 Redis Hash 的购物车 |
| Phase 4 | 订单与库存 | 事务、乐观锁防超卖、幂等 | 订单状态机、防超卖方案 |
| Phase 5 | 秒杀 | 原子操作、异步削峰、限流防刷 | **秒杀系统：Redis 预扣 + 异步下单，单机扛住 N 并发** |
| Phase 6 | Vue3 前端 | 全栈打通 | 前后端分离全栈开发 |
| Phase 7 | 部署上线 | Nginx、Docker 生产部署 | 项目部署至服务器，可在线演示 |

每个 Phase 的节奏（固定套路）：
1. **先跑**：Claude 写出最小可运行代码，逐段解释"为什么"
2. **再看**：你实际请求/查库/查 Redis，观察现象
3. **后改**：给你留 1~2 个小实验自己动手改
4. **最后**：口头复述这一段的"为什么"（费曼检验）

## 7. 部署架构（Phase 7）

```
docker compose up -d 一条命令启动全部：

┌─ nginx        :80   前端静态文件 + 反向代理
├─ mall-backend :8080 Spring Boot 后端（打好镜像）
├─ mall-mysql   :3306 MySQL 8
└─ mall-redis   :6379 Redis 7
```

## 8. 简历上这个项目怎么写（预告，Phase 7 时细化）

**项目名**：mall-lite 轻量电商商城（全栈）
**技术栈**：Spring Boot / MyBatis-Plus / MySQL / Redis / Vue3 / Docker / Nginx
**要点示例**（到时候按你实际做的数字来写）：
- 基于 Redis 实现商品详情缓存，配合缓存穿透/击穿/雪崩防护，热点接口响应从 ~50ms 降至 ~5ms
- 购物车基于 Redis Hash 实现，增删改查均为 O(1)，并设计了缓存与数据库的一致性策略
- 秒杀模块采用 Redis 原子预扣库存 + 异步下单削峰 + 接口限流防刷，有效防止超卖与恶意请求
- 订单模块使用数据库乐观锁防超卖，设计订单状态机与接口幂等方案
- Docker Compose 一键编排 MySQL/Redis/后端/前端，Nginx 反向代理部署上线
