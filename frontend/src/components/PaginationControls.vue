<template>
  <!-- 分页控件：上一页 / 当前页状态 / 下一页 + 跳页。样式见 style.css .list-pagination。
       pages 为已知总页数；hasMore 表示后端还有未读取的批次，此时「下一页」仍可点。
       maxPage 为跳页上限（未知总数时为空，只允许跳到已知页）。 -->
  <nav class="list-pagination" :aria-label="label + '分页'">
    <div class="pagination-step">
      <button type="button" class="ghost" :disabled="busy || page <= 1" @click="go(page - 1)">上一页</button>
      <span role="status">{{ busy ? '读取中…' : statusText }}</span>
      <button type="button" class="ghost" :disabled="busy || !canNext" @click="go(page + 1)">下一页</button>
    </div>
    <form v-if="jumpLimit > 1" class="pagination-jump" @submit.prevent="jump">
      <label :for="inputId">跳到</label>
      <input :id="inputId" v-model="draft" type="number" inputmode="numeric" min="1" :max="jumpLimit" :disabled="busy" />
      <button type="submit" class="ghost" :disabled="busy">跳转</button>
    </form>
  </nav>
</template>

<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  label: { type: String, required: true },
  page: { type: Number, default: 1 },
  pages: { type: Number, default: 1 },
  hasMore: Boolean,
  busy: Boolean,
  maxPage: Number,
  plainLanguage: Boolean,
})
const emit = defineEmits(['page'])
let seq = 0
const inputId = 'pg-jump-' + (++seq) + '-' + Math.random().toString(36).slice(2, 7)
const draft = ref(String(props.page))
watch(() => props.page, p => { draft.value = String(p) })

const canNext = computed(() => props.page < props.pages || props.hasMore)
const jumpLimit = computed(() => props.maxPage || props.pages)
const statusText = computed(() => props.plainLanguage
  ? `第 ${props.page} 页，共 ${Math.max(props.pages, jumpLimit.value)} 页`
  : props.hasMore && !props.maxPage
    ? `第 ${props.page} 页`
    : `第 ${props.page} / ${Math.max(props.pages, jumpLimit.value)} 页`)

function go(target) { if (!props.busy && target >= 1) emit('page', target) }
function jump() {
  const n = Number(draft.value)
  if (!Number.isInteger(n) || n < 1 || n > jumpLimit.value) { draft.value = String(props.page); return }
  go(n)
}
</script>
