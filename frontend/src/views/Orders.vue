<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getMyOrders, payOrder, cancelOrder } from '../api/order'

/**
 * 我的订单。每张单展示明细快照（Phase 4：成交时的名称/价格，改价不影响老单）。
 * 【状态按钮的显隐】跟着后端状态机走：
 *   待支付(10) → 可支付/可取消；其它状态只展示 —— 前端隐藏按钮只是体验，
 *   就算用 curl 直接调接口，后端 OrderStatus.canTransitionTo 也会拦住非法流转。
 */
const orders = ref([])
const loading = ref(false)

async function loadOrders() {
  loading.value = true
  try {
    const res = await getMyOrders()
    orders.value = res.data
  } finally {
    loading.value = false
  }
}

async function onPay(order) {
  await payOrder(order.orderNo)
  ElMessage.success('支付成功')
  loadOrders()
}

function onCancel(order) {
  // 二次确认：取消会回补库存，是不可逆动作（学后端时讲过的边界）
  ElMessageBox.confirm('确定取消这笔订单吗？库存将回补', '提示', { type: 'warning' })
    .then(async () => {
      await cancelOrder(order.orderNo)
      ElMessage.success('已取消')
      loadOrders()
    })
    .catch(() => {})
}

/** 状态对应的 tag 类型（颜色） */
function tagType(status) {
  return { 10: 'warning', 20: 'success', 30: 'info', 40: 'info', 50: 'danger' }[status] || 'info'
}

onMounted(loadOrders)
</script>

<template>
  <el-card v-loading="loading">
    <template #header><span>我的订单</span></template>

    <el-empty v-if="orders.length === 0 && !loading" description="还没有订单" />

    <div v-for="order in orders" :key="order.orderNo" class="order-card">
      <div class="order-header">
        <span class="order-no">订单号：{{ order.orderNo }}</span>
        <el-tag :type="tagType(order.status)">{{ order.statusDesc }}</el-tag>
      </div>

      <!-- 明细快照：名称/规格/价格都是成交那一刻的"照片" -->
      <div v-for="item in order.items" :key="item.skuId" class="order-item">
        <img :src="item.mainImage" class="thumb" />
        <div class="item-info">
          <div class="item-name">{{ item.spuName }}</div>
          <div class="item-specs">{{ item.specs }}</div>
        </div>
        <div class="item-price">¥{{ item.price?.toFixed(2) }} × {{ item.count }}</div>
        <div class="item-subtotal">¥{{ item.subtotal?.toFixed(2) }}</div>
      </div>

      <div class="order-footer">
        <div class="receiver">
          收货：{{ order.receiverName }} {{ order.receiverPhone }} {{ order.receiverAddress }}
        </div>
        <div class="right">
          <span class="total">实付 <b>¥{{ order.totalAmount?.toFixed(2) }}</b></span>
          <template v-if="order.status === 10">
            <el-button type="danger" size="small" @click="onPay(order)">去支付</el-button>
            <el-button size="small" @click="onCancel(order)">取消订单</el-button>
          </template>
        </div>
      </div>
    </div>
  </el-card>
</template>

<style scoped>
.order-card { border: 1px solid var(--el-border-color-lighter); border-radius: 8px; margin-bottom: 16px; overflow: hidden; }
.order-header { display: flex; justify-content: space-between; padding: 12px 16px; background: var(--el-fill-color-lighter); }
.order-no { color: var(--el-text-color-secondary); font-size: 13px; }
.order-item { display: flex; align-items: center; gap: 12px; padding: 12px 16px; }
.thumb { width: 56px; height: 56px; object-fit: cover; border-radius: 4px; }
.item-info { flex: 1; }
.item-name { font-weight: bold; }
.item-specs { color: var(--el-text-color-secondary); font-size: 12px; }
.item-price { color: var(--el-text-color-secondary); }
.item-subtotal { font-weight: bold; width: 80px; text-align: right; }
.order-footer { display: flex; justify-content: space-between; align-items: center; padding: 12px 16px; border-top: 1px dashed var(--el-border-color-lighter); }
.receiver { color: var(--el-text-color-secondary); font-size: 13px; }
.right { display: flex; align-items: center; gap: 12px; }
.total b { color: var(--el-color-danger); font-size: 18px; }
</style>
