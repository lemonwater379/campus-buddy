<template>
  <div ref="root" class="paged-list" :data-list="name" :aria-busy="pending || busy">
    <slot :page-items="pageItems" :start-index="(page - 1) * size" />
    <PaginationControls v-if="pages > 1 || hasMore || pending || error" :label="label" :page="page" :pages="pages"
      :has-more="hasMore" :busy="pending || busy" :max-page="jumpMax" @page="selectPage" />
    <div v-if="error" class="load-error pagination-error" role="alert">
      <p>{{ error }}；当前页已保留。</p>
      <button type="button" class="ghost" :disabled="pending || busy" @click="selectPage(failedPage)">重试分页</button>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import PaginationControls from './PaginationControls.vue'

// Three presentation-only modes: complete-array slicing; existing backend-page
// cache (keep business/filter/fold caches intact); direct existing GET pagination.
const props = defineProps({ items: { type: Array, default: () => [] }, pageSize: { type: Number, default: 20 },
  label: { type: String, required: true }, name: { type: String, required: true },
  pageInfo: Object, request: Function, path: String, session: String, mapItems: Function, responseKey: String,
  loadMore: Function, hasMore: Boolean, busy: Boolean, sourcePage: Number, resetKey: [String, Number], stableOrder: Boolean,
  scrollOnPage: { type: Boolean, default: true } })
const emit = defineEmits(['rendered'])
const stableItems = ref(null)
const root = ref(null), page = ref(1), pending = ref(false), error = ref(''), failedPage = ref(1)
const remoteItems = ref(null), remoteInfo = ref(null)
let generation = 0, cache = new Map()
const remote = computed(() => !!(props.request && props.path && props.pageInfo?.remote && !props.loadMore))
const info = computed(() => remoteInfo.value || props.pageInfo)
const size = computed(() => remote.value ? (info.value?.pageSize || props.pageSize) : props.pageSize)
const pages = computed(() => Math.max(1, Math.ceil((remote.value ? info.value?.total || 0 : props.items.length) / size.value)))
const jumpMax = computed(() => {
  if (!props.hasMore) return pages.value
  const total = props.pageInfo?.total
  return Number.isFinite(total) ? Math.max(pages.value, Math.ceil(total / size.value)) : undefined
})
const pageItems = computed(() => remote.value ? (remoteItems.value || props.items)
  : (stableItems.value || props.items).slice((page.value - 1) * size.value, page.value * size.value))
function reset() {
  generation++; page.value = 1; pending.value = false; error.value = ''
  remoteItems.value = null; remoteInfo.value = null; stableItems.value = null; cache = new Map()
}
watch(() => [props.path, props.session, props.resetKey], reset)
watch(() => props.items, () => {
  if (remote.value) reset()
  else {
    if (props.stableOrder && stableItems.value) {
      // A source cache may re-sort after appending a backend page. Keep already
      // visited IDs in place; append unseen rows in the source's current order.
      const rows = new Map(props.items.map(item => [String(item.id), item]))
      const retained = stableItems.value.filter(item => rows.has(String(item.id))).map(item => rows.get(String(item.id)))
      const seen = new Set(retained.map(item => String(item.id)))
      stableItems.value = retained.concat(props.items.filter(item => !seen.has(String(item.id))))
    }
    if (!pending.value) page.value = Math.min(page.value, pages.value)
  }
})
watch(pageItems, async () => { await nextTick(); emit('rendered') }, { flush: 'post' })
onUnmounted(() => { generation++ })

async function selectPage(target, scroll = true) {
  target = Number(target)
  if (pending.value || props.busy || !Number.isInteger(target) || target < 1 || (jumpMax.value && target > jumpMax.value)) return
  const version = generation
  if (props.stableOrder && !stableItems.value) stableItems.value = props.items.slice()
  pending.value = true; error.value = ''; failedPage.value = target
  try {
    if (remote.value) {
      if (!cache.has(1)) cache.set(1, { items: props.items, info: props.pageInfo })
      let result = cache.get(target)
      if (!result) {
        const [path, query = ''] = props.path.split('?'), params = new URLSearchParams(query)
        params.set('page', String(target)); params.set('pageSize', String(size.value))
        let response = await props.request(path + '?' + params)
        if (props.responseKey) response = response?.[props.responseKey]
        if (version !== generation) return
        if (!response || !Array.isArray(response.items) || !Number.isInteger(response.total) || response.page !== target)
          throw new Error('分页响应不完整，请重试')
        const actualSize = response.pageSize || response.size || size.value
        const last = Math.max(1, Math.ceil(response.total / actualSize))
        if (target > last) {
          target = last; params.set('page', String(target))
          response = await props.request(path + '?' + params)
          if (props.responseKey) response = response?.[props.responseKey]
          if (version !== generation) return
          if (!response || !Array.isArray(response.items) || response.page !== target || !Number.isInteger(response.total))
            throw new Error('分页响应不完整，请重试')
        }
        result = { items: props.mapItems ? props.mapItems(response.items) : response.items,
          info: { total: response.total, pageSize: response.pageSize || response.size || size.value } }
        cache.set(target, result)
      }
      remoteItems.value = result.items; remoteInfo.value = result.info
    } else if (props.loadMore) {
      // Use the existing page loader, not a new all-data endpoint. Filtering,
      // notification folding and membership hydration keep their existing scope.
      while (props.items.length < target * size.value && props.hasMore) {
        const previous = props.sourcePage
        await props.loadMore(); await nextTick()
        if (version !== generation) return
        if (props.sourcePage === previous) throw new Error('下一批未读取成功，请重试')
      }
      target = Math.min(target, pages.value)
    }
    if (version !== generation) return
    page.value = target
    await nextTick()
    // A capped sidebar keeps its own scroll position; do not move the page.
    if (scroll && props.scrollOnPage) root.value?.scrollIntoView({ block: 'start', behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })
  } catch (e) {
    if (version === generation) error.value = e.message || '分页读取失败'
  } finally { if (version === generation) pending.value = false }
}
// Notification deep-links already fetch their target through the business cache;
// reveal only changes which presentation page contains that existing object.
async function reveal(predicate) {
  const index = (stableItems.value || props.items).findIndex(predicate)
  if (index >= 0) { page.value = Math.floor(index / size.value) + 1; await nextTick() }
}
defineExpose({ reveal })
</script>
