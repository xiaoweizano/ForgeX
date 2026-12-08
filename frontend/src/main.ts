import { createPinia } from 'pinia'
import { ElButton, ElIcon } from 'element-plus'
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/el-button.css'
import 'element-plus/theme-chalk/el-icon.css'
import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import './styles/tokens.css'
import './styles/base.css'

const app = createApp(App)
app.component('ElButton', ElButton)
app.component('ElIcon', ElIcon)
app.use(createPinia())
app.use(router)
app.mount('#app')
