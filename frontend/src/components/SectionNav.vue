<template>
  <!-- 治理页本页目录：固定在右下角，可收起。点击条目滚到对应锚点并把焦点交给它；
       滚动时按视口位置标记当前小节（aria-current="location"）。样式见 style.css .section-nav。 -->
  <nav class="section-nav" aria-label="本页目录">
    <div v-show="open" id="section-nav-panel" class="section-nav-panel">
      <span class="section-nav-title">本页目录</span>
      <button v-for="s in items" :key="s.id" type="button"
        :aria-current="current === s.id ? 'location' : undefined" @click="jump(s.id)">{{ s.label }}</button>
    </div>
    <button type="button" class="section-nav-toggle" :aria-expanded="open" aria-controls="section-nav-panel"
      @click="open = !open">{{ open ? '收起目录' : '目录' }}</button>
  </nav>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'

const props = defineProps({ items: { type: Array, default: () => [] }, onJump: { type: Function, default: null } })
const open = ref(typeof window === 'undefined' || window.innerWidth > 640)
const current = ref(props.items[0]?.id || '')
let observer = null

async function jump(id) {
  if (props.onJump) await props.onJump(id)
  else {
    const el = document.getElementById(id)
    if (!el) return
    const smooth = !window.matchMedia('(prefers-reduced-motion: reduce)').matches
    el.scrollIntoView({ block: 'start', behavior: smooth ? 'smooth' : 'auto' })
    if (!el.hasAttribute('tabindex')) el.setAttribute('tabindex', '-1')
    el.focus({ preventScroll: true })
  }
  current.value = id
  if (window.innerWidth <= 640) open.value = false
}

onMounted(() => {
  if (typeof IntersectionObserver === 'undefined') return
  observer = new IntersectionObserver(entries => {
    const visible = entries.filter(e => e.isIntersecting).sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top)
    if (visible.length) current.value = visible[0].target.id
  }, { rootMargin: '-80px 0px -60% 0px' })
  for (const s of props.items) {
    const el = document.getElementById(s.id)
    if (el) observer.observe(el)
  }
})
onUnmounted(() => { if (observer) observer.disconnect() })
</script>
