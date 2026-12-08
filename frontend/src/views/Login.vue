<script setup>
import { ref, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getCaptcha, login } from '../api/user'
import { useUserStore } from '../stores/user'

/**
 * 登录页。
 * 【验证码的链路】再走一遍，这次从浏览器视角：
 *   前端 GET /user/captcha → 后端生成 4 字母答案存 Redis（auth:captcha:{id}，TTL 5 分钟）
 *                          → 返回 {captchaId, imageBase64}
 *   前端把 base64 直接塞进 <img :src>，用户看到图
 *   登录时把 captchaId + 用户输入一起传，后端拿 Redis 里的答案比对
 * 【为什么答案在 Redis 不在 session？】—— 图片本身不含答案（不然 F12 看源码就破了），
 * 答案在服务端；又因为后端是无状态 JWT 架构（不建 session），所以用 Redis 存。
 */
const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const form = ref({ username: '', password: '', captchaCode: '' })
const captchaId = ref('')
const captchaImg = ref('')
const loading = ref(false)

// 加载验证码：每次进页面/点换一张，都是一次新请求（旧的等 Redis TTL 自然过期）
async function loadCaptcha() {
  const res = await getCaptcha()
  captchaId.value = res.data.captchaId
  captchaImg.value = res.data.imageBase64
  form.value.captchaCode = ''   // 换图后清空输入，防止对着新图用旧答案
}

onMounted(loadCaptcha)

async function doLogin() {
  if (!form.value.username || !form.value.password || !form.value.captchaCode) {
    ElMessage.warning('请填写完整')
    return
  }
  loading.value = true
  try {
    // 字段名是后端 LoginRequest 的约定：captchaId/captchaCode（不是 code，联调踩过的坑）
    const res = await login({ ...form.value, captchaId: captchaId.value })
    userStore.setLogin(res.data.token, res.data.user)
    ElMessage.success('登录成功')
    // 如果当初是被守卫踢来的（带 redirect 参数），登录后送回原目的地
    router.push(route.query.redirect || '/products')
  } catch {
    // 拦截器已经弹过错误提示了；验证码错了要换一张（后端一次性消费）
    loadCaptcha()
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <h2 style="text-align:center; margin-bottom: 24px;">登录 mall-lite</h2>
      <el-form :model="form" @submit.prevent="doLogin">
        <el-form-item>
          <el-input v-model="form.username" placeholder="用户名（试试 alice）" size="large" />
        </el-form-item>
        <el-form-item>
          <el-input v-model="form.password" type="password" placeholder="密码（secret123）" size="large" show-password />
        </el-form-item>
        <el-form-item>
          <div class="captcha-row">
            <el-input v-model="form.captchaCode" placeholder="验证码" size="large" />
            <!-- base64 图直接当 src；点击换一张 -->
            <img :src="captchaImg" class="captcha-img" @click="loadCaptcha" title="看不清？点击换一张" />
          </div>
        </el-form-item>
        <el-button type="primary" size="large" style="width:100%" :loading="loading" native-type="submit">
          登 录
        </el-button>
      </el-form>
      <div class="auth-footer">
        还没有账号？<router-link to="/register">立即注册</router-link>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.auth-page { display: flex; justify-content: center; padding-top: 60px; }
.auth-card { width: 400px; }
.captcha-row { display: flex; gap: 12px; width: 100%; }
.captcha-img { height: 40px; cursor: pointer; border: 1px solid var(--el-border-color); border-radius: 4px; }
.auth-footer { text-align: center; margin-top: 16px; color: var(--el-text-color-secondary); }
</style>
