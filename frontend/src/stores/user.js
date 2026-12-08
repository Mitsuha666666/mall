import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

/**
 * 用户状态（Pinia）。
 * 【为什么 token 要存两份：Pinia + localStorage？】
 *   Pinia 存内存：组件里读响应式状态很方便（登录后导航栏立刻变）。
 *   localStorage 存磁盘：刷新页面内存清零，还能从 localStorage 恢复登录态。
 *   各干各擅长的事：一个管"响应式"，一个管"持久化"。
 * 【为什么不只用 localStorage？】它不是响应式的 —— 登录后导航栏不会自动更新，
 *   得手动到处刷新视图，代码很快失控。
 */
export const useUserStore = defineStore('user', () => {
  const token = ref(localStorage.getItem('token') || '')
  const user = ref(JSON.parse(localStorage.getItem('user') || 'null'))

  // computed：任何组件都拿到一致的"是否登录"判断
  const isLogin = computed(() => !!token.value)

  function setLogin(loginToken, loginUser) {
    token.value = loginToken
    user.value = loginUser
    // 落盘：刷新后可恢复
    localStorage.setItem('token', loginToken)
    localStorage.setItem('user', JSON.stringify(loginUser))
  }

  function logout() {
    token.value = ''
    user.value = null
    localStorage.removeItem('token')
    localStorage.removeItem('user')
  }

  return { token, user, isLogin, setLogin, logout }
})
