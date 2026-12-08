import http from './http'

/** 分类树（内存拼好的嵌套结构） */
export const getCategoryTree = () => http.get('/category/tree')

/** SPU 分页列表：page 从 1 开始（后端 MyBatis-Plus 分页） */
export const getSpuPage = (params) => http.get('/spu/page', { params })

/** SPU 详情（含 SKU 列表 + 缓存三兄弟在后端） */
export const getSpuDetail = (spuId) => http.get(`/spu/${spuId}`)
