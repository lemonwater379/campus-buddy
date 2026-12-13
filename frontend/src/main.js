import { createApp } from 'vue'
import App from './App.vue'
import './style.css'
import { initLiquidGlass } from './liquidGlass.js'

createApp(App).mount('#app')
initLiquidGlass()

// PWA：注册 service worker，让手机浏览器能“安装到主屏幕”，点图标直接打开。
if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => {})
  })
}
