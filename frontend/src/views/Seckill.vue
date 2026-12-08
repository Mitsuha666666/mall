<script setup>
import { ref, onMounted, onUnmounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getActivity, buy } from '../api/seckill'
import { useUserStore } from '../stores/user'

/**
 * 秒杀页：倒计时 + 抢购按钮 + 结果反馈。
 * 【后端异步，前端怎么配合？】buy 返回"抢购成功，订单加急生成中"，
 * 订单还没落库 —— 所以抢到后引导用户去订单页"等等看"（Phase 5 削峰的代价：
 * 有几秒延迟，文案要诚实地告诉用户"排队中"，而不是假装瞬间完成）。
 */
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const activity = ref(null)
const buying = ref(false)
const bought = ref(false)
const now = ref(Date.now())
let timer = null

// 倒计时：每秒刷新一次 now，模板里算剩余时间（把"变化"收在一个变量上）
const countdown = computed(() => {
  if (!activity.value) return ''
  const start = new Date(activity.value.startTime).getTime()
  const end = new Date(activity.value.endTime).getTime()
  if (now.value < start) return '距开始：' + fmt(start - now.value)
  if (now.value < end) return '距结束：' + fmt(end - now.value)
  return ''
})

function fmt(ms) {
  const s = Math.floor(ms / 1000)
  const h = String(Math.floor(s / 3600)).padStart(2, '0')
  const m = String(Math.floor((s % 3600) / 60)).padStart(2, '0')
  const ss = String(s % 60).padStart(2, '0')
  return `${h}:${m}:${ss}`
}

// 每次活动数据变化后刷新剩余库存（抢完一次重新拉）
async function loadActivity() {
  const res = await getActivity(route.params.id)
  activity.value = res.data
}

async function doBuy() {
  if (!userStore.isLogin) {
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  buying.value = true
  try {
    const res = await buy(route.params.id)
    if (res.data.result === 'SUCCESS') {
      bought.value = true
      ElMessage.success(res.data.message)
      loadActivity()   // 刷新剩余库存
    }
  } catch {
    // 拦截器已弹错（手慢了/已抢过/手速太快）；刷新看看库存是不是真没了
    loadActivity()
  } finally {
    buying.value = false
  }
}

onMounted(() => {
  loadActivity()
  timer = setInterval(() => { now.value = Date.now() }, 1000)
})

// 离开页面必须清定时器，否则它在后台永远跑（内存泄漏经典案例）
onUnmounted(() => clearInterval(timer))
</script>

<template>
  <div v-if="activity" class="seckill-page">
    <el-card class="seckill-card">
      <div class="badge">⚡ 秒杀专场</div>
      <h1 class="title">{{ activity.title }}</h1>

      <div class="price-row">
        <span class="seckill-price">¥{{ activity.seckillPrice?.toFixed(2) }}</span>
        <span class="status-tag">{{ activity.statusDesc }}</span>
      </div>

      <!-- 进度条：视觉化"还剩多少" -->
      <el-progress
        :percentage="activity.totalStock ? Math.round((activity.totalStock - activity.remainStock) / activity.totalStock * 100) : 100"
        :stroke-width="14"
        :format="() => `剩余 ${activity.remainStock} / ${activity.totalStock} 件`"
        class="progress"
      />

      <div class="countdown" v-if="countdown">⏱ {{ countdown }}</div>

      <div class="action-row">
        <el-button
          type="danger"
          size="large"
          round
          :loading="buying"
          :disabled="activity.status !== 1 || activity.remainStock === 0"
          @click="doBuy"
        >
          {{ activity.status === 0 ? '未开始' : activity.remainStock === 0 ? '已抢光' : '立即抢购' }}
        </el-button>

        <!-- 抢到后的引导：订单是异步落库的，去订单页"等等看" -->
        <template v-if="bought">
          <el-button type="primary" size="large" round @click="router.push('/orders')">
            查看我的订单（加急生成中…）
          </el-button>
        </template>
      </div>

      <div class="tips">
        <p>· 每人限购 1 件，抢到后 15 分钟内支付</p>
        <p>· 抢购成功后订单异步生成，请稍后在订单页查看</p>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.seckill-page { display: flex; justify-content: center; padding-top: 40px; }
.seckill-card { width: 560px; text-align: center; }
.badge { color: var(--el-color-danger); font-weight: bold; letter-spacing: 4px; }
.title { font-size: 26px; margin: 12px 0 24px; }
.price-row { display: flex; justify-content: center; align-items: center; gap: 16px; margin-bottom: 24px; }
.seckill-price { font-size: 40px; color: var(--el-color-danger); font-weight: bold; }
.status-tag { background: var(--el-color-danger-light-9); color: var(--el-color-danger); padding: 4px 12px; border-radius: 12px; }
.progress { margin-bottom: 16px; }
.countdown { font-size: 20px; font-weight: bold; margin-bottom: 24px; color: var(--el-color-warning); }
.action-row { display: flex; justify-content: center; gap: 16px; margin-bottom: 24px; }
.tips { color: var(--el-text-color-secondary); font-size: 13px; line-height: 2; }
</style>
