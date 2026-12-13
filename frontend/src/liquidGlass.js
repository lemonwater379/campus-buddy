// Liquid Glass 折射增强（原型，2026-12-12）
// 借鉴成熟实现共识（rdev/liquid-glass-react、WXperia/liquid-glass-vue、
// shuding/liquid-glass、deepika-builds/liquid-glass）：
// 基础层 CSS backdrop-filter blur+saturate 全浏览器可用；
// Chromium 额外叠加 SVG feDisplacementMap 边缘折射，Safari/Firefox 自动降级磨砂玻璃
// （WebKit bug 245510：backdrop-filter url() 不支持 SVG 滤镜）。
// 只对固定层（顶栏、底部导航）做折射，控制 backdrop-filter 层数与移动端开销；
// 卡片/按钮走纯 CSS 玻璃（见 style.css 末尾液态玻璃层）。

const SVG_NS = 'http://www.w3.org/2000/svg'

function refractionSupported() {
  if (typeof window === 'undefined') return false
  if (window.matchMedia('(prefers-reduced-transparency: reduce)').matches) return false
  if (window.matchMedia('(prefers-contrast: more)').matches) return false
  const ua = navigator.userAgent || ''
  // iOS 上所有浏览器都是 WebKit（含 CriOS），不支持 backdrop url() 折射
  if (/iPhone|iPad|iPod/.test(ua)) return false
  // Chromium 系（Chrome/Edge/安卓 Chrome 与 WebView）支持；Safari/Firefox 降级
  return /Chrome\/|Chromium\/|Edg\//.test(ua)
}

// 生成边缘折射位移图：中心中性灰 (128,128)，边缘带内按最近边法线方向偏移。
// R 通道编码 X 位移，G 通道编码 Y 位移（feDisplacementMap xChannelSelector=R / y=G）。
function displacementMapDataUrl(width, height, band) {
  const w = Math.max(2, Math.round(width))
  const h = Math.max(2, Math.round(height))
  const canvas = document.createElement('canvas')
  canvas.width = w
  canvas.height = h
  const ctx = canvas.getContext('2d')
  const img = ctx.createImageData(w, h)
  const data = img.data
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const dl = x
      const dr = w - 1 - x
      const dt = y
      const db = h - 1 - y
      const d = Math.min(dl, dr, dt, db)
      let nx = 0
      let ny = 0
      if (d < band) {
        const t = 1 - d / band
        const ease = Math.pow(t, 2.2)
        // 法线指向最近边外侧；角部两边叠加
        if (dl < band) nx -= Math.pow(1 - dl / band, 2.2)
        if (dr < band) nx += Math.pow(1 - dr / band, 2.2)
        if (dt < band) ny -= Math.pow(1 - dt / band, 2.2)
        if (db < band) ny += Math.pow(1 - db / band, 2.2)
        const len = Math.hypot(nx, ny) || 1
        nx = (nx / len) * ease
        ny = (ny / len) * ease
      }
      const i = (y * w + x) * 4
      data[i] = Math.round(128 + nx * 127)
      data[i + 1] = Math.round(128 + ny * 127)
      data[i + 2] = 128
      data[i + 3] = 255
    }
  }
  ctx.putImageData(img, 0, 0)
  return canvas.toDataURL('image/png')
}

let filterSeq = 0

function applyRefraction(el, { scale = 26, band = 26, blur = 10 } = {}) {
  const rect = el.getBoundingClientRect()
  if (rect.width < 8 || rect.height < 8) return null
  const id = `lg-lens-${++filterSeq}`
  const svg = document.createElementNS(SVG_NS, 'svg')
  svg.setAttribute('width', '0')
  svg.setAttribute('height', '0')
  svg.setAttribute('aria-hidden', 'true')
  svg.style.cssText = 'position:absolute;width:0;height:0;overflow:hidden'
  const filter = document.createElementNS(SVG_NS, 'filter')
  filter.setAttribute('id', id)
  // sRGB 必需：默认 linearRGB 会把中性灰 128 重映射，产生整面幻影位移
  filter.setAttribute('color-interpolation-filters', 'sRGB')
  // filter 区域与 feImage 必须同为元素像素尺寸，百分比会错位（成熟实现共同踩坑）
  filter.setAttribute('x', '0')
  filter.setAttribute('y', '0')
  filter.setAttribute('width', String(Math.round(rect.width)))
  filter.setAttribute('height', String(Math.round(rect.height)))
  filter.setAttribute('filterUnits', 'userSpaceOnUse')
  const feImage = document.createElementNS(SVG_NS, 'feImage')
  feImage.setAttribute('href', displacementMapDataUrl(rect.width, rect.height, band))
  feImage.setAttribute('x', '0')
  feImage.setAttribute('y', '0')
  feImage.setAttribute('width', String(Math.round(rect.width)))
  feImage.setAttribute('height', String(Math.round(rect.height)))
  feImage.setAttribute('preserveAspectRatio', 'none')
  feImage.setAttribute('result', 'map')
  const feDisp = document.createElementNS(SVG_NS, 'feDisplacementMap')
  feDisp.setAttribute('in', 'SourceGraphic')
  feDisp.setAttribute('in2', 'map')
  feDisp.setAttribute('scale', String(scale))
  feDisp.setAttribute('xChannelSelector', 'R')
  feDisp.setAttribute('yChannelSelector', 'G')
  filter.append(feImage, feDisp)
  const defs = document.createElementNS(SVG_NS, 'defs')
  defs.append(filter)
  svg.append(defs)
  document.body.append(svg)
  const value = `url(#${id}) blur(${blur}px) saturate(1.7) brightness(1.04)`
  el.style.backdropFilter = value
  el.style.webkitBackdropFilter = value
  el.dataset.liquidGlass = 'refraction'
  return () => {
    svg.remove()
    el.style.backdropFilter = ''
    el.style.webkitBackdropFilter = ''
    delete el.dataset.liquidGlass
  }
}

export function initLiquidGlass() {
  if (!refractionSupported()) {
    document.documentElement.dataset.liquidGlass = 'frosted'
    return
  }
  document.documentElement.dataset.liquidGlass = 'refraction'
  const cleanups = new Map()
  const targets = () => [
    ...document.querySelectorAll('header'),
    ...document.querySelectorAll('.tabbar'),
  ]
  const refresh = () => {
    for (const el of targets()) {
      const rect = el.getBoundingClientRect()
      const key = `${Math.round(rect.width)}x${Math.round(rect.height)}`
      if (el.dataset.lgSize === key && cleanups.has(el)) continue
      cleanups.get(el)?.()
      el.dataset.lgSize = key
      const cleanup = applyRefraction(el, el.classList.contains('tabbar')
        ? { scale: 22, band: 22, blur: 9 }
        : { scale: 26, band: 26, blur: 10 })
      if (cleanup) cleanups.set(el, cleanup)
    }
  }
  // Vue 挂载后顶栏/底栏才出现；登录态切换时 tabbar 增删，用 MutationObserver 跟随
  let raf = 0
  const schedule = () => {
    cancelAnimationFrame(raf)
    raf = requestAnimationFrame(refresh)
  }
  new MutationObserver(schedule).observe(document.body, { childList: true, subtree: false })
  if ('ResizeObserver' in window) {
    const ro = new ResizeObserver(schedule)
    ro.observe(document.documentElement)
  }
  window.addEventListener('resize', schedule, { passive: true })
  schedule()
  setTimeout(schedule, 600)
}
