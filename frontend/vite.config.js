import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    // 【开发代理：解决跨域】
    // 浏览器里页面在 localhost:5173，接口在 localhost:8080 —— 端口不同 = 跨域，浏览器拦响应。
    // 这里告诉 Vite：凡是 /api 开头的请求，别管，转发给 http://localhost:8080。
    // 于是浏览器眼里"接口和页面同源"，跨域问题在服务端之间悄悄解决。
    // 【为什么不用后端开 CORS？】也能用，但生产环境本来就是 Nginx 反代（Phase 7），
    // 开发代理 = 预演生产架构；且不用改后端一行代码。
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})
