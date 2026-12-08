# ============================================================
# 前端 Dockerfile —— 也是多阶段构建，套路和后端一样：
#   阶段 1（builder）：Node 环境跑 npm run build，产出静态文件
#   阶段 2（runtime）：Nginx 只拿静态文件对外服务
# 【为什么前端也要 Docker？】—— 保证"构建用的 Node 版本"处处一致，
# 且最终镜像里没有 Node/npm/源码，只有 html/css/js（几 MB 的 Nginx + 静态文件）。
# ============================================================

# ---------- 阶段 1：构建（造静态文件）----------
FROM node:24-alpine AS builder

WORKDIR /build

# 【同样是分层缓存套路】先 COPY 包管理文件 → 装依赖（慢层，很少变），
# 再 COPY 源码 → 构建（快层，天天变）。改一行 Vue 代码不用重装 node_modules。
COPY package.json package-lock.json ./
RUN npm ci

COPY . .
# npm run build → 产出到 dist/：html + 压缩混淆后的 js/css + 图片
RUN npm run build

# ---------- 阶段 2：运行（Nginx 托管）----------
FROM nginx:1.27-alpine

# 用我们的配置顶掉 Nginx 默认配置（默认配置只演示欢迎页）
COPY nginx.conf /etc/nginx/conf.d/default.conf

# 从 builder 阶段拿走 dist/ 的全部内容，放到 Nginx 的网站根目录
# 【为什么不带 dist/ 目录本身？】COPY --from=builder /build/dist/. 是"展开复制"，
# 把内容铺进 /usr/share/nginx/html，Nginx 直接当网站根目录用。
COPY --from=builder /build/dist/. /usr/share/nginx/html

EXPOSE 80
