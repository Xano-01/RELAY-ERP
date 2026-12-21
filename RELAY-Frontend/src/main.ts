import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import './assets/theme.css'
import App from './App.vue'
import router from './router'
import { permission } from './directives/permission'

const app = createApp(App)
app
  .use(createPinia())
  .use(router)
  .use(ElementPlus, { locale: zhCn })
  .directive('perm', permission)
  .mount('#app')
