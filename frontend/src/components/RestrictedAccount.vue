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
  </section>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import PagedList from './PagedList.vue'
const props = defineProps({ api: { type: Function, required: true }, formatTime: { type: Function, required: true } })
const emit = defineEmits(['recovery', 'restored', 'logout'])
const status = ref(null), appeals = ref([]), complaints = ref([])
const appealInfo = ref(null), complaintInfo = ref(null)
const loading = ref(false), busy = ref(false), error = ref(''), notice = ref(''), reason = ref('')
const stateText = state => ({ PENDING: '待审核', ACCEPTED: '已受理', APPROVED: '已批准', REJECTED: '已驳回', CLOSED: '已结案' }[state] || state)
async function load() {
  loading.value = true; error.value = ''
  try {
    const identity = await props.api('/me')
    if (!identity.user.restricted) { emit('restored', identity.user); return }
    const [current, ownAppeals, ownComplaints] = await Promise.all([
      props.api('/me/restrictions'), props.api('/appeals/mine?pageSize=50'), props.api('/complaints/mine?pageSize=50')
    ])
    status.value = current; appeals.value = ownAppeals.items || []; complaints.value = ownComplaints.items || []
    appealInfo.value = { ...ownAppeals, remote: true }; complaintInfo.value = { ...ownComplaints, remote: true }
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
.restricted-record { border-top: 1px solid var(--border, #ddd); padding: 8px 0; }
</style>
