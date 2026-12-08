<script setup>
import { ref, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getCart, updateCount, removeItem, checkItem, checkAll } from '../api/cart'
import { createOrder } from '../api/order'

/**
 * 购物车。数据源是 Redis（后端 Phase 3），前端只做展示和操作。
 * 【合计为什么不自己乘？】后端 CartVO 已经给了 totalAmount/totalCount ——
 * 前端算等于把"算钱"逻辑写两遍，改一处忘一处就出现"页面合计和下单金额对不上"。
 * 价格以服务端为准，这是电商铁律。
 */
const router = useRouter()
const cart = ref({ items: [], totalAmount: 0, totalCount: 0 })

// 下单弹窗
const orderDialog = ref(false)
const orderForm = ref({ receiverName: '', receiverPhone: '', receiverAddress: '', submitToken: '' })
const submitting = ref(false)

async function loadCart() {
  const res = await getCart()
  cart.value = res.data
}

const selectedItems = computed(() => cart.value.items.filter(i => i.selected))
const allSelected = computed(() => cart.value.items.length > 0 && selectedItems.value.length === cart.value.items.length)

/** 每次操作（勾选/改量/删除）后都刷新 —— 让后端重新算合计，保持一致 */
async function withReload(fn) {
  await fn()
  await loadCart()
}

function onCheckItem(item) {
  withReload(() => checkItem(item.skuId, !item.selected))
}

function onCheckAll() {
  withReload(() => checkAll(!allSelected.value))
}

function onCountChange(item, count) {
  withReload(() => updateCount(item.skuId, count))
}

function onRemove(item) {
  withReload(() => removeItem(item.skuId))
  ElMessage.success('已删除')
}

/** 打开下单弹窗：生成幂等令牌 submitToken（Phase 4 的防重复提交） */
function openOrderDialog() {
  if (selectedItems.value.length === 0) {
    ElMessage.warning('请先勾选要买的商品')
    return
  }
  // crypto.randomUUID()：浏览器原生 UUID，一锤子买卖——点"提交"前保持不变，
  // 后端 Redis SETNX 用它拦"双击提交/网络重试"。
  orderForm.value = {
    receiverName: '', receiverPhone: '', receiverAddress: '',
    submitToken: crypto.randomUUID(),
  }
  orderDialog.value = true
}

async function submitOrder() {
  if (!orderForm.value.receiverName || !orderForm.value.receiverPhone || !orderForm.value.receiverAddress) {
    ElMessage.warning('请填写完整收货信息')
    return
  }
  submitting.value = true
  try {
    // 后端下单 = 结算购物车【勾选】的商品，所以这里不用传 skuId 列表
    const res = await createOrder(orderForm.value)
    orderDialog.value = false
    ElMessage.success('下单成功！')
    router.push('/orders')
  } finally {
    submitting.value = false
  }
}

onMounted(loadCart)
</script>

<template>
  <el-card>
    <template #header>
      <div class="card-header">
        <span>我的购物车（{{ cart.totalCount }} 件）</span>
        <el-checkbox :model-value="allSelected" @change="onCheckAll">全选</el-checkbox>
      </div>
    </template>

    <el-table :data="cart.items" v-if="cart.items.length > 0">
      <el-table-column width="60">
        <template #default="{ row }">
          <el-checkbox :model-value="row.selected" @change="onCheckItem(row)" />
        </template>
      </el-table-column>
      <el-table-column label="商品" min-width="240">
        <template #default="{ row }">
          <div class="goods">
            <img :src="row.mainImage" class="thumb" />
            <div>
              <div class="goods-name">{{ row.name }}</div>
              <div class="goods-specs">{{ row.specs }}</div>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="单价" width="120">
        <template #default="{ row }">¥{{ row.price?.toFixed(2) }}</template>
      </el-table-column>
      <el-table-column label="数量" width="180">
        <template #default="{ row }">
          <el-input-number
            :model-value="row.count"
            :min="1"
            size="small"
            @change="(v) => onCountChange(row, v)"
          />
        </template>
      </el-table-column>
      <el-table-column label="小计" width="120">
        <template #default="{ row }">
          <span class="subtotal">¥{{ row.subtotal?.toFixed(2) }}</span>
        </template>
      </el-table-column>
      <el-table-column width="80">
        <template #default="{ row }">
          <el-button text type="danger" @click="onRemove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-empty v-else description="购物车是空的，去逛逛吧" />

    <!-- 合计栏：数字全部来自后端 -->
    <div class="footer" v-if="cart.items.length > 0">
      <div class="total">
        已选 {{ selectedItems.length }} 件，合计：
        <span class="total-price">¥{{ cart.totalAmount?.toFixed(2) }}</span>
      </div>
      <el-button type="danger" size="large" :disabled="selectedItems.length === 0" @click="openOrderDialog">
        去结算
      </el-button>
    </div>
  </el-card>

  <!-- 下单弹窗：收货信息 + submitToken 幂等 -->
  <el-dialog v-model="orderDialog" title="确认订单" width="480">
    <el-form :model="orderForm" label-width="80px">
      <el-form-item label="收货人">
        <el-input v-model="orderForm.receiverName" placeholder="姓名" />
      </el-form-item>
      <el-form-item label="手机号">
        <el-input v-model="orderForm.receiverPhone" placeholder="手机号" />
      </el-form-item>
      <el-form-item label="收货地址">
        <el-input v-model="orderForm.receiverAddress" type="textarea" placeholder="详细地址" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="orderDialog = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submitOrder">
        提交订单（¥{{ cart.totalAmount?.toFixed(2) }}）
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.card-header { display: flex; justify-content: space-between; align-items: center; }
.goods { display: flex; gap: 12px; align-items: center; }
.thumb { width: 56px; height: 56px; object-fit: cover; border-radius: 4px; }
.goods-name { font-weight: bold; }
.goods-specs { color: var(--el-text-color-secondary); font-size: 12px; }
.subtotal { color: var(--el-color-danger); font-weight: bold; }
.footer { display: flex; justify-content: flex-end; align-items: center; gap: 24px; margin-top: 16px; padding-top: 16px; border-top: 1px solid var(--el-border-color-lighter); }
.total-price { color: var(--el-color-danger); font-size: 22px; font-weight: bold; }
</style>
