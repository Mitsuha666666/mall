<script setup>
import { ref, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { getCategoryTree, getSpuPage } from '../api/product'

/**
 * 商品列表页：左边分类树 + 右边商品卡片分页。
 * 【联动逻辑】点分类 → categoryId 变 → 重新查第 1 页（页码必须归 1，
 * 否则你在第 5 页点了个只有 1 页的分类，页面空白）。
 */
const router = useRouter()

const categories = ref([])
const spus = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(8)
const keyword = ref('')
const currentCategoryId = ref(null)

async function loadCategories() {
  const res = await getCategoryTree()
  categories.value = res.data
}

async function loadSpus() {
  // params 里的 null/空串 axios 会自动省略（后端 required=false 正好接住）
  const res = await getSpuPage({
    pageNum: pageNum.value,
    pageSize: pageSize.value,
    categoryId: currentCategoryId.value || undefined,
    keyword: keyword.value || undefined,
  })
  // MyBatis-Plus 分页结果：records=当前页数据，total=总条数
  spus.value = res.data.records
  total.value = res.data.total
}

/**
 * 分类树点击。【坑】el-tree 的 @node-click 回调签名是 (data, node, component)，
 * 第一个参数是【整个节点数据对象】{id, name, children...}，不是 id！
 * 之前直接当 id 用，axios 把对象序列化成 categoryId[id]=4，后端收不到 → 查询条件丢失。
 */
function onCategoryClick(data) {
  currentCategoryId.value = data.id
  pageNum.value = 1
  loadSpus()
}

function search() {
  pageNum.value = 1
  loadSpus()
}

// 页码变化重新加载（el-pagination 的 @current-change）
function onPageChange(page) {
  pageNum.value = page
  loadSpus()
}

onMounted(() => {
  loadCategories()
  loadSpus()
})
</script>

<template>
  <div class="page">
    <!-- 分类树：el-tree 递归渲染 children（后端内存拼树，前端只管展示） -->
    <el-card class="category-card">
      <el-tree
        :data="categories"
        :props="{ label: 'name', children: 'children' }"
        node-key="id"
        highlight-current
        default-expand-all
        @node-click="onCategoryClick"
      />
    </el-card>

    <div class="content">
      <div class="toolbar">
        <el-input
          v-model="keyword"
          placeholder="搜商品名"
          clearable
          style="width: 240px"
          @keyup.enter="search"
        />
        <el-button type="primary" @click="search">搜索</el-button>
      </div>

      <!-- 商品卡片：点卡片进详情 -->
      <div class="spu-grid">
        <el-card
          v-for="spu in spus"
          :key="spu.id"
          class="spu-card"
          @click="router.push(`/spu/${spu.id}`)"
        >
          <div class="img-box">
            <img :src="spu.mainImage" :alt="spu.name" />
          </div>
          <div class="spu-name">{{ spu.name }}</div>
          <div class="spu-subtitle">{{ spu.subtitle }}</div>
          <!-- minPrice 是后端批量查 SKU 防 N+1 算出来的起价 -->
          <div class="spu-price">¥{{ spu.minPrice?.toFixed(2) }}</div>
        </el-card>
      </div>

      <el-empty v-if="spus.length === 0" description="没有找到商品" />

      <div class="pager">
        <el-pagination
          layout="prev, pager, next, total"
          :total="total"
          :page-size="pageSize"
          :current-page="pageNum"
          @current-change="onPageChange"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.page { display: flex; gap: 16px; }
.category-card { width: 220px; flex-shrink: 0; }
.content { flex: 1; }
.toolbar { display: flex; gap: 8px; margin-bottom: 16px; }
.spu-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 16px; }
.spu-card { cursor: pointer; transition: box-shadow 0.2s; }
.spu-card:hover { box-shadow: 0 4px 16px rgba(0,0,0,0.12); }
.img-box { width: 100%; height: 160px; overflow: hidden; display: flex; align-items: center; justify-content: center; }
.img-box img { width: 100%; height: 100%; object-fit: cover; }
.spu-name { font-weight: bold; margin-top: 8px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.spu-subtitle { color: var(--el-text-color-secondary); font-size: 12px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.spu-price { color: var(--el-color-danger); font-size: 18px; font-weight: bold; margin-top: 4px; }
.pager { display: flex; justify-content: center; margin-top: 24px; }
</style>
