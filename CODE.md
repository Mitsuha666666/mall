# mall-lite 代码详解

> 项目路线图见 [DESIGN.md](DESIGN.md)；本文档是**代码级拆解**——每个类干什么、关键代码段长什么样、为什么这么写。
> 建议读法：先看第 1 章全局地图建立骨架，再挑感兴趣的模块细读；附录的 Redis key 地图 / 接口清单可以当速查表。

---

## 目录

1. [全局地图](#1-全局地图)
2. [启动与配置](#2-启动与配置)
3. [公共基建 common/](#3-公共基建-common)
4. [认证链路：JwtUtil + AuthInterceptor + WebConfig](#4-认证链路)
5. [user 模块：注册 / 登录 / 验证码](#5-user-模块)
6. [product 模块：分类树 / 商品列表 / 详情缓存](#6-product-模块)
7. [cart 模块：纯 Redis 购物车](#7-cart-模块)
8. [order 模块：事务 + 乐观锁 + 快照 + 幂等](#8-order-模块)
9. [seckill 模块：四道闸门 + 异步削峰](#9-seckill-模块)
10. [前端 frontend/](#10-前端-frontend)
11. [部署：Dockerfile / nginx / compose](#11-部署)
12. [附录：Redis key 地图 · 表结构 · 接口清单 · 复用套路](#12-附录)

---

## 1. 全局地图

### 1.1 技术栈

| 层 | 选型 | 一句话理由 |
|---|---|---|
| 后端框架 | Spring Boot 3.5.3 | 内嵌 Tomcat，`java -jar` 直接跑 |
| ORM | MyBatis-Plus 3.5.7 | 单表 CRUD 白送，复杂 SQL 用注解/Wrapper |
| 数据库 | MySQL 8 | 事务 + 乐观锁，"不能丢的数据" |
| 缓存 | Redis 7 | 微秒级读写，"丢了也没关系但要快的数据" |
| 认证 | JWT (jjwt) + Redis | 无状态令牌 + 可注销 |
| 前端 | Vue3 + Vite + Pinia + Element Plus | 组合式 API + 状态管理 + 现成组件 |
| 部署 | Docker Compose + Nginx | 一键起全栈，Nginx 托管前端 + 反代后端 |

### 1.2 目录结构：按业务分模块，不按层分

```
backend/src/main/java/com/example/mall/
├── MallApplication.java        ← 启动类（@EnableScheduling 驱动秒杀消费者）
├── common/                     ← 全局基建（谁都用）
│   ├── Result.java             ← 统一返回格式
│   ├── BizException.java       ← 业务异常（带错误码）
│   ├── GlobalExceptionHandler  ← 全局异常兜底
│   └── UserContext.java        ← ThreadLocal 存当前登录用户
├── config/                     ← 装配
│   ├── WebConfig               ← 注册登录拦截器 + 白名单
│   ├── MybatisPlusConfig       ← 分页插件
│   └── RedisConfig             ← RedisTemplate JSON 序列化
├── auth/AuthInterceptor        ← 登录拦截器（收牌）
├── util/JwtUtil                ← JWT 造牌/验牌
├── user/     ┐
├── product/  │
├── cart/     ├─ 五个业务模块，每个都是同款四件套：
├── order/    │    controller/  ← 接口层：收参数、调 Service、包 Result
└── seckill/  ┘    service/     ← 业务层：所有逻辑都在这
                mapper/     ← 数据访问层：MyBatis-Plus BaseMapper
                entity/     ← 数据库表的映射（@Data）
                dto/        ← 接口出入参（Request/VO），和 entity 分开防泄字段
```

**为什么按业务分？** 按层分（controller 包放所有 controller）会把业务拆散——"改秒杀"要跨 4 个包找文件。按业务分模块后，改一个功能只动一个包，模块内聚、依赖清晰（seckill 依赖 order 的实体，但 order 不知道 seckill 的存在）。

**为什么 entity 和 dto 分开？** entity 对应数据库表，可能有 `password`、`role` 这类不该外泄的字段；dto 专门做接口出入参，只放想给前端的字段。`UserVO` 没有 password 字段，`BeanUtils.copyProperties` 拷贝时自然带不出去——用结构保证安全，不靠"记得手动删"。

### 1.3 一个请求的一生

以 `POST /api/cart/items`（加购）为例，把所有零件串起来：

```
Cart.vue 点"加入购物车"
  │
  ▼
api/http.js axios 请求拦截器          ← 自动带 "Authorization: Bearer xxx"
  │
  ▼
Vite proxy /api → localhost:8080     ← 开发环境的"反向代理"（生产换 Nginx）
  │
  ▼
AuthInterceptor.preHandle            ← ① 验 JWT 拿 userId
  │                                      ② 查 Redis 确认 token 没注销
  │                                      ③ UserContext.set(userId, token)
  ▼
CartController.add                   ← 收参数、调 Service、包 Result（不写业务）
  │
  ▼
CartService.add                      ← 用 UserContext.getUserId() 知道"你是谁"
  │
  ▼
Redis HINCRBY cart:u:{userId}        ← 真正干活
  │
  ▼
返回 Result.ok() → 前端响应拦截器     ← code!=0 统一弹错；40100 统一踢登录
  │
  ▼
AuthInterceptor.afterCompletion      ← UserContext.clear()（必须清！）
```

---

## 2. 启动与配置

### 2.1 MallApplication —— 程序入口

```java
@SpringBootApplication
@EnableScheduling   // 开启定时任务（秒杀队列消费者靠它驱动）
public class MallApplication { ... }
```

两个知识点：
- **启动类必须在最外层包** `com.example.mall`：Spring 默认只扫描启动类所在包及子包，放对了位置，`config`、`demo` 等子包才会被自动发现。
- **@EnableScheduling**：Phase 5 的 `SeckillOrderConsumer` 用 `@Scheduled` 每 2 秒消费秒杀队列，没有这个注解定时任务根本不会跑。

### 2.2 application.yml 逐段拆

```yaml
server:
  port: 8080

spring:
  datasource:
    url: jdbc:mysql://localhost:3307/mall?...   # 3307：Docker MySQL 映射到本机的端口
    username: root
    password: root123                            # 和 docker-compose.yml 的 MYSQL_ROOT_PASSWORD 一致
  data:
    redis:
      host: localhost
      port: 6379
      lettuce:
        pool: { max-active: 8, min-idle: 2, ... }   # 连接池：热连接复用，省握手开销

mybatis-plus:
  configuration:
    log-impl: StdOutImpl              # 控制台打印每条 SQL（学习阶段看清 MP 生成了什么）
    map-underscore-to-camel-case: true  # user_name 自动映射到 userName
  global-config:
    db-config:
      id-type: auto                   # 主键交给数据库自增

mall:                                 # 本项目自定义配置
  jwt:
    secret: mall-lite-2026-...        # HS256 要求 ≥32 字节；生产必须放环境变量，绝不进 git
    expire-seconds: 7200              # 登录有效期 2 小时（Redis 存 token 的 TTL 与它同步）
```

**配置优先级（高→低）：环境变量 > application.yml。** Spring Boot 的"松散绑定"让 `SPRING_DATASOURCE_URL` 环境变量自动覆盖 `spring.datasource.url`——Docker 容器里 compose 注入 `jdbc:mysql://mysql:3306/...`，本地开发不设环境变量就用 yml 里的 `localhost:3307`。**同一个 jar 镜像，配置跟着环境走，镜像不用重打。**

### 2.3 MybatisPlusConfig —— 分页插件

```java
PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.MYSQL);
pagination.setMaxLimit(100L);   // pageSize=99999 也只返回 100 条
```

**不装插件会怎样？** `selectPage` 变"假分页"：全表查出来在 JVM 内存里截取，数据量一大就 OOM，total 还是错的。装上后插件**改写 SQL**：自动拼 `LIMIT 0,10`，再发一条 `SELECT COUNT(*)` 算总数——这才叫真分页。

### 2.4 RedisConfig —— 序列化选择

```java
template.setKeySerializer(new StringRedisSerializer());          // key 肉眼可读
template.setValueSerializer(new GenericJackson2JsonRedisSerializer()); // value 是 JSON
```

Java 对象是内存二进制，Redis 只认字节流——存取都要"翻译"。默认 JDK 序列化存出来是 `\xac\xed\x00\x05...` 乱码，没法用 redis-cli 调试；JSON 序列化存出来是 `{"id":1,"name":"iPhone"}`，排查问题全靠它。

**两个模板的分工：**
- `StringRedisTemplate`（Spring 自带）：value 纯字符串——验证码、计数器、购物车、秒杀库存都用它（`INCR/DECR` 只对整数字符串生效，正好）。
- 本类的 `RedisTemplate<String,Object>`：value 是 Java 对象。

---

## 3. 公共基建 common/

### 3.1 Result —— 统一返回格式

```java
@Data
public class Result<T> {
    private int code;       // 0=成功；非 0=业务错误
    private String message;
    private T data;

    public static <T> Result<T> ok(T data) { ... }        // code=0
    public static <T> Result<T> fail(int code, String msg) { ... }
}
```

所有接口都返回 `{"code":0,"message":"ok","data":{...}}`，**连报错都统一**——前端一个响应拦截器就能处理所有结果。错误码约定：`0` 成功、`1` 通用业务失败、`40100` 未登录、`40001` 参数校验失败、`50000` 系统异常。

### 3.2 BizException —— 业务异常

```java
public class BizException extends RuntimeException {
    private final int code;   // 默认 1
}
```

**为什么不用 `RuntimeException("用户名已存在")`？** ①带错误码能转成 `Result.fail`；②意图明确——是业务规则拒绝，不是程序 bug；③区别对待——业务异常只记 warn，系统异常要打堆栈报警（见 3.3）。

### 3.3 GlobalExceptionHandler —— 异常统一出口

```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(BizException.class)                    // 业务异常 → warn 一行
    @ExceptionHandler(MethodArgumentNotValidException.class) // @Valid 没过 → 40001 + 字段错误
    @ExceptionHandler(Exception.class)                       // 兜底 → 50000 "系统繁忙"
}
```

`@RestControllerAdvice` = 所有 `@RestController` 的切面。三层处理对应三种态度：**预期内的失败**（业务异常）轻描淡写、**参数没填对**（校验异常）把字段错误拼给人看、**真 bug**（未知异常）给用户脱敏文案、给开发完整堆栈。Controller 里从此不用写 try-catch。

### 3.4 UserContext —— ThreadLocal 传递登录身份

```java
public class UserContext {
    private static final ThreadLocal<Long> USER_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> TOKEN = new ThreadLocal<>();
    // set / getUserId / getToken / clear
}
```

拦截器验完 token 知道"你是谁"，但 Controller/Service 不方便层层传参——放进 ThreadLocal（"线程私有的小抽屉"），谁要用谁取，天然隔离不用加锁。

**【面试高频坑】用完必须 `clear()`！** Tomcat 线程池复用线程，请求结束后线程回池里接下一个请求。不清理 = 下一个请求的线程还"记得"上一个用户的 userId = **串号事故**。所以 `AuthInterceptor.afterCompletion` 里无条件 `UserContext.clear()`。

> 同款坑在秒杀消费者里踩过：`@Scheduled` 定时任务线程没有请求上下文，ThreadLocal 是空的，`UserContext.getUserId()` 直接 NPE——userId 必须随消息带。

---

## 4. 认证链路

发牌（登录时造 token）→ 收牌（每次请求验 token）→ 注销（Redis 删 token）。

### 4.1 JwtUtil —— 造牌/验牌

**30 秒看懂 JWT**：登录成功后服务器发给客户端一个 `xxx.yyy.zzz`——头部(算法名)/载荷(userId、过期时间)各 base64 一段，签名一段。客户端可以自己看载荷（**所以绝不能放密码**），但改不动：改任何一段签名就对不上。服务器不用存 session，客户端每次带上它就是"证明我是我"。

```java
// 造牌：载荷里只放 userId（最小化原则）
Jwts.builder().subject(String.valueOf(userId))
    .expiration(...).signWith(key()).compact();

// 验牌：签名不对/被篡改/已过期 → jjwt 抛异常，调用方按"未登录"处理
Jwts.parser().verifyWith(key()).parseSignedClaims(token).getPayload().getSubject();
```

HS256 对称签名：造和验用同一把密钥，所以 `mall.jwt.secret` 绝不能泄露。注意 base64 不是加密——载荷是"可读不可改"，不是"不可读"。

### 4.2 AuthInterceptor —— 每个请求过安检

```java
public boolean preHandle(...) {
    String header = request.getHeader("Authorization");
    if (header != null && header.startsWith("Bearer ")) {
        String token = header.substring(7);
        Long userId = jwtUtil.parseUserId(token);                    // ① 验签拿 userId
        String alive = redis.opsForValue().get("auth:token:" + token); // ② 查 Redis
        if (alive != null && alive.equals(String.valueOf(userId))) {
            UserContext.set(userId, token);                          // ③ 交给业务层
            return true;
        }
    }
    // 未登录：HTTP 200 + 业务码 40100（前端只看 code）
    response.getWriter().write("{\"code\":40100,...}");
    return false;   // 不再进 Controller
}
```

**【为什么 JWT 有效还要查一次 Redis？】** JWT 无状态是双刃剑：签名对、没过期就一直有效——用户点"退出登录"、被管理员封号，token 本身收不回来。登录时在 Redis 存一份 `auth:token:{token}→userId`（TTL 和 JWT 同款 2 小时），每请求查一次：**Redis 里没有 = 已注销，拒之门外**。代价是每请求多一次 Redis GET（0.x 毫秒），换"可控的登录状态"，值得。

**安全细节**：解析失败一律返回同一句"未登录"，不细说原因（签名错/过期/格式错分开报会给探测者信息）。

### 4.3 WebConfig —— 谁过安检、谁免检

```java
registry.addInterceptor(authInterceptor)
    .addPathPatterns("/api/**")          // 所有业务接口默认要登录
    .excludePathPatterns(
        "/api/user/captcha", "/api/user/register", "/api/user/login",  // 还没登录就能调的
        "/api/category/**", "/api/spu/**",    // 逛商品免登录（和淘宝一样，加购/下单才强制）
        "/api/seckill/*"                      // ★ 单段匹配：/api/seckill/1 免检，
    );                                        //   但 /api/seckill/1/buy 是两段，仍要登录
```

`/api/seckill/*` 这个精确白名单是刻意设计：活动详情公开看，抢购必须登录（要知道你是谁才能限流、判一人一单）。

---

## 5. user 模块

接口清单（`UserController` 只做三件事：收参数、调 Service、包 Result）：

| 方法 | 路径 | 说明 | 登录 |
|---|---|---|---|
| GET | /api/user/captcha | 取图形验证码 | ✗ |
| POST | /api/user/register | 注册 | ✗ |
| POST | /api/user/login | 登录 | ✗ |
| GET | /api/user/me | 当前用户 | ✓ |
| POST | /api/user/logout | 退出登录 | ✓ |

### 5.1 验证码 —— 画图 + Redis TTL

```java
// ① 生成 4 位码（去掉易混淆的 0/O/1/I）+ BufferedImage 画图（干扰线+旋转字符）
// ② 图转 base64："data:image/png;base64,..." 给前端 <img src> 直接显示
// ③ 答案存 Redis，TTL 5 分钟：
redis.opsForValue().set("auth:captcha:" + captchaId, code, 5, TimeUnit.MINUTES);
```

**为什么答案放 Redis 不放 session？** 服务端可以多台部署，Redis 是共享的；TTL 自动过期，"5 分钟内有效、过后作废"一行代码都不用写。

**一次性使用**：校验时先 GET 再立刻 DELETE——防止同一个码反复用（截一次图就能无限登录）。

```java
private void checkCaptcha(String captchaId, String captchaCode) {
    String expected = redis.opsForValue().get(key);
    if (expected == null) throw new BizException("验证码已过期，请刷新");
    redis.delete(key);   // ★ 验证完立刻删
    if (!expected.equalsIgnoreCase(captchaCode)) throw new BizException("验证码错误");
}
```

### 5.2 注册 —— BCrypt 单向哈希

```java
Long count = userMapper.selectCount(
    new LambdaQueryWrapper<User>().eq(User::getUsername, req.getUsername()));  // 查重
if (count > 0) throw new BizException("用户名已存在");

user.setPassword(passwordEncoder.encode(req.getPassword()));  // BCrypt
userMapper.insert(user);   // 自增主键自动回填 user.getId()
```

- **LambdaQueryWrapper**：MyBatis-Plus 条件构造器，等价 `SELECT COUNT(*) FROM user WHERE username=?`。`User::getUsername` 方法引用能在编译期检查字段名，比字符串 `"username"` 安全。
- **BCrypt**：单向哈希，加密了就解不回明文（登录时把明文再算一遍来对比）；**同一密码每次加密结果都不同**（内含随机盐），彩虹表攻击无效。所以 `BCryptPasswordEncoder` 声明成单例没问题。

### 5.3 登录 —— 报错信息也是安全设计

```java
// ★ 用户名不存在 / 密码错，报同一句话："用户名或密码错误"
//   分开会泄露"这个用户名存不存在"，给撞库者提供信息
if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
    throw new BizException("用户名或密码错误");
}

String token = jwtUtil.createToken(user.getId());
// ★ token 双份：发给前端 + 存 Redis（TTL 与 JWT 一致）→ 支持注销/强制下线
redis.opsForValue().set("auth:token:" + token,
    String.valueOf(user.getId()), jwtUtil.getExpireSeconds(), TimeUnit.SECONDS);
```

### 5.4 me / logout

```java
public UserVO me() {
    User user = userMapper.selectById(UserContext.getUserId());  // 拦截器已放好，直接取
    return toVO(user);   // BeanUtils.copyProperties 拷贝，VO 没有 password 字段
}
public void logout() {
    redis.delete("auth:token:" + UserContext.getToken());  // 删掉 → 下次带着它来也过不了拦截器
}
```

---

## 6. product 模块

### 6.1 CategoryService —— 内存拼树 + 简版 Cache-Aside

**数据结构**：category 表是"邻接表"（`parentId` 指向父分类），查询时把扁平列表拼成树：

```java
// 1) 拉全表按 sort 排序（同级展示顺序定死，前端不用再排）
// 2) 归桶：parentId -> 该父分类下的所有子分类（一次 groupingBy）
Map<Long, List<Category>> byParent = all.stream()
    .collect(Collectors.groupingBy(Category::getParentId));
// 3) 从根（parentId=0 的桶）递归挂树
List<CategoryVO> tree = buildChildren(0L, byParent);
```

**为什么内存拼树不递归查库？** 递归查库 = 有几层发几条 SQL，还容易 N+1；全表拉回来内存分组，**永远只有 1 条 SQL**（分类表撑死几百行，全量拉毫无压力）。

**缓存**：整棵树一个 key `category:tree`，TTL 60 分钟（分类几乎不变，缓存久一点命中率高）。

**【为什么分类树不需要"三兄弟"防护？】**（这是"防护只给真正疼的地方上药"的好例子）
- 穿透：key 固定，没有"用户传的 id"，不存在"查不存在的东西"；
- 击穿：过期瞬间并发回源，最坏多查**一条**全表 SQL，本来就便宜；
- 雪崩：就一个 key，谈不上"集体过期"。

> 小知识点：`readValue(json, new TypeReference<List<CategoryVO>>(){})` ——泛型在 JVM 里是擦除的，`List.class` 会得到裸 List，要 `TypeReference` 帮忙保住泛型。

### 6.2 SpuService.page —— 分页 + 分类展开 + 防 N+1

三步走（`SpuService.java:61`）：

```java
// ---- ① 分页查 SPU ----
// 分类筛选：SPU 挂在叶子分类上，用户会点父分类 → 展开成"自己+子孙"id 集合 IN 查
List<Long> categoryIds = ...;  // categoryId + 一层 children（两级分类够用）
LambdaQueryWrapper<Spu> wrapper = new LambdaQueryWrapper<Spu>()
    .eq(Spu::getStatus, 1)                                       // 只查上架
    .in(categoryIds != null, Spu::getCategoryId, categoryIds)    // 条件为 null 不拼 SQL
    .like(keyword != null && !keyword.isBlank(), Spu::getName, keyword)
    .select(Spu::getId, Spu::getName, Spu::getSubtitle, Spu::getMainImage)  // 不查 detail 大字段
    .orderByDesc(Spu::getId);

// ---- ② 批量查起价（防 N+1 的标准姿势）----
// 错误写法：for (Spu s : records) 查 sku  → 10 条商品 11 条 SQL
// 正确写法：一条 IN 把 10 个 SPU 的 SKU 全查回，内存分组求最低价 → 2 条 SQL
List<Sku> skus = skuMapper.selectList(new LambdaQueryWrapper<Sku>()
    .in(Sku::getSpuId, spuIds).select(Sku::getSpuId, Sku::getPrice));
Map<Long, BigDecimal> minPriceMap = skus.stream().collect(groupingBy(Sku::getSpuId, ...));

// ---- ③ 实体转 VO ----
return spuPage.convert(spu -> { ... });
```

### 6.3 SpuService.detail —— 缓存三兄弟（全项目最浓缩的一段）

Cache-Aside（旁路缓存）+ 三种缓存病的药方全在一个方法里（`SpuService.java:141`）：

```
① 查缓存 ── 命中正常值 → 返回
          └ 命中空标记 {} → 【穿透药方】直接报"不存在"，不碰数据库
② 未命中 → 【击穿药方】setIfAbsent 抢互斥锁
          ├ 抢到 → ③ 回源重建
          └ 没抢到 → 睡 50ms 再查缓存（等持锁者写好）
③ 回源查库 → 查不到 → 写空标记（TTL 2 分钟）
            → 查到 → 写缓存（TTL 30min + 随机 0~10min【雪崩药方】）
```

| 病 | 症状 | 药方 | 代码 |
|---|---|---|---|
| **穿透** | 查不存在的 id，缓存永远不命中，每次打穿到库 | 查不到写空标记 `{}`，短 TTL 2 分钟（商品可能马上上架，缓太久新商品"隐身"） | `SpuService.java:184` |
| **击穿** | 热点 key 过期瞬间，大量并发同时回源 | `setIfAbsent` 互斥锁（`SET NX EX 10`）；锁带 TTL 防持锁者崩溃死等 | `SpuService.java:158` |
| **雪崩** | 大批 key 同时过期，同一秒集体回源 | TTL = 30min + 随机 0~10min 抖动，把过期时刻摊开 | `SpuService.java:212` |

几个细节：
- **互斥锁为什么朴素就有效？** `setIfAbsent` = `SET key value NX EX 10`，"key 不存在才设置成功"——Redis 单线程原子执行，天然只有一个线程抢到。
- **没抢到锁的线程**睡 50ms 再查缓存；等完还没有（持锁者太慢/挂了）就**直接查库兜底**，不能把用户饿死。
- **只有拿到锁的人才解锁**（`finally` 里判 `locked`），否则会把别人的锁删掉。
- **缓存 JSON 损坏**（反序列化失败）→ 删掉 + 报错，下次请求回源自愈。

### 6.4 SpuService.updateSkuPrice —— 缓存一致性："先写库，后删缓存"

```java
skuMapper.updateById(sku);                    // ① 先写库
redis.delete(SPU_CACHE_KEY + sku.getSpuId()); // ② 后删缓存（懒重建）
```

**为什么是删缓存不是更新缓存？** ①删了之后下次读用最新数据重建，懒加载简单可靠；②"更新缓存"要保证缓存和库完全一致，并发写可能被交错顺序搞反（A 改 50 B 改 60，写缓存顺序反了），删掉就没这问题。

**为什么是先写库后删缓存，不能反？** 先删缓存再写库：删完到写完之间来一个读请求，会把**旧值**重新填进缓存，库改完了缓存永远是旧的。先写库后删，最坏情况只是"删之前一瞬间有人读到旧值"，下次读就自愈。

**删失败怎么办？** ①TTL 兜底（最多错 30~40 分钟，所以 TTL 不能太长）；②进阶：删除失败重试 / 订阅 binlog 异步删。

### 6.5 SkuMapper.deductStock —— 乐观锁防超卖（面试直接背这条）

```java
@Update("UPDATE sku SET stock = stock - #{count} WHERE id = #{skuId} AND stock >= #{count}")
int deductStock(@Param("skuId") Long skuId, @Param("count") int count);
```

**为什么不先查再扣？** "查 stock=1 判断够"和"扣"是两条 SQL，中间有时间窗：A 查到 1、B 查到 1、都判断够、都扣 → **stock=-1 超卖**。把"判断"塞进 UPDATE 的 WHERE 里，MySQL 一条语句原子完成：够扣才扣，不够扣**影响行数 = 0**，什么都没发生。

**为什么叫乐观锁？** 悲观锁先 `SELECT ... FOR UPDATE` 锁行、别人排队（性能差）；乐观锁不加锁，乐观假设没人抢，扣完看影响行数"验货"——0 = 有人抢先/库存不足 = 本次失败回滚。（另一种写法是 version 字段 CAS，库存场景用 `stock>=?` 更直接。）

`restoreStock` 回补不用加条件——只会加不会减，不存在超卖问题。

---

## 7. cart 模块

### 7.1 设计：整个购物车存在 Redis 里

**【为什么购物车不落库？】**（面试常问的设计取舍）对照分工："MySQL 存不能丢的数据，Redis 存丢了也没关系但要求快的数据"。购物车丢了会怎样？用户重新加购即可，损失极小；但它读写频率极高、要求秒回——放 Redis Hash 换 O(1) 读写是行业普遍做法（下单时才持久化进订单表）。

**key 设计**（多用户靠 userId 隔离）：

```
cart:u:{userId}      → Hash: skuId -> 数量      （HGETALL 一眼看清买了啥）
cart:sel:u:{userId}  → Set:  勾选的 skuId        （勾选是"集合关系"，天然 Set）
```

### 7.2 写操作：同一辆车两种写法

```java
// 加购：HINCRBY 原子"取出-加N-放回"，两个请求同时 +1 不丢件（重复加购=累加，和淘宝一致）
redis.opsForHash().increment(cartKey(), skuId, count);
redis.opsForSet().add(selKey(), skuId);          // 默认勾选（SADD 幂等，重复加无副作用）

// 改量：HSET 覆盖写（语义是"设为 N"不是"加 N"，所以不用 HINCRBY）
redis.opsForHash().put(cartKey(), skuId, count); // count=0 时走 remove

// 删除：Hash 删数量 + Set 删勾选，两处一起清
redis.opsForHash().delete(cartKey(), skuId);
redis.opsForSet().remove(selKey(), skuId);

// 全选：把车里所有 skuId 一次 SADD；全不选：整个删掉勾选集合，最干净
```

### 7.3 list() —— Redis 拿"买了啥"，MySQL 拿"叫啥、多少钱"

```java
Map<Object, Object> cartMap = redis.opsForHash().entries(cartKey());  // HGETALL
Set<String> selectedSet = redis.opsForSet().members(selKey());        // SMEMBERS

// ★【踩坑记录】Redis Hash 的 field 取回一律是字符串（"4"）不是 Long（4）！
//   直接拿 Long 去 get() 会查不到返回 null —— 先规范化成 Map<Long,Integer>
Map<Long, Integer> countMap = ...;

// 防 N+1（老朋友）：2 条 SQL 批量查 sku + spu，绝不 for 循环查 10 次
List<Sku> skus = skuMapper.selectList(... .in(Sku::getId, skuIds));
Map<Long, Spu> spuMap = spuMapper.selectList(... .in(Spu::getId, spuIds))...

// 内存拼装算钱：BigDecimal 全程不用 double（钱）
item.setSubtotal(sku.getPrice().multiply(BigDecimal.valueOf(count)));
// 合计只算勾选的（未勾选 = 用户暂时不想买）
// 顺手清理"幽灵条目"：skuMap 里查不到的商品（已删除）直接从车里移除
```

**单价为什么实时查库不用缓存价？** 合计要算钱——改价后车里必须立刻是新价（缓存可能还没失效），这是"一致性课"的落点。

### 7.4 下单对接

```java
public Map<Long, Integer> getSelectedItems()   // 取勾选项 → OrderService 结算用
public void removeItems(Collection<Long> skuIds) // 下单成功后移出购物车
```

---

## 8. order 模块

全项目技术密度最高的一段。两张表：`orders`（订单主表）+ `order_item`（明细快照）。

### 8.1 OrderStatus —— 状态机

```
待支付(10) ──支付──→ 已支付(20) ──发货──→ 已发货(30) ──确认──→ 已完成(40)
    │
    └──取消──→ 已取消(50)                                    （终态：不能再变）
```

```java
public boolean canTransitionTo(OrderStatus target) {
    return switch (this) {
        case WAIT_PAY -> target == PAID || target == CANCELLED;
        case PAID -> target == SHIPPED;
        case SHIPPED -> target == DONE;
        case DONE, CANCELLED -> false;   // 终态哪也去不了
    };
}
```

**为什么需要状态机？** status 是个 TINYINT，代码里随便 set 迟早出灵异事件——已取消的订单被支付、没付款的订单被发货。状态机 = 把"谁能变成谁"写成明确的表，每次流转前问一句 `canTransitionTo`，非法路径直接拒绝（重复支付、已支付取消都是这么拦下来的）。

### 8.2 createOrder —— 五步逐段拆（`OrderService.java:59`）

整个方法 `@Transactional(rollbackFor = Exception.class)`：里面的 SQL 要么全成功，要么全回滚。

```java
@Transactional(rollbackFor = Exception.class)
public OrderVO createOrder(OrderCreateRequest req) {
    // ---- ① 幂等检查：Redis SETNX 抢"提交资格证" ----
    String submitKey = "lock:submit:" + userId + ":" + req.getSubmitToken();
    Boolean firstTime = redis.opsForValue().setIfAbsent(submitKey, "1", Duration.ofMinutes(10));
    if (Boolean.FALSE.equals(firstTime)) throw new BizException("请勿重复提交订单");
    try {
        return doCreate(userId, req);
    } catch (Exception e) {
        redis.delete(submitKey);   // ★ 失败退还资格证，否则 10 分钟内连重试都被当重复提交拦掉
        throw e;                   // （Redis 不受 MySQL 事务管辖，所以放 catch 里手动做）
    }
}
```

**submitToken 是哪来的？** 前端每次进下单页生成一个 `crypto.randomUUID()`（"发牌"），提交时带上；后端 SETNX（"收牌"）——同一个 token 第二次提交必被拦。**防重复点击**是它的主要使命。

```java
// ---- ② 结算购物车勾选项 ----
Map<Long, Integer> cartItems = cartService.getSelectedItems();
List<Sku> skus = skuMapper.selectList(... .in(Sku::getId, skuIds));   // 防 N+1
if (skus.size() != skuIds.size()) throw new BizException("部分商品已下架");

// ---- ③ 内存拼订单 + 明细（快照）----
for (Sku sku : skus) {
    OrderItem item = new OrderItem();
    item.setSpuName(spu.getName());          // ┐
    item.setSpecs(sku.getSpecs());           // │ 快照：把此刻的商品信息"拍照"存进明细
    item.setPrice(sku.getPrice());           // │ 改价后旧订单仍显示成交时的价（实测 99 vs 129）
    item.setSubtotal(...);                   // ┘
}

// ---- ④ 事务核心区：扣库存 → 插订单 → 插明细 ----
for (OrderItem item : items) {
    int affected = skuMapper.deductStock(item.getSkuId(), item.getCount());  // 乐观锁
    if (affected == 0) {
        throw new BizException("库存不足：...");  // 抛异常 = 全部回滚，
    }                                             // 前面扣掉的库存自动还回去
}
orderMapper.insert(order);    // 自增主键回填 order.id
for (OrderItem item : items) { item.setOrderId(order.getId()); orderItemMapper.insert(item); }

// ---- ⑤ 清购物车（放最后！）----
cartService.removeItems(skuIds);
```

**顺序全是讲究：**

| 顺序 | 为什么 |
|---|---|
| 先扣库存再插单 | 库存不够直接抛异常回滚，订单根本不会插进去 |
| 扣失败抛异常而不是手动回滚 | `@Transactional` 自动把前面扣掉的还回去——不用手写"扣了 3 个第 4 个失败把前 3 个还回去" |
| 清购物车放最后 | 它是 Redis 操作**不参与 MySQL 事务**；先清车再回滚，用户车就空了，损失不可接受 |
| 快照放 ③ 不放展示时 | 实时关联商品表的话，改价/改名后旧订单面目全非，客服对不了账 |

**订单号**：`yyyyMMddHHmmss + 6 位随机`。不用自增 id 当订单号——会暴露"今天接了多少单"（商业机密），分库分表后还会撞号。（分布式 ID 真正方案是雪花算法，学习阶段先用时间+随机。）

### 8.3 pay / cancel —— 状态流转统一出口

```java
private void transition(Order order, OrderStatus target) {
    OrderStatus current = OrderStatus.of(order.getStatus());
    if (!current.canTransitionTo(target)) {
        throw new BizException("订单状态不允许从[待支付]变到[已发货]");  // 状态机把关
    }
    order.setStatus(target.getCode());
    orderMapper.updateById(order);
}

public void cancel(String orderNo) {
    Order order = getOwnedOrder(orderNo);
    transition(order, OrderStatus.CANCELLED);   // 只有"待支付"能取消（已支付涉及退款）
    // 回补库存：把当时扣掉的还回去
    for (OrderItem item : items) skuMapper.restoreStock(item.getSkuId(), item.getCount());
}
```

### 8.4 getOwnedOrder —— 防水平越权（安全细节）

```java
private Order getOwnedOrder(String orderNo) {
    Order order = orderMapper.selectOne(... .eq(Order::getOrderNo, orderNo));
    if (order == null) throw new BizException("订单不存在");
    if (!order.getUserId().equals(UserContext.getUserId())) {
        // ★ 故意说"不存在"而不是"不是你的"：不给攻击者确认订单号存在的机会
        throw new BizException("订单不存在");
    }
    return order;
}
```

不校验归属 = 改个订单号就能看别人的订单（水平越权，CVE 级漏洞）。所以 detail / pay / cancel 全部走这个方法拿单。

---

## 9. seckill 模块

核心思想（面试直接背）：**能在 Redis 挡掉的请求，绝不让它走到 MySQL。**

### 9.1 SeckillService.detail —— 活动查询

```java
// 剩余库存读 Redis 不读 DB：秒杀中扣库存全发生在 Redis，DB 的 total_stock 不动，
// 读 DB 永远显示"还有 10 件"，Redis 里可能已抢光
private int getRemainStock(SeckillActivity act) {
    // setIfAbsent 初始化：首次访问把 DB 库存灌进 Redis，并发下只灌一次
    // （两个请求同时初始化把已扣掉的库存刷回 10 = 超卖！）
    Boolean first = redis.opsForValue().setIfAbsent(key, String.valueOf(act.getTotalStock()));
    ...
}
```

**活动状态不用 status 字段存"进行中"**：时间连续流动，定时任务每秒改 DB 状态是跟时间赛跑必有误差窗口；"用当前时间实时判断"永远准确（`computeStatus`），status 字段只留给管理员手动停用。

### 9.2 doSeckill —— 四道闸门 + 进队列（`SeckillService.java:120`）

一道比一道贵，能早挡就早挡：

```
① 限流（Redis INCR）        ← 最便宜，先挡恶意刷子（每用户每秒 5 次）
② 活动校验（1 次 DB 查询）    ← 挡"活动没开始/已结束"
③ 一人一单（Redis SETNX）    ← 挡重复抢购
④ 预扣库存（Redis DECR）     ← 最关键，只放 total_stock 个人过
⑤ 进队列（Redis LPUSH）      ← 抢到资格的排队等落库，削峰
```

**① 限流**：

```java
String rateKey = "rate:buy:" + userId + ":" + LocalDateTime.now().getSecond();
Long count = redis.opsForValue().increment(rateKey);   // INCR 原子，绝不会两个请求读到同值
if (count == 1) redis.expire(rateKey, 60s);            // 每秒一个独立计数器
if (count > RATE_LIMIT) throw new BizException("手速太快了");
```

**③ 一人一单**：

```java
Boolean firstBuy = redis.opsForValue().setIfAbsent(boughtKey, "1");  // 永久有效
// 为什么不过期？一场活动一人只允许中一次，过期了就又能抢 = 白设
```

**④ 预扣库存（和 Phase 4 乐观锁的对比是面试题）**：

```java
Long remain = redis.opsForValue().decrement(stockKey);   // DECR 原子减
if (remain < 0) {
    redis.opsForValue().increment(stockKey);   // ★ 扣成负数要加回去，否则库存凭空少
    redis.delete(boughtKey);                   // ★ 退还资格证
    throw new BizException("手慢了，已被抢光");
}
```

**【为什么秒杀用 DECR，普通下单用 `UPDATE...WHERE stock>=1`？】** 秒杀瓶颈是"每秒几万请求 vs MySQL 每秒几千写入"。Redis DECR 微秒级、MySQL UPDATE 毫秒级，差 100 倍以上——秒杀必须把"判断够不够"搬到 Redis。**为什么 DECR 是原子的？** Redis 单线程执行命令，DECR 就一条命令，10000 个请求排队减，结果一定是精确的。

**⑤ 进队列（异步削峰）**：

```java
String msg = userId + ":" + System.currentTimeMillis();  // 谁 + 什么时刻抢到的
redis.opsForList().leftPush("seckill:queue:" + activityId, msg);  // LPUSH 左进
// 立刻返回"抢到了"，落库交给后台 —— 100 人抢到 ≠ 100 个请求同时砸 MySQL
```

**【Redis List 为什么能当队列？】** LPUSH 左进 RPOP 右出 = 先进先出，两个都是 O(1) 原子操作，谁先 LPUSH 谁先被 RPOP，绝不错序。

### 9.3 SeckillOrderConsumer —— 削峰的下半场

```java
@Scheduled(fixedDelay = 2000)   // 上一批跑完再等 2s，不会叠加执行
public void consume() {
    // 用 DB 的活动列表反推"该消费哪些队列"——
    // 【KEYS/SCAN 扫 Redis 是大忌】（阻塞单线程）
    for (SeckillActivity act : activityMapper.selectList(null)) consumeQueue(act);
}

private void consumeQueue(SeckillActivity act) {
    for (int i = 0; i < BATCH_SIZE; i++) {          // 一批 20 条：批太大砸 MySQL 太重，太小消费不过来
        String msg = redis.opsForList().rightPop(queueKey);   // RPOP（和 LPUSH 配对 FIFO）
        if (msg == null) return;
        try {
            createSeckillOrder(act, msg);
        } catch (Exception e) {
            // 落库失败 → 死信队列：不塞回原队列（会失败无限循环堵死管道），
            // 认输但留证据 —— 宁可少一张单，不可卡死整条管道
            redis.opsForList().leftPush("seckill:queue:dead", act.getId() + ":" + msg);
        }
    }
}
```

**【为什么用定时任务不用 MQ？】** 生产上这层是 RabbitMQ/Kafka（可靠、能横向扩消费者）。学习项目用 Redis List + @Scheduled 模拟同样的"生产者-消费者"模型：核心思想一致——**把"接单"和"落库"解耦，两端各按各的速度跑**。简历可写"基于 Redis List 的轻量级消息队列实现异步削峰"。

**落库 `createSeckillOrder` 的三个细节**：
- **userId 从消息里解**（`msg.split(":")`）：定时任务线程没有 UserContext，`UserContext.getUserId()` 会 NPE（经典坑）；
- **成交价 = 活动秒杀价快照**，不是 `sku.price`——活动结束这张单依然显示秒杀价；
- **收货信息"待填写"占位**：秒杀是"先抢后填"，抢购接口只抢资格不带地址（也正因如此踩过 `receiver_name NOT NULL` 的坑，消息进死信，修完重放补单成功——事故即教材）。

**消息可靠性点到为止**：RPOP 取出后消息就没了，落库前进程崩了这条会丢。生产方案：RPOPLPUSH 到"处理中队列"，落库成功才 LREM（ack 机制），或直接用 MQ 手动 ack。

---

## 10. 前端 frontend/

```
frontend/src/
├── main.js              ← 挂载 Vue/Router/Pinia/ElementPlus
├── App.vue              ← 顶部导航（登录状态联动）
├── api/
│   ├── http.js          ← axios 实例 + 两个拦截器（核心）
│   └── user/product/cart/order/seckill.js   ← 五个接口模块（路径逐条核对过 Controller）
├── stores/user.js       ← Pinia：token 双存（内存+localStorage）
├── router/index.js      ← 路由表 + 全局守卫
└── views/               ← Login / Register / ProductList / SpuDetail / Cart / Orders / Seckill
```

### 10.1 http.js —— 和后端拦截器"对称"

```js
// 请求拦截器：把 token 带上（后端收牌，前端发牌 —— 合起来是完整的 JWT 鉴权链路）
config.headers.Authorization = 'Bearer ' + localStorage.getItem('token')

// 响应拦截器：统一处理两种失败（没有它，20 个接口要写 20 遍 if）
if (data.code === 0) return data          // 成功：调用方直接拿业务数据
if (data.code === 40100) {                // 未登录：清登录态 → 踢回登录页
  localStorage.removeItem('token'); router.push('/login')
}
ElMessage.error(data.message)             // 业务错：弹一次窗
return Promise.reject(...)                // 抛异常终止调用方后续代码
```

网络层错误（后端没起、超时）和业务错误分开处理。

### 10.2 stores/user.js —— token 为什么存两份

Pinia 存内存（**响应式**——登录后导航栏立刻变）+ localStorage 存磁盘（**持久化**——刷新页面还能恢复）。只用 localStorage 的话它不是响应式的，登录后视图不更新，代码很快失控。

### 10.3 router/index.js —— 守卫是体验，后端才是防线

```js
router.beforeEach((to) => {
  if (to.meta.guest && userStore.isLogin) return '/products'          // 已登录别回登录页
  if (to.meta.needLogin && !userStore.isLogin) {
    return { path: '/login', query: { redirect: to.fullPath } }      // 记下"本来想去哪"
  }
})
```

**【为什么前端有守卫后端还要拦截器？】** 守卫只是礼貌引导——用户可以在地址栏直接敲 URL、用 curl 绕过任何前端检查。**前端守卫是体验优化（防君子），后端拦截器才是安全防线（防小人）。**

### 10.4 其他关键设计

- **Vite proxy** `'/api' → 'http://localhost:8080'`：解决开发环境跨域，同时**预演生产 Nginx 反代**（生产也是同源 /api，代码零改动）。
- **下单幂等**：`submitToken = crypto.randomUUID()` 每次进下单页生成。
- **秒杀倒计时**：`setInterval` + `onUnmounted` 清理（不清理会内存泄漏）。
- **Element Plus 坑**：分类树 `@node-click` 回调第一个参数是**节点数据对象**不是 id，要 `data.id`。

---

## 11. 部署

### 11.1 backend/Dockerfile —— 多阶段构建（减肥故事）

```
阶段 1（builder）：maven:3.9-amazoncorretto-17    ← 造 jar（JDK+Maven+依赖 ~800MB）
    COPY pom.xml . && RUN mvn dependency:go-offline   ← ★ 分层缓存：依赖单独成层
    COPY src ./src && RUN mvn package -DskipTests       ← 改业务代码只重编源码（十几秒）
阶段 2（运行）：amazoncorretto:17-alpine              ← 只带 jar（~150MB）
    RUN apk add fontconfig ttf-dejavu                  ← 验证码画字要系统字体！
    COPY --from=builder /build/target/*.jar app.jar
    ENTRYPOINT ["java", "-jar", "app.jar"]             ← exec 形式：java 是 PID 1，
                                                         docker stop 能优雅停机
```

**为什么分两阶段？** 打包需要整个 Maven（800MB），运行只要 JRE+jar（250MB）——多阶段只把造好的 jar "拿走"，编译工具链全丢在第一阶段，最终镜像 533MB。

**分层缓存为什么强调 COPY 顺序？** Docker 每条指令一层，某层没变直接用缓存。"先 pom 后 src"让依赖层永远命中缓存；顺序反了，改一行代码就重下全部依赖，每次慢几分钟。

**Fontconfig 的教训**：Java2D 画验证码要系统字体，alpine 零字体直接抛 "Fontconfig head is null"——本地开发机的隐式依赖被容器化逼成显式声明（alpine 没 curl 用 wget 探活同理）。

### 11.2 frontend/Dockerfile + nginx.conf

前端 Dockerfile：`node:24-alpine` 构建（npm run build）→ `nginx:1.27-alpine` 托管 dist（75.6MB）。

nginx.conf 一份配置干两件事：

```nginx
# ① 静态文件 + SPA 刷新 404 的救命稻草（面试常考）
location / {
    try_files $uri $uri/ /index.html;   # 找不到真实文件就退回 index.html，
}                                       # 让 Vue Router 接管 /cart 这种前端路由

# ② 反向代理（跨域问题在服务器之间消失）
location /api/ {
    proxy_pass http://mall-backend:8080;          # compose 网络里的服务名
    proxy_set_header X-Real-IP $remote_addr;     # 透传真实 IP（限流/日志/风控靠它）
}

# 静态文件长缓存：带哈希指纹的 js/css 文件名每次发版都变，放心缓存 1 年
location ~* \.(js|css|png|...)$ { expires 1y; add_header Cache-Control "public, immutable"; }
```

### 11.3 docker-compose.yml —— 一键全栈

```
mysql(3307:3306) ──healthcheck──┐
redis(6379)     ──healthcheck──┼→ backend(8080) ──healthcheck──→ nginx(80:80)  ← 对外唯一入口
```

关键设计：

| 设计 | 为什么 |
|---|---|
| `3307:3306` | 本机 3306 被本地 MySQL 服务占了，两个 MySQL 井水不犯河水 |
| 服务名互连（`mysql:3306`、`mall-backend:8080`） | 同 compose 网络内 DNS 自动解析；容器里的 localhost 是"我自己" |
| `SPRING_DATASOURCE_URL` 环境变量 | 松散绑定覆盖 yml，同一个镜像开发连 localhost、容器连服务名 |
| `depends_on: condition: service_healthy` | 等 MySQL 探活通过再启后端（不然启动即连库失败） |
| 后端 healthcheck 用 **wget** | alpine 没 curl，busybox 自带 wget |
| 命名数据卷 `mall-mysql-data` | 容器删了数据也不丢；`down -v` 才清空 |
| `./sql:/docker-entrypoint-initdb.d` | 首次启动自动建表（**只跑一次**，改了 SQL 要 down -v 或手动执行） |

---

## 12. 附录

### A. Redis key 全地图

| key | 类型 | 存什么 | TTL | 所属 |
|---|---|---|---|---|
| `auth:captcha:{captchaId}` | String | 验证码答案 | 5 分钟 | user |
| `auth:token:{token}` | String | userId | 2 小时（JWT 同款） | user |
| `category:tree` | String | 分类树 JSON | 60 分钟 | product |
| `product:spu:{id}` | String | 商品详情 JSON / 空标记 `{}` | 30+0~10 分钟 / 2 分钟 | product |
| `lock:product:spu:{id}` | String | 互斥锁 | 10 秒 | product |
| `cart:u:{userId}` | Hash | skuId → 数量 | 无 | cart |
| `cart:sel:u:{userId}` | Set | 勾选的 skuId | 无 | cart |
| `lock:submit:{userId}:{submitToken}` | String | 下单幂等资格证 | 10 分钟 | order |
| `seckill:stock:{actId}` | String | 剩余库存（整数字符串） | 无 | seckill |
| `seckill:bought:{actId}:{userId}` | String | 一人一单资格证 | 永久 | seckill |
| `rate:buy:{userId}:{秒}` | String | 限流计数 | 60 秒 | seckill |
| `seckill:queue:{actId}` | List | `userId:时间戳` | 无 | seckill |
| `seckill:queue:dead` | List | 落库失败的消息 | 无 | seckill |

### B. MySQL 表一览

| 表 | 关键字段 | 说明 |
|---|---|---|
| `user` | username, password(BCrypt), nickname, role, status | 测试用户 alice/bobby |
| `category` | parent_id, name, level, sort | 两级分类（邻接表） |
| `spu` | category_id, name, subtitle, main_image, detail(TEXT), status | 商品（标准化产品单元） |
| `sku` | spu_id, specs, price(DECIMAL), stock, status | 规格（库存扣减在这） |
| `orders` | order_no, user_id, status, total_amount, receiver_* | 订单主表 |
| `order_item` | order_id, sku_id, spu_id, spu_name, specs, price, count, subtotal | 明细（**快照**） |
| `seckill_activity` | spu_id, sku_id, title, seckill_price, total_stock, start/end_time, status | 秒杀活动 |

### C. 接口清单

| 方法 | 路径 | 说明 | 登录 |
|---|---|---|---|
| GET | /api/user/captcha | 图形验证码 | ✗ |
| POST | /api/user/register | 注册 | ✗ |
| POST | /api/user/login | 登录（字段 captchaId/captchaCode） | ✗ |
| GET | /api/user/me | 当前用户 | ✓ |
| POST | /api/user/logout | 退出（删 Redis token） | ✓ |
| GET | /api/category/tree | 分类树（缓存 60min） | ✗ |
| GET | /api/spu/page | 商品分页（pageNum/pageSize/categoryId/keyword） | ✗ |
| GET | /api/spu/{id} | 详情（缓存三兄弟） | ✗ |
| PUT | /api/spu/sku/{skuId}/price?price=xx | 改价（先写库后删缓存） | 见下注 |
| POST | /api/cart/items | 加购（同 sku 累加） | ✓ |
| PUT | /api/cart/items | 改数量（count=0 移出） | ✓ |
| DELETE | /api/cart/items/{skuId} | 删商品 | ✓ |
| PUT | /api/cart/select/{skuId}?selected= | 勾选/取消 | ✓ |
| PUT | /api/cart/select-all?selected= | 全选/全不选 | ✓ |
| GET | /api/cart | 购物车列表（含合计） | ✓ |
| POST | /api/order | 下单（body 带 submitToken） | ✓ |
| POST | /api/order/{no}/pay | 模拟支付 | ✓ |
| POST | /api/order/{no}/cancel | 取消（回补库存） | ✓ |
| GET | /api/order/{no} | 订单详情（归属校验） | ✓ |
| GET | /api/order | 我的订单 | ✓ |
| GET | /api/seckill/{actId} | 秒杀活动详情 | ✗ |
| POST | /api/seckill/{actId}/buy | 抢购 | ✓ |

> **注（已知瑕疵，改进点）**：改价接口 `/api/spu/**` 在 WebConfig 白名单里，实际**不经过登录拦截**——Controller 注释写"需登录"与白名单矛盾。正式做法是挪到 `/api/admin/**` 或收窄白名单模式。这类"注释与配置打架"的发现本身就是很好的代码审查素材。

### D. 贯穿全项目的三个复用套路

| 套路 | 出现处 | 一句话 |
|---|---|---|
| **SETNX 发牌-收牌** | 验证码（前端带 captchaId）、下单 submitToken、一人一单、秒杀库存初始化 | "key 不存在才写入 = 只放第一个过"；失败要退还（DEL） |
| **批量查防 N+1** | 商品列表、购物车列表、下单、秒杀落库 | 循环单查 → 一条 `IN` + 内存分组 |
| **快照** | 普通订单快照库价/名称/规格/图，秒杀订单快照秒杀价 | 成交那一刻的信息冻结进明细 |

### E. 高频面试点索引（在本文档的位置）

| 面试点 | 章节 |
|---|---|
| JWT vs Session、为什么查 Redis | §4 |
| ThreadLocal 串号坑 | §3.4 |
| BCrypt / 撞库防护（统一报错） | §5.2 / §5.3 |
| 缓存三兄弟（穿透/击穿/雪崩） | §6.3 |
| 先写库后删缓存 | §6.4 |
| 乐观锁防超卖（条件更新） | §6.5 |
| N+1 | §6.2 / §7.3 |
| 购物车为什么放 Redis、Hash 选型 | §7 |
| 事务 + 回滚 + 清车顺序 | §8.2 |
| 状态机 | §8.1 |
| 幂等（submitToken） | §8.2 |
| 水平越权防护 | §8.4 |
| Redis 预扣 vs 乐观锁、DECR 原子性 | §9.2 |
| 异步削峰 / 消息队列 / 死信 | §9.2 / §9.3 |
| 限流 | §9.2 |
| 跨域与代理 | §10.4 |
| SPA 刷新 404 / try_files | §11.2 |
| 多阶段构建 / 分层缓存 | §11.1 |
| 一致性：先抢后填、宁可少卖不可超卖 | §9.3 |
