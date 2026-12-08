<script setup>
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getSpuDetail } from '../api/product'
import { addItem } from '../api/cart'
import { useUserStore } from '../stores/user'

/**
 * 商品详情：SKU 选择 + 加购。
 * 【为什么 SKU 要"选中"？】一个 SPU（iPhone 17）有多个 SKU（256G/512G），
 * 加购加的是 SKU —— 必须先选中一个才知道往购物车放什么、按什么价、扣谁的库存。
 */
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const spu = ref(null)
const selectedSkuId = ref(null)
const count = ref(1)

const selectedSku = () => spu.value?.skus.find(s => s.id === selectedSkuId.value)

async function loadDetail() {
  const res = await getSpuDetail(route.params.id)
  spu.value = res.data
  // 默认选中第一个 SKU（用户体验：进来就能直接买，少点一下）
  if (spu.value.skus.length > 0) {
    selectedSkuId.value = spu.value.skus[0].id
  }
}

async function addToCart() {
  // 没登录先去登录，登录后手动回来加购（登录页会记住 redirect）
  if (!userStore.isLogin) {
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  const sku = selectedSku()
  if (!sku) {
    ElMessage.warning('请选择规格')
    return
  }
  if (sku.stock < count.value) {
    ElMessage.warning('库存不足')
    return
  }
  await addItem(sku.id, count.value)
  ElMessage.success('已加入购物车')
}

onMounted(loadDetail)
</script>

<template>
  <div v-if="spu" class="detail-page">
    <el-card>
      <div class="detail-row">
        <div class="img-box">
          <img :src="spu.mainImage" :alt="spu.name" />
        </div>
        <div class="info">
          <h1 class="name">{{ spu.name }}</h1>
          <p class="subtitle">{{ spu.subtitle }}</p>

          <!-- SKU 选择：一个萝卜一个坑，选中高亮 -->
          <div class="sku-section">
            <div class="label">选择规格：</div>
            <div class="sku-list">
              <div
                v-for="sku in spu.skus"
                :key="sku.id"
                class="sku-item"
                :class="{ active: sku.id === selectedSkuId, disabled: sku.stock === 0 }"
                @click="sku.stock > 0 && (selectedSkuId = sku.id)"
              >
                {{ sku.specs }}
                <span v-if="sku.stock === 0" class="soldout">无货</span>
              </div>
            </div>
          </div>

          <div class="price" v-if="selectedSku()">
            ¥{{ selectedSku().price.toFixed(2) }}
            <span class="stock">库存 {{ selectedSku().stock }} 件</span>
          </div>

          <div class="buy-row">
            <el-input-number v-model="count" :min="1" :max="selectedSku()?.stock || 1" />
            <el-button type="primary" size="large" @click="addToCart">加入购物车</el-button>
          </div>
        </div>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.detail-row { display: flex; gap: 32px; }
.img-box { width: 400px; height: 400px; flex-shrink: 0; }
.img-box img { width: 100%; height: 100%; object-fit: cover; border-radius: 8px; }
.info { flex: 1; }
.name { font-size: 24px; margin-bottom: 8px; }
.subtitle { color: var(--el-text-color-secondary); margin-bottom: 24px; }
.label { margin-bottom: 8px; }
.sku-list { display: flex; gap: 12px; flex-wrap: wrap; margin-bottom: 24px; }
.sku-item {
  padding: 8px 20px; border: 1px solid var(--el-border-color); border-radius: 6px;
  cursor: pointer; position: relative;
}
.sku-item.active { border-color: var(--el-color-primary); color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.sku-item.disabled { cursor: not-allowed; color: var(--el-text-color-disabled); background: var(--el-fill-color-light); }
.soldout { font-size: 12px; color: var(--el-color-danger); margin-left: 4px; }
.price { font-size: 28px; color: var(--el-color-danger); font-weight: bold; margin-bottom: 24px; }
.stock { font-size: 14px; color: var(--el-text-color-secondary); font-weight: normal; margin-left: 12px; }
.buy-row { display: flex; gap: 16px; }
</style>
