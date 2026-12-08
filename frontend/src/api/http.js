import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '../router'

/**
 * axios 实例 —— 所有接口请求的统一出口。
 *
 * 【和后端的对称】后端有 AuthInterceptor 拦请求验 token，前端这里"拦"的方向相反：
 *   后端拦截器：查"你带没带 token"（防伪造）
 *   前端拦截器：负责"把 token 带上"（每次请求自动塞进 Authorization 头）
 *   一个发牌，一个收牌 —— 合起来就是完整的 JWT 鉴权链路。
 */
const http = axios.create({
  baseURL: '/api',   // vite 代理会把 /api 转发给 localhost:8080
  timeout: 10000
})

/**
 * 请求拦截器：每次请求发出【之前】自动执行。
 * 从 localStorage 取 token 塞进请求头 —— 用户登录后所有接口自动带票，
 * 不用手动给每个请求加参数（那样写 20 个接口就要写 20 遍）。
 */
http.interceptors.request.use(config => {
  const token = localStorage.getItem('token')
  if (token) {
    // 后端约定的格式："Authorization: Bearer xxx.yyy.zzz"
    config.headers.Authorization = 'Bearer ' + token
  }
  return config
})

/**
 * 响应拦截器：响应回来【之后】自动执行。
 * 统一处理两种"失败"：
 *   ① token 失效（后端返回 40100）→ 清掉本地登录态，踢回登录页
 *   ② 业务报错（code != 0）→ 弹一次错误提示，然后抛异常终止后续代码
 * 【为什么要在这统一做？】—— 没有它，每个调接口的地方都要写一遍
 * "if (code === 40100) 跳登录 else if (code !== 0) 提示"，20 个接口写 20 遍。
 */
http.interceptors.response.use(
  resp => {
    const data = resp.data
    if (data.code === 0) {
      return data   // 成功：直接把 {code,message,data} 返回，调用方拿到的就是业务数据
    }
    if (data.code === 40100) {
      localStorage.removeItem('token')
      localStorage.removeItem('user')
      router.push('/login')
      ElMessage.error('登录已过期，请重新登录')
      return Promise.reject(new Error('未登录'))
    }
    ElMessage.error(data.message || '请求失败')
    return Promise.reject(new Error(data.message))
  },
  err => {
    // 网络层错误（后端没起、超时）——和业务错误分开处理
    ElMessage.error('网络异常，请检查后端是否启动')
    return Promise.reject(err)
  }
)

export default http
