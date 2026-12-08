<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getCaptcha, register } from '../api/user'

/** 注册页：和登录同一个验证码套路，成功后送回登录页。 */
const router = useRouter()

const form = ref({ username: '', password: '', nickname: '', captchaCode: '' })
const captchaId = ref('')
const captchaImg = ref('')
const loading = ref(false)

async function loadCaptcha() {
  const res = await getCaptcha()
  captchaId.value = res.data.captchaId
  captchaImg.value = res.data.imageBase64
  form.value.captchaCode = ''
}

onMounted(loadCaptcha)

async function doRegister() {
  if (!form.value.username || !form.value.password || !form.value.captchaCode) {
    ElMessage.warning('请填写完整')
    return
  }
  loading.value = true
  try {
    await register({ ...form.value, captchaId: captchaId.value })
    ElMessage.success('注册成功，请登录')
    router.push('/login')
  } catch {
    loadCaptcha()
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <h2 style="text-align:center; margin-bottom: 24px;">注册新账号</h2>
      <el-form :model="form" @submit.prevent="doRegister">
        <el-form-item>
          <el-input v-model="form.username" placeholder="用户名" size="large" />
        </el-form-item>
        <el-form-item>
          <el-input v-model="form.password" type="password" placeholder="密码" size="large" show-password />
        </el-form-item>
        <el-form-item>
          <el-input v-model="form.nickname" placeholder="昵称（选填）" size="large" />
        </el-form-item>
        <el-form-item>
          <div class="captcha-row">
            <el-input v-model="form.captchaCode" placeholder="验证码" size="large" />
            <img :src="captchaImg" class="captcha-img" @click="loadCaptcha" title="看不清？点击换一张" />
          </div>
        </el-form-item>
        <el-button type="primary" size="large" style="width:100%" :loading="loading" native-type="submit">
          注 册
        </el-button>
      </el-form>
      <div class="auth-footer">
        已有账号？<router-link to="/login">直接登录</router-link>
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
