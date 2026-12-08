import http from './http'

/**
 * 订单（Phase 4）。下单是"结算购物车勾选项"，收货信息从表单传。
 * submitToken 是幂等令牌：下单前生成 UUID 一起传，后端 Redis SETNX 拦重复提交。
 */

export const createOrder = (data) => http.post('/order', data)

export const payOrder = (orderNo) => http.post(`/order/${orderNo}/pay`)

export const cancelOrder = (orderNo) => http.post(`/order/${orderNo}/cancel`)

export const getOrder = (orderNo) => http.get(`/order/${orderNo}`)

export const getMyOrders = () => http.get('/order')
