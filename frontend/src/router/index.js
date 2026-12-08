import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '../stores/user'

/**
 * 路由表 + 全局守卫。
 *
 * 【和后端的对称】后端 WebConfig 里"哪些接口免登录"是白名单；
 * 这里"哪些页面免登录"也是白名单（whiteList）。
 * 【为什么前端有了守卫，后端还要拦截器？】—— 守卫只是"礼貌引导"（没登录跳登录页），
 * 用户可以在地址栏直接敲 URL、或用 curl 调接口绕过任何前端检查。
 * 真正的安全防线永远在后端 —— 前端守卫是体验优化，不是安全措施。
 */
const routes = [
  { path: '/login', component: () => import('../views/Login.vue'), meta: { guest: true } },
  { path: '/register', component: () => import('../views/Register.vue'), meta: { guest: true } },
  { path: '/', redirect: '/products' },
  { path: '/products', component: () => import('../views/ProductList.vue') },
  { path: '/spu/:id', component: () => import('../views/SpuDetail.vue') },
  { path: '/cart', component: () => import('../views/Cart.vue'), meta: { needLogin: true } },
  { path: '/orders', component: () => import('../views/Orders.vue'), meta: { needLogin: true } },
  { path: '/seckill/:id', component: () => import('../views/Seckill.vue') },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

// 全局前置守卫：每次跳转【之前】执行，return false 可拦截
router.beforeEach((to) => {
  const userStore = useUserStore()

  // 已登录还去登录页 → 送回首页（体验细节）
  if (to.meta.guest && userStore.isLogin) {
    return '/products'
  }

  // 需要登录的页面，没登录 → 踢去登录页，并记下"本来想去哪"，登录后送回去
  if (to.meta.needLogin && !userStore.isLogin) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
})

export default router
