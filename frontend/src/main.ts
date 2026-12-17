import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus, { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from './router'
import { RequestFailure } from './utils/request'

const app = createApp(App)
function reportPageError(error: unknown) {
  if (error instanceof RequestFailure) return
  console.error(error)
  ElMessage({ type: 'error', message: '页面操作未完成，请刷新后重试', grouping: true })
}

app.config.errorHandler = reportPageError
router.onError(reportPageError)
window.addEventListener('unhandledrejection', (event) => {
  event.preventDefault()
  reportPageError(event.reason)
})

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
