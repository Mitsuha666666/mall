<script setup>
import { useUserStore } from './stores/user'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'

/**
 * App.vue —— 整站骨架：顶部导航 + 路由出口（<router-view/>）。
 * 页面切换时导航栏不动、只换中间的内容区 —— 这就是"单页应用"的体感。
 */
const userStore = useUserStore()
const router = useRouter()

function logout() {
  userStore.logout()
  ElMessage.success('已退出登录')
  router.push('/login')
}
</script>

<template>
  <el-container>
    <el-header class="nav">
      <div class="nav-left">
        <router-link to="/products" class="logo">🛒 mall-lite</router-link>
        <router-link to="/products" class="nav-link">商品</router-link>
        <router-link to="/seckill/1" class="nav-link seckill-link">⚡ 秒杀</router-link>
        <router-link v-if="userStore.isLogin" to="/cart" class="nav-link">购物车</router-link>
        <router-link v-if="userStore.isLogin" to="/orders" class="nav-link">我的订单</router-link>
      </div>
      <div class="nav-right">
        <!-- 模板里直接用 store 的响应式状态：登录后这里自动变，不用手动刷新 -->
        <template v-if="userStore.isLogin">
          <span class="username">{{ userStore.user?.nickname || userStore.user?.username }}</span>
          <el-button text @click="logout">退出</el-button>
        </template>
        <template v-else>
          <router-link to="/login" class="nav-link">登录</router-link>
          <router-link to="/register" class="nav-link">注册</router-link>
        </template>
      </div>
    </el-header>
    <el-main>
      <!-- 路由出口：URL 匹配到哪个组件，这里就渲染哪个 -->
      <router-view />
    </el-main>
  </el-container>
</template>

<style scoped>
.nav {
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid var(--el-border-color-light);
  background: #fff;
}
.nav-left { display: flex; align-items: center; gap: 24px; }
.nav-right { display: flex; align-items: center; gap: 12px; }
.logo { font-size: 20px; font-weight: bold; color: var(--el-color-primary); text-decoration: none; }
.nav-link { text-decoration: none; color: var(--el-text-color-regular); }
.nav-link.router-link-active { color: var(--el-color-primary); font-weight: bold; }
.seckill-link { color: var(--el-color-danger); }
.username { color: var(--el-text-color-primary); }
</style>
