import { createPinia } from 'pinia'
import { ElButton, ElIcon } from 'element-plus'
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/el-button.css'
import 'element-plus/theme-chalk/el-icon.css'
import { createApp } from 'vue'
import App from './App.vue'
import { UNAUTHORIZED_EVENT } from './api/http'
import router from './router'
import { useAuthStore } from './stores/auth'
import './styles/tokens.css'
import './styles/base.css'

const app = createApp(App)
app.component('ElButton', ElButton)
app.component('ElIcon', ElIcon)
app.use(createPinia())
app.use(router)

// Any 401 from the API ends the client session and sends the user to the login page (ADR-017).
window.addEventListener(UNAUTHORIZED_EVENT, () => {
  const auth = useAuthStore()
  auth.markUnauthenticated()
  const current = router.currentRoute.value
  if (current.name !== 'login') {
    void router.replace({ name: 'login', query: { redirect: current.fullPath } })
  }
})

app.mount('#app')
