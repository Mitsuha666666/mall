import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import App from './App.vue'
import router from './router'
import './style.css'

/**
 * 入口：把四个插件"装"进 Vue 应用（顺序有讲究）。
 *   Pinia 先装 —— 路由守卫里要用 useUserStore()，Pinia 必须先就位
 *   Router 再装 —— 守卫开始工作
 *   ElementPlus 最后 —— 组件库，谁先谁后无所谓，但中文包要给（不然日期组件是英文）
 */
const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
