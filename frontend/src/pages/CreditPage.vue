<template>
  <section class="credit-page" aria-labelledby="credit-page-title">
    <div class="page-heading"><h2 id="credit-page-title">我的信用</h2></div>
    <div v-if="credit && !creditSub" class="card credit-card">
      <p class="meta">当前信用分</p>
      <p class="credit-score">{{ credit.score }}</p>
      <p class="meta">初始 100 分；到场加 2 分，确认缺席扣 10 分；范围 0–100 分。</p>
      <p v-if="credit.pendingCount != null" class="meta">待结算 {{ credit.pendingCount }} 条</p>
    </div>
    <p v-else-if="!creditSub" class="meta" role="status">信用信息暂未读取，请稍后重新进入。</p>
    <nav v-if="!creditSub" class="detail-entry-list" aria-label="信用更多信息">
      <button type="button" class="detail-entry" @click="openCreditSub('entries')"><span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 5h.01"/><path d="M3 12h.01"/><path d="M3 19h.01"/><path d="M8 5h13"/><path d="M8 12h13"/><path d="M8 19h13"/></svg></span><span class="detail-entry-main"><span class="detail-entry-title">信用流水</span><span class="detail-entry-sub">{{ creditEntries.length ? creditEntries.length + ' 条结算记录' : '暂无出勤记录' }}</span></span><span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span></button>
      <button type="button" class="detail-entry" @click="openCreditSub('appeals')"><span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m16 16 3-8 3 8c-.87.65-1.92 1-3 1s-2.13-.35-3-1Z"/><path d="m2 16 3-8 3 8c-.87.65-1.92 1-3 1s-2.13-.35-3-1Z"/><path d="M7 21h10"/><path d="M12 3v18"/><path d="M3 7h2c2 0 5-1 7-2 2 1 5 2 7 2h2"/></svg></span><span class="detail-entry-main"><span class="detail-entry-title">我的申诉</span><span class="detail-entry-sub">{{ myAppeals.length ? myAppeals.length + ' 条申诉记录' : '暂无申诉记录' }}</span></span><span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span></button>
      <button type="button" class="detail-entry" @click="openCreditSub('complaints')"><span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z"/><line x1="4" x2="4" y1="22" y2="15"/></svg></span><span class="detail-entry-main"><span class="detail-entry-title">我的举报</span><span class="detail-entry-sub">{{ myComplaints.length ? myComplaints.length + ' 条举报记录' : '暂无举报记录' }}</span></span><span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span></button>
    </nav>
    <div v-if="creditSub === 'entries'" class="subpage-back-row"><button class="ghost" @click="closeCreditSub">← 返回我的信用</button></div>
    <section v-if="creditSub === 'entries'" class="card" aria-labelledby="credit-entries-title">
      <h3 id="credit-entries-title">信用流水</h3>
      <PagedList v-if="creditEntries.length" name="credit" label="信用流水" :items="creditEntries" :page-size="50" :page-info="listPageInfo.credit" :request="api" path="/me/credit" response-key="entries" :session="token" v-slot="{ pageItems }">
        <div v-for="entry in pageItems" :key="entry.id" class="gov-row">
          <p>{{ entry.activity_title }}：{{ creditResultText(entry.fact_result) }} <b :class="entry.delta < 0 ? 'credit-down' : entry.delta > 0 ? 'credit-up' : ''">{{ entry.delta > 0 ? '+' : '' }}{{ entry.delta }}</b></p>
          <p class="meta">{{ entry.score_before }} → {{ entry.score_after }} · {{ fmtWeek(entry.settled_at) }}</p>
        </div>
      </PagedList>
      <p v-else class="meta">你还没有出勤记录。出勤结果确认后会自动结算。</p>
    </section>
    <div v-if="creditSub === 'appeals'" class="subpage-back-row"><button class="ghost" @click="closeCreditSub">← 返回我的信用</button></div>
    <section v-if="creditSub === 'appeals'" class="card" aria-labelledby="my-appeals-title">
      <h3 id="my-appeals-title">我的申诉</h3>
      <p v-if="!myAppeals.length" class="meta">暂无申诉记录。</p>
      <PagedList name="my-appeals" label="我的申诉" :items="myAppeals" :page-size="50" :page-info="listPageInfo['my-appeals']" :request="api" path="/appeals/mine" :session="token" v-slot="{ pageItems }">
        <div v-for="appeal in pageItems" :key="'my-appeal-' + appeal.id" class="gov-row">
          <p>活动 #{{ appeal.activity_id ?? '—' }} <span class="badge">{{ appealStateText(appeal.state) }}</span></p>
          <p class="meta">提交：{{ fmtWeek(appeal.submitted_at) }}<span v-if="appeal.reviewed_at"> · 复核：{{ fmtWeek(appeal.reviewed_at) }}</span></p>
          <p v-if="appeal.reason" class="meta">理由：{{ appeal.reason }}</p>
        </div>
      </PagedList>
    </section>
    <div v-if="creditSub === 'complaints'" class="subpage-back-row"><button class="ghost" @click="closeCreditSub">← 返回我的信用</button></div>
    <section v-if="creditSub === 'complaints'" class="card" aria-labelledby="my-complaints-title">
      <h3 id="my-complaints-title">我的举报</h3>
      <p v-if="!myComplaints.length" class="meta">暂无举报记录。</p>
      <PagedList name="my-complaints" label="我的举报" :items="myComplaints" :page-size="50" :page-info="listPageInfo['my-complaints']" :request="api" path="/complaints/mine" :session="token" v-slot="{ pageItems }">
        <div v-for="complaint in pageItems" :key="'my-complaint-' + complaint.id" class="gov-row">
          <p><span v-if="complaint.activity_title">活动「{{ complaint.activity_title }}」</span><span v-if="complaint.subject_nickname"> 对象：{{ complaint.subject_nickname }}</span><span v-if="!complaint.activity_title && !complaint.subject_nickname">举报记录 #{{ complaint.id }}</span></p>
          <p class="meta">{{ complaint.category }} <span class="badge">{{ complaintStateText(complaint.state) }}</span></p>
          <p class="meta">提交：{{ fmtWeek(complaint.submitted_at) }}</p>
          <!-- DEF-024：本人未处理举报补充材料（PUT /complaints/{id}，evidence_ids；累计 ≤5 件）。 -->
          <template v-if="complaint.state === 'PENDING'">
            <button class="ghost" @click="toggleSupplement(complaint)">{{ supplementOpenId === complaint.id ? '收起补充材料' : '补充材料' }}</button>
            <div v-if="supplementOpenId === complaint.id" class="supplement-box">
              <p v-if="supplementLoading" class="meta">正在读取举报详情…</p>
              <template v-else-if="supplementDetail">
                <p class="meta">已关联附件 {{ (supplementDetail.evidence || []).length }} 件（同一案件累计最多 5 件）。</p>
                <p v-for="ev in (supplementDetail.evidence || [])" :key="'sup-ev-' + ev.id" class="meta">· {{ ev.original_name || ('附件 #' + ev.id) }}</p>
                <label class="field-label">上传补充材料（PNG/JPEG/PDF，单个 ≤5MB）</label>
                <input type="file" accept=".png,.jpg,.jpeg,.pdf,image/png,image/jpeg,application/pdf" @change="onSupplementFile" :disabled="supplementBusy || supplementUploading" />
                <p v-if="supplementUploading" class="meta">上传中…</p>
                <p v-for="up in supplementUploads" :key="'sup-up-' + up.id" class="meta">待提交：{{ up.original_name || ('附件 #' + up.id) }}</p>
                <button class="primary" :disabled="supplementBusy || !supplementUploads.length" @click="submitSupplement(complaint)">{{ supplementBusy ? '提交中…' : '提交补充材料' }}</button>
                <p v-if="supplementError" class="field-hint warn-hint" role="alert">{{ supplementError }}</p>
                <p v-if="supplementNotice" class="meta" role="status">{{ supplementNotice }}</p>
              </template>
            </div>
          </template>
        </div>
      </PagedList>
    </section>
  </section>
</template>
<script setup>
import { ref } from 'vue'
import { usePageContext } from './pageContext.js'
import PagedList from '../components/PagedList.vue'

const {
  api, apiBase, appealStateText, complaintStateText, credit, creditEntries, creditResultText,
  fmtWeek, listPageInfo, myAppeals, myComplaints, token,
} = usePageContext('MyActivitiesPage')

// 2026-12-12 拆页：流水/申诉/举报异类列表改入口行进子页，返回恢复滚动。
const creditSub = ref(null)
let creditScrollY = 0
function openCreditSub(name) { creditScrollY = window.scrollY; creditSub.value = name; requestAnimationFrame(() => window.scrollTo(0, 0)) }
function closeCreditSub() { creditSub.value = null; requestAnimationFrame(() => window.scrollTo(0, creditScrollY)) }

// DEF-024：本人未处理举报补充材料。先经 POST /evidence 上传（multipart file），
// 再调 PUT /complaints/{id} 传 evidence_ids 关联；同一案件累计最多 5 件。
const supplementOpenId = ref(null)
const supplementDetail = ref(null)
const supplementLoading = ref(false)
const supplementUploads = ref([])
const supplementUploading = ref(false)
const supplementBusy = ref(false)
const supplementError = ref('')
const supplementNotice = ref('')

async function toggleSupplement(complaint) {
  if (supplementOpenId.value === complaint.id) { supplementOpenId.value = null; return }
  supplementOpenId.value = complaint.id
  supplementDetail.value = null
  supplementUploads.value = []
  supplementError.value = ''
  supplementNotice.value = ''
  supplementLoading.value = true
  try {
    supplementDetail.value = await api('/complaints/' + complaint.id)
  } catch (e) { supplementError.value = (e && e.message) || '读取举报详情失败，请重试' }
  finally { supplementLoading.value = false }
}

async function uploadEvidenceFile(file) {
  const root = (apiBase.value.trim().replace(/\/$/, '') || '') + '/api/v1'
  const fd = new FormData()
  fd.append('file', file)
  const r = await fetch(root + '/evidence', { method: 'POST', headers: token.value ? { 'Authorization': 'Bearer ' + token.value } : {}, body: fd })
  const j = await r.json().catch(() => null)
  if (!r.ok || !j?.success) throw new Error((j && (j.message || j?.error?.message)) || '上传失败，请重试')
  if (!j.data || j.data.id == null) throw new Error('上传失败，请重试')
  return j.data
}

async function onSupplementFile(e) {
  const file = e.target.files && e.target.files[0]
  e.target.value = ''
  if (!file) return
  supplementError.value = ''
  supplementNotice.value = ''
  const okType = ['image/png', 'image/jpeg', 'application/pdf'].includes(file.type)
    || /\.(png|jpe?g|pdf)$/i.test(file.name)
  if (!okType) { supplementError.value = '仅支持 PNG、JPEG、PDF 文件'; return }
  if (file.size > 5 * 1024 * 1024) { supplementError.value = '文件不能超过 5MB'; return }
  const current = (supplementDetail.value?.evidence || []).length + supplementUploads.value.length
  if (current >= 5) { supplementError.value = '同一案件累计最多 5 件附件'; return }
  supplementUploading.value = true
  try {
    supplementUploads.value.push(await uploadEvidenceFile(file))
  } catch (err) { supplementError.value = (err && err.message) || '上传失败，请重试' }
  finally { supplementUploading.value = false }
}

async function submitSupplement(complaint) {
  if (supplementBusy.value || !supplementUploads.value.length) return
  supplementBusy.value = true
  supplementError.value = ''
  supplementNotice.value = ''
  try {
    const ids = supplementUploads.value.map(u => Number(u.id))
    supplementDetail.value = await api('/complaints/' + complaint.id, 'PUT', { evidence_ids: ids })
    supplementUploads.value = []
    supplementNotice.value = '补充材料已提交。'
  } catch (e) { supplementError.value = (e && e.message) || '提交失败，请重试' }
  finally { supplementBusy.value = false }
}
</script>

<style scoped>
.credit-card .credit-score { margin-block: 8px; font-size: 48px; line-height: 1.1; font-weight: 600; color: var(--ink); }
</style>
