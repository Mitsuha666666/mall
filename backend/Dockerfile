# ============================================================
# 后端 Dockerfile —— 多阶段构建（multi-stage build）
#
# 【为什么分两个阶段？】—— 一个"减肥"的故事：
#   打 Java 包需要 JDK + Maven + 全部依赖（约 800MB），
#   但【运行】只需要 JRE + 一个 jar（约 250MB）。
#   如果单阶段：最终镜像带着整个 Maven 和源码，肥 3 倍，拉取慢、占磁盘。
#   多阶段：第一阶段（builder）负责"造"，第二阶段只把造好的 jar "拿走"，
#   编译工具链全部丢弃在第一阶段 —— 最终镜像只剩运行所需。
# ============================================================

# ---------- 阶段 1：构建（造 jar）----------
# maven:3.9-amazoncorretto-17：Maven 3.9 + JDK 17（corretto = 亚马逊维护的 OpenJDK 发行版）
# 【为什么不用 maven:3.9-eclipse-temurin-17？】功能一样，纯粹是镜像源的现实原因：
#   国内镜像源上 temurin 系的大文件下不动，corretto 系畅通 —— 选基础镜像也要看"拉得到拉不到"。
# 【为什么不本地 mvn package 再 COPY 进去？】—— 那要求构建机装 Maven 且版本一致，
# "一条命令在任何机器构建"就破功了。构建工具也进镜像，环境才算打包带走。
FROM maven:3.9-amazoncorretto-17 AS builder

WORKDIR /build

# 【分层缓存：先 COPY pom.xml，再 COPY src】—— 极重要的构建加速技巧：
#   Docker 每条指令是一层，某层没变就直接用缓存。
#   依赖下载是最慢的一步（几分钟），把"复制 pom + 下载依赖"放前面单独成层，
#   以后改业务代码（src/）时这层不变 → 依赖层直接命中缓存，只重编源码（十几秒）。
#   顺序反了（COPY . . 先）→ 改一行代码就重下全部依赖，每次构建慢几分钟。
COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
# -DskipTests：镜像构建时跳过测试（测试在 CI 流水线里跑，镜像构建只管产出）
RUN mvn package -DskipTests -B

# ---------- 阶段 2：运行（只带 jar）----------
# amazoncorretto:17-alpine：JDK 17 的 alpine 版，体小（~150MB）
FROM amazoncorretto:17-alpine

# 【验证码的字体依赖：开发机永远踩不到的坑】
# 验证码用 Java2D 在内存图片上画字，画字要找系统字体；
# alpine 精简镜像里没有任何字体 → 运行时抛 "Fontconfig head is null"。
# 装 fontconfig（字体配置）+ ttf-dejavu（一套开源字体）解决。
# 这就是容器化部署的价值之一：把"我机器上有"的隐式依赖变成显式声明。
RUN apk add --no-cache fontconfig ttf-dejavu

WORKDIR /app

# 从 builder 阶段把 jar "拿过来" —— 其他什么都不带
# target/*.jar：spring-boot 打出的可执行 jar（内嵌 Tomcat，java -jar 直接跑）
COPY --from=builder /build/target/*.jar app.jar

# 【为什么 EXPOSE 不是开端口？】—— 纯文档声明"本应用监听 8080"，
# 真正的端口通不通由 compose 的网络决定。写上是给人和工具看的。
EXPOSE 8080

# 【为什么用 exec 形式（JSON 数组）？】—— 这样 java 进程是 1 号进程（PID 1），
# 能正确接收 docker stop 的 SIGTERM 信号优雅停机。
# 用 shell 形式（CMD java -jar app.jar）的话 sh 是 1 号进程，信号传不到 java，
# 停容器只能暴力 kill，正在处理的请求直接断。
ENTRYPOINT ["java", "-jar", "app.jar"]
