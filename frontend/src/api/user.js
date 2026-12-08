import http from './http'

/**
 * 用户模块接口。组件里只调这些函数，不写裸 URL ——
 * 将来后端改路径只改这一个文件（接口收拢，老生常谈但值得做）。
 */

/** 验证码：后端返回 {captchaId, imageBase64}，答案存 Redis，前端只展示图 */
export const getCaptcha = () => http.get('/user/captcha')

export const login = (data) => http.post('/user/login', data)

export const register = (data) => http.post('/user/register', data)

export const getUserInfo = () => http.get('/user/me')
