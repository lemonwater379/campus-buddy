<template>
  <section class="card roster-page" aria-labelledby="roster-title">
      <div class="roster-page-head">
        <div>
          <p class="roster-eyebrow">组织者管理 · 报名名单</p>
          <h2 id="roster-title">{{ rosterActivity ? rosterActivity.title : '活动名单' }}</h2>
        </div>
        <button class="ghost" @click="go('my')">← 返回我的活动</button>
      </div>
      <p v-if="rosterLoading" class="meta" role="status">正在读取名单…</p>
      <div v-if="rosterError" class="load-error" role="alert"><p>{{ rosterError }}</p><button class="ghost" :disabled="rosterLoading" @click="refreshRoster">重新读取名单</button></div>
      <div v-if="rosterActivity && rosterActivity.roster">
        <dl class="roster-overview">
          <div><dt>活动阶段</dt><dd>{{ statusLabel(rosterActivity) || '报名中' }}</dd></div>
          <div><dt>报名截止</dt><dd>{{ fmtWeek(rosterActivity.deadline) || '—' }}</dd></div>
          <div><dt>容量</dt><dd>{{ rosterActivity.capacity ?? '—' }} 人</dd></div>
        </dl>
        <div v-show="!rosterSub" class="segmented-control roster-content-tabs" role="tablist" aria-label="组织者活动管理" @keydown="onTabKey">
          <button id="roster-content-list" type="button" role="tab" :aria-selected="rosterTab === 'list'" :tabindex="rosterTab === 'list' ? 0 : -1" aria-controls="roster-list-panel" :class="{ active: rosterTab === 'list' }" @click="rosterTab = 'list'">名单</button>
          <button id="roster-content-messages" type="button" role="tab" :aria-selected="rosterTab === 'messages'" :tabindex="rosterTab === 'messages' ? 0 : -1" aria-controls="roster-messages-panel" :class="{ active: rosterTab === 'messages' }" @click="rosterTab = 'messages'">留言</button>
        </div>
        <div v-show="rosterTab === 'list' || rosterSub === 'attendance'" id="roster-list-panel" role="tabpanel" aria-labelledby="roster-content-list">
        <OrganizerRoster v-show="!rosterSub" :state="rosterState" :refreshing="rosterLoading" :user-id="user.id" :invitations="rosterActivity.pending_invitations || []" :locked="cardActionLocked(rosterActivity.activity_id || rosterActivity.id)" @retry="loadStandaloneRoster" @refresh="refreshRoster" @tab="type => rosterState.tab = type" @page="changeStandaloneRosterPage" @remove="row => removeMember(row, rosterActivity.activity_id || rosterActivity.id)" />
        <nav v-if="rosterActivity.status === 'ENDED' && !rosterSub" class="detail-entry-list" aria-label="组织者更多功能">
          <button type="button" class="detail-entry" @click="openRosterSub('attendance')"><span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><path d="m9 11 3 3L22 4"/></svg></span><span class="detail-entry-main"><span class="detail-entry-title">出勤核对</span><span class="detail-entry-sub">{{ attendanceLoaded ? attendanceRows.length + ' 条出勤记录' : '活动结束后 24 小时内核对' }}</span></span><span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span></button>
        </nav>
        <div v-if="rosterSub === 'attendance'" class="detail-subpage">
          <button class="ghost" @click="closeRosterSub">← 返回名单</button>
          <div class="card-head detail-sub-head"><h3>出勤核对</h3><p class="hint detail-sub-context">{{ rosterActivity.title }}</p></div>
          <p v-if="attendanceBusy" class="meta" role="status">正在读取出勤记录…</p>
          <div v-if="attendanceError" class="load-error" role="alert"><p>{{ attendanceError }}</p><button type="button" class="ghost" :disabled="attendanceBusy" @click="readAttendance">重试读取出勤记录</button></div>
          <PagedList name="roster-attendance" label="出勤核对名单" :items="attendanceRows" :reset-key="rosterActivity.activity_id || rosterActivity.id" v-slot="{ pageItems }">
            <div v-for="attendance in pageItems" :key="attendance.user_id" class="attendance-row">
              <span>{{ attendance.nickname }}：{{ attendance.checkin_at ? ('签到 ' + fmtWeek(attendance.checkin_at)) : '未签到' }}</span>
              <span v-if="isOwnAttendance(attendance)" class="hint">出勤：{{ attResultLabel(attendance.result) }}；组织者本人的出勤由管理员核对。</span>
              <template v-else>
              <select v-model="attendance._result" :aria-label="attendance.nickname + '的出勤结论'" :disabled="!!attendance.finalized_at">
                <option value="PRESENT">到场</option><option value="ABSENT_VERIFIED">核实缺席</option><option value="EXEMPT">豁免</option><option value="UNVERIFIED">未核实</option>
              </select>
              <input v-model="attendance._evidence" :aria-label="attendance.nickname + '的出勤核对依据'" placeholder="依据（覆盖签到/更正时必填）" :disabled="!!attendance.finalized_at" />
              <button type="button" class="ghost" :disabled="!!attendance.finalized_at || savingAttendanceId === attendance.user_id || attendanceBusy" @click="saveRosterAttendance(attendance)">保存</button>
              </template>
              <span v-if="attendance.finalized_at" class="hint">已定版</span>
            </div>
          </PagedList>
          <p v-if="attendanceLoaded && !attendanceBusy && !attendanceError && !attendanceRows.length" class="meta">暂无出勤记录。</p>
          <p class="hint">核对期为活动结束后 24 小时；把有签到改判缺席、无签到改判到场或更正已有结论时必须填写依据。</p>
        </div>
        </div>
        <div v-show="rosterTab === 'messages'" id="roster-messages-panel" role="tabpanel" aria-labelledby="roster-content-messages">
        <div v-if="rosterActivity.messages">
          <h4>收到的留言</h4>
          <PagedList name="roster-messages" label="名单页收到的留言" :items="rosterActivity.messages" :reset-key="rosterActivity.activity_id || rosterActivity.id" v-slot="{ pageItems }">
          <div v-for="m in pageItems" :key="'rm-' + m.id" class="message-item">
            <p><b>{{ m.sender_nickname }}</b>　<span class="nowrap">{{ fmtWeek(m.created_at) }}</span></p>
            <p>{{ m.content }}</p>
            <p v-if="m.reply" class="hint">你的回复（{{ fmtWeek(m.reply.created_at) }}）：{{ m.reply.content }}</p>
            <template v-else-if="rosterActivity.status !== 'CANCELLED'">
              <input v-model="replyDrafts[m.id]" :aria-label="'回复' + m.sender_nickname + '的留言'" placeholder="回一条（仅留言人可见）" maxlength="200" />
              <button class="ghost" @click="replyMessage(rosterActivity.activity_id || rosterActivity.id, m.id)">回复</button>
            </template>
          </div>
          </PagedList>
          <p v-if="!rosterActivity.messages.length" class="meta">暂无留言。</p>
        </div>
        </div>
      </div>
    </section>
</template>

<script setup>
import { onUnmounted, ref, watch } from 'vue'
import { usePageContext } from './pageContext.js'
import OrganizerRoster from '../components/OrganizerRoster.vue'
import PagedList from '../components/PagedList.vue'
import { pagedItems } from '../utils/pagination.js'

const {
  cardActionLocked, changeStandaloneRosterPage, fmtWeek, go, loadStandaloneRoster, refreshStandaloneRoster,
  removeMember, replyDrafts, replyMessage, rosterActivity, rosterError, rosterLoading, rosterState,
  statusLabel, user, view,
} = usePageContext('OrganizerRosterPage')
const { api, attResultLabel, saveAttendance, savingAttendanceId, token } = usePageContext('ActivityDetailPage')
const rosterTab = ref('list')
// 2026-12-12 拆页：出勤核对（低频）改入口行进子页；名单/留言已页签切换不拆。
const rosterSub = ref(null)
let rosterScrollY = 0
function openRosterSub(name) {
  rosterScrollY = window.scrollY
  rosterSub.value = name
  if (name === 'attendance' && !attendanceLoaded.value && !attendanceBusy.value) void readAttendance()
  requestAnimationFrame(() => window.scrollTo(0, 0))
}
function closeRosterSub() { rosterSub.value = null; requestAnimationFrame(() => window.scrollTo(0, rosterScrollY)) }
const attendanceRows = ref([])
const attendanceBusy = ref(false)
const attendanceLoaded = ref(false)
const attendanceError = ref('')
let attendanceSequence = 0

watch([() => rosterActivity.value?.activity_id || rosterActivity.value?.id, token], () => {
  attendanceSequence++
  rosterTab.value = 'list'
  rosterSub.value = null
  attendanceRows.value = []
  attendanceLoaded.value = false
  attendanceBusy.value = false
  attendanceError.value = ''
})
onUnmounted(() => { attendanceSequence++ })

function onTabKey(event) {
  const buttons = [...event.currentTarget.querySelectorAll('[role="tab"]')]
  let index = buttons.indexOf(event.target)
  if (index < 0) return
  if (event.key === 'ArrowRight' || event.key === 'ArrowLeft') index = (index + 1) % buttons.length
  else if (event.key === 'Home') index = 0
  else if (event.key === 'End') index = buttons.length - 1
  else return
  event.preventDefault()
  buttons[index].click()
  buttons[index].focus()
}

function isOwnAttendance(attendance) {
  return String(attendance.user_id) === String(user.value?.id)
}

async function refreshRoster() {
  const activityId = rosterActivity.value?.activity_id || rosterActivity.value?.id
  const session = token.value
  attendanceSequence++
  attendanceLoaded.value = false
  attendanceBusy.value = false
  attendanceError.value = ''
  await refreshStandaloneRoster()
  if (session === token.value && view.value === 'roster' && rosterSub.value === 'attendance'
    && String(rosterActivity.value?.activity_id || rosterActivity.value?.id) === String(activityId)) await readAttendance()
}

async function readAttendance() {
  const activity = rosterActivity.value
  if (!activity?.roster || activity.status !== 'ENDED' || attendanceBusy.value) return
  const activityId = activity.activity_id || activity.id
  const session = token.value
  const owner = user.value?.id
  const sequence = ++attendanceSequence
  const current = () => sequence === attendanceSequence && token.value === session && user.value?.id === owner
    && view.value === 'roster' && rosterActivity.value?.roster
    && String(rosterActivity.value.activity_id || rosterActivity.value.id) === String(activityId)
  attendanceBusy.value = true
  attendanceError.value = ''
  try {
    const response = await api('/activities/' + activityId + '/attendance')
    if (!current()) return
    const drafts = new Map(attendanceRows.value.map(attendance => [String(attendance.user_id), attendance]))
    attendanceRows.value = pagedItems(response).map(attendance => {
      const draft = drafts.get(String(attendance.user_id))
      const retainDraft = draft && !attendance.finalized_at
        && (draft._result !== (draft.result || 'UNVERIFIED') || Boolean(draft._evidence?.trim()))
      return { ...attendance, _result: retainDraft ? draft._result : (attendance.result || 'UNVERIFIED'), _evidence: retainDraft ? draft._evidence || '' : '' }
    })
    attendanceLoaded.value = true
  } catch (error) {
    if (current()) attendanceError.value = '出勤记录读取失败，请重试。'
  } finally { if (current()) attendanceBusy.value = false }
}

async function saveRosterAttendance(attendance) {
  const activity = rosterActivity.value
  if (!activity?.roster || activity.status !== 'ENDED' || view.value !== 'roster' || isOwnAttendance(attendance)) return
  const activityId = activity.activity_id || activity.id
  const session = token.value
  await saveAttendance(activityId, attendance)
  if (session === token.value && view.value === 'roster'
    && String(rosterActivity.value?.activity_id || rosterActivity.value?.id) === String(activityId)) await readAttendance()
}
</script>

<style scoped>
.roster-content-tabs { margin: 16px 0; }
.attendance-row { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 16px 0; border-bottom: 1px solid var(--line); }
.attendance-row span:first-child { flex: 1 1 240px; }
.attendance-row select, .attendance-row input { flex: 1 1 180px; min-width: 0; margin: 0; min-height: 44px; }
</style>
