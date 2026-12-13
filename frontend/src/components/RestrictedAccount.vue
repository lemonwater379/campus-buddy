<template>
  <section class="restricted-page">
    <div class="card">
      <h2>账号受限</h2>
      <p class="meta">可在此查看本人的决定、相关记录，提交申诉或恢复申请。</p>
      <p v-if="error" role="alert">{{ error }}</p>
      <p v-if="loading" role="status">正在读取账号状态…</p>
      <template v-if="status?.ban">
        <p>决定编号：{{ status.ban.decision_id }}</p>
        <p>封禁理由：{{ status.ban.reason }}</p>
        <p>封禁期限：{{ formatTime(status.ban.banned_at) }} 至 {{ formatTime(status.ban.expires_at) }}</p>
        <p v-if="status.decision">处理结果：{{ status.decision.result }}</p>
        <p v-if="status.decision?.appeal_until">申诉截止：{{ formatTime(status.decision.appeal_until) }}</p>
        <form @submit.prevent="submit">
          <label class="field-label" for="restricted-appeal-reason">申诉理由（1–2000 字）</label>
          <textarea id="restricted-appeal-reason" v-model="reason" maxlength="2000" required rows="4" :disabled="busy"></textarea>
          <button type="submit" class="primary" :disabled="busy || !reason.trim()">{{ busy ? '提交中…' : '提交本人决定申诉' }}</button>
        </form>
      </template>
      <p v-if="notice" role="status">{{ notice }}</p>
      <div class="restricted-actions">
        <button type="button" :disabled="loading || busy" @click="load">刷新账号状态</button>
        <button type="button" class="ghost" @click="$emit('recovery')">提交恢复 / 封禁复核申请</button>
        <button type="button" class="ghost" @click="$emit('logout')">退出登录</button>
      </div>
    </div>
    <div class="card">
      <h3>本人的申诉记录</h3>
      <p v-if="!appeals.length && !loading" class="meta">暂无申诉记录。</p>
      <PagedList name="restricted-appeals" label="本人申诉" :items="appeals" :page-info="appealInfo" :request="api" path="/appeals/mine" v-slot="{ pageItems }">
        <article v-for="item in pageItems" :key="item.id" class="restricted-record">
          <p>申诉 {{ item.id }} · {{ stateText(item.state) }} · {{ formatTime(item.submitted_at) }}</p>
          <p>{{ item.reason }}</p>
          <p v-if="item.review_note">审核意见：{{ item.review_note }}</p>
          <p v-if="item.result_decision">处理结果：{{ item.result_decision.result }}</p>
        </article>
      </PagedList>
      <h3>本人的举报记录</h3>
      <p v-if="!complaints.length && !loading" class="meta">暂无举报记录。</p>
      <PagedList name="restricted-complaints" label="本人举报" :items="complaints" :page-info="complaintInfo" :request="api" path="/complaints/mine" v-slot="{ pageItems }">
        <article v-for="item in pageItems" :key="item.id" class="restricted-record">
          <p>举报 {{ item.id }} · {{ stateText(item.state) }}</p><p>{{ item.reason }}</p>
        </article>
      </PagedList>
    </div>
    <!-- ST-11-07：受限账号本人历史只读入口（GET /my?type=HISTORY、/my/organized?type=HISTORY；只展示事实，无写操作）。 -->
    <div class="card">
      <h3>本人的参与历史</h3>
      <p class="meta">只读：仅展示你参加过的活动事实，不可在此报名、退出或签到。</p>
      <p v-if="!history.length && !loading" class="meta">暂无参与历史。</p>
      <PagedList name="restricted-history" label="本人参与历史" :items="history" :page-info="historyInfo" :request="api" path="/my?type=HISTORY&pageSize=50" v-slot="{ pageItems }">
        <article v-for="item in pageItems" :key="item.id" class="restricted-record">
          <p>{{ item.title }} · {{ formatTime(item.start_time) }}</p>
          <p class="meta">{{ item.location || '' }} · {{ historyStatusText(item) }}<span v-if="item.delisted"> · 已下架</span></p>
        </article>
      </PagedList>
      <h3>本人的发布历史</h3>
      <p class="meta">只读：仅展示你发布过的活动事实。</p>
      <p v-if="!organized.length && !loading" class="meta">暂无发布历史。</p>
      <PagedList name="restricted-organized" label="本人发布历史" :items="organized" :page-info="organizedInfo" :request="api" path="/my/organized?type=HISTORY&pageSize=50" v-slot="{ pageItems }">
        <article v-for="item in pageItems" :key="item.id" class="restricted-record">
          <p>{{ item.title }} · {{ formatTime(item.start_time) }}</p>
          <p class="meta">{{ item.location || '' }} · {{ organizedStatusText(item.status) }}<span v-if="item.delisted"> · 已下架</span></p>
        </article>
      </PagedList>
    </div>
  </section>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import PagedList from './PagedList.vue'
const props = defineProps({ api: { type: Function, required: true }, formatTime: { type: Function, required: true } })
const emit = defineEmits(['recovery', 'restored', 'logout'])
const status = ref(null), appeals = ref([]), complaints = ref([])
const appealInfo = ref(null), complaintInfo = ref(null)
const history = ref([]), organized = ref([])
const historyInfo = ref(null), organizedInfo = ref(null)
const loading = ref(false), busy = ref(false), error = ref(''), notice = ref(''), reason = ref('')
const stateText = state => ({ PENDING: '待审核', ACCEPTED: '已受理', APPROVED: '已批准', REJECTED: '已驳回', CLOSED: '已结案' }[state] || state)
// ST-11-07：历史只读展示的状态文案（仅本人事实，不含操作）。
const historyStatusText = item => {
  if (!item) return ''
  if (item.status === 'WITHDRAWN') return '已退出'
  if (item.status === 'EXPIRED') return '已过期'
  if (item.status === 'CANCELLED') return '已取消'
  if (item.status === 'FORMAL') return item.activity_status === 'ENDED' ? '已结束（正式成员）' : '正式成员'
  if (item.status === 'WAITING') return '候补中'
  if (item.status === 'INVITED') return '待确认'
  return item.status || ''
}
const organizedStatusText = s => ({ OPEN: '报名开放', READY: '即将开始', RUNNING: '进行中', ENDED: '已结束', CANCELLED: '已取消' }[s] || s || '')
async function load() {
  loading.value = true; error.value = ''
  try {
    const identity = await props.api('/me')
    if (!identity.user.restricted) { emit('restored', identity.user); return }
    const [current, ownAppeals, ownComplaints, ownHistory, ownOrganized] = await Promise.all([
      props.api('/me/restrictions'), props.api('/appeals/mine?pageSize=50'), props.api('/complaints/mine?pageSize=50'),
      props.api('/my?type=HISTORY&pageSize=50'), props.api('/my/organized?type=HISTORY&pageSize=50')
    ])
    status.value = current; appeals.value = ownAppeals.items || []; complaints.value = ownComplaints.items || []
    appealInfo.value = { ...ownAppeals, remote: true }; complaintInfo.value = { ...ownComplaints, remote: true }
    history.value = ownHistory.items || []; organized.value = ownOrganized.items || []
    historyInfo.value = { ...ownHistory, remote: true }; organizedInfo.value = { ...ownOrganized, remote: true }
  } catch (failure) { error.value = failure.message || '读取失败，请重试' }
  finally { loading.value = false }
}
async function submit() {
  if (busy.value || !reason.value.trim() || !status.value?.ban) return
  busy.value = true; error.value = ''; notice.value = ''
  try {
    await props.api('/appeals', 'POST', { decision_id: status.value.ban.decision_id, reason: reason.value.trim() })
    reason.value = ''; notice.value = '申诉已提交，可在下方查看处理状态。'; await load()
  } catch (failure) { error.value = failure.message || '提交失败，请重试' }
  finally { busy.value = false }
}
onMounted(load)
</script>

<style scoped>
.restricted-page { max-width: 760px; margin: 0 auto; }
.restricted-page textarea { box-sizing: border-box; width: 100%; margin-bottom: 12px; }
.restricted-page p { overflow-wrap: anywhere; }
.restricted-actions { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 16px; }
.restricted-record { border-top: 1px solid var(--line); padding: 8px 0; }
</style>
