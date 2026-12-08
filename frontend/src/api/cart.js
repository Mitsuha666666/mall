import http from './http'

/**
 * 购物车（Redis Hash，后端 Phase 3）。
 * 路径已逐条核对过 CartController（踩过"凭印象写路径"的坑）：
 *   POST   /cart/items            加购 {skuId, count}
 *   PUT    /cart/items            改量 {skuId, count}（body，不是路径参数）
 *   DELETE /cart/items/{skuId}    删除
 *   PUT    /cart/select/{skuId}   勾选 ?selected=true|false
 *   PUT    /cart/select-all       全选 ?selected=true|false
 *   GET    /cart                  列表（含合计）
 */

export const getCart = () => http.get('/cart')

export const addItem = (skuId, count) => http.post('/cart/items', { skuId, count })

export const updateCount = (skuId, count) => http.put('/cart/items', { skuId, count })

export const removeItem = (skuId) => http.delete(`/cart/items/${skuId}`)

export const checkItem = (skuId, selected) => http.put(`/cart/select/${skuId}`, null, { params: { selected } })

export const checkAll = (selected) => http.put('/cart/select-all', null, { params: { selected } })
