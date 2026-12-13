import { createApp } from 'vue'
import App from './App.vue'
import router from '@/router'
import { pinia } from '@/stores'
import { setUnauthorizedHandler } from '@/utils/request'
import '@/assets/styles/main.css'

setUnauthorizedHandler(() => {
  const route = router.currentRoute.value
  if (route.meta.auth) {
    void router.replace({ name: 'login', query: { redirect: route.fullPath } })
  }
})

const app = createApp(App)

app.use(pinia)
app.use(router)
app.mount('#app')
