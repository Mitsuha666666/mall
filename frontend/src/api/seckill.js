import http from './http'

/**
 * 秒杀（Phase 5）。
 * detail 免登录（后端白名单 /api/seckill/*），buy 必须登录。
 */

export const getActivity = (activityId) => http.get(`/seckill/${activityId}`)

export const buy = (activityId) => http.post(`/seckill/${activityId}/buy`)
