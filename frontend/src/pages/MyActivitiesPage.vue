<template>
  <section class="my-activities-page" aria-labelledby="my-activities-title">
    <div class="page-heading">
      <h2 id="my-activities-title">我的活动</h2>
      <details class="my-more-menu" @keydown.esc.stop.prevent="closeMyTools" @focusout="onMyToolsFocusOut">
        <summary class="tool-button ghost" aria-label="更多我的活动操作" title="更多我的活动操作"><MoreHorizontal aria-hidden="true" :size="20" /></summary>
        <div class="my-more-actions">
          <button type="button" class="ghost" @click="runMyTool($event, () => myTab = 'history')">查看历史</button>
          <button type="button" class="ghost" :disabled="myMoreBusy" @click="runMyTool($event, () => loadMy())">刷新我的活动</button>
          <button type="button" class="ghost" :disabled="orgMoreBusy" @click="runMyTool($event, () => loadOrganized())">刷新我发布的活动</button>
        </div>
      </details>
    </div>
    <div v-if="membershipNotice" class="card" role="status"><p>{{ membershipNotice.text }}</p><button class="ghost" :disabled="myMoreBusy" @click="refreshMembership(membershipNotice.activityId)">重新查询状态</button></div>
    <div class="segmented-control" role="group" aria-label="我的活动分类">
      <button v-for="tab in primaryTabs" :key="tab.key" type="button" :class="{ active: myTab === tab.key }" :aria-pressed="myTab === tab.key" @click="myTab = tab.key">{{ tab.label }}</button>
    </div>
    <section v-if="myTab === 'signed'" class="current-checkins" aria-labelledby="current-checkins-title">
      <h3 id="current-checkins-title" class="subhead">当前可签到</h3>
      <div v-if="currentCheckins.length" class="grouped-list">
        <div v-for="entry in currentCheckins" :key="'checkin-' + entry.row.id" class="activity-row">
          <button type="button" class="activity-row-main" @click="openDetail(entry.row.activity_id)">
            <span class="activity-row-title">{{ entry.row.title }}</span>
            <span class="meta">{{ fmtWeek(entry.row.start_time) }}<template v-if="entry.row.end_time">–{{ fmtHM(entry.row.end_time) }}</template></span>
            <span class="meta">{{ entry.row.location }}</span>
            <span class="badge">待签到</span>
            <ChevronRight class="activity-chevron" :size="20" aria-hidden="true" />
          </button>
          <button type="button" class="primary activity-row-action" @click="doCheckin(entry.detail)">签到</button>
        </div>
      </div>
      <p v-else-if="!checkinError" class="meta" role="status">{{ checkinLoading ? '正在核对签到状态…' : '当前没有需要签到的活动。' }}</p>
      <div v-if="checkinError" role="alert"><p class="meta">{{ checkinError }}</p><button type="button" class="ghost" :disabled="checkinLoading" @click="refreshCheckins">重试核对签到</button></div>
    </section>
    <div v-if="myTab === 'organized'">
      <div v-if="orgError" class="card load-error"><p>我发布的活动加载失败，请稍后重试</p><button class="primary" :disabled="orgMoreBusy" @click="loadOrganized(orgRetryAppend)">重试</button></div>
      <PagedList name="my-organized" label="我发布的活动" :items="organizedUpcoming" :page-size="50" :load-more="loadMoreOrganized" :has-more="orgHasMore" :busy="orgMoreBusy" :source-page="orgPage" :page-info="listPageInfo.org" :session="token" :reset-key="listEpoch.org" v-slot="{ pageItems }">
        <component :is="group.collapsed ? 'details' : 'section'" v-for="group in dateGroups(pageItems)" :key="group.key" :class="{ 'section-fold': group.collapsed }">
          <summary v-if="group.collapsed">{{ group.title }}（{{ group.items.length }}）</summary>
          <h3 v-else class="subhead">{{ group.title }}</h3>
          <div class="grouped-list">
            <div v-for="activity in group.items" :key="activity.id" class="activity-row card">
              <button type="button" class="activity-row-main" @click="openDetail(activity.id)">
                <span class="activity-row-title">{{ activity.title }} <span class="activity-no">#{{ activity.id }}</span></span>
                <span class="meta">{{ fmtWeek(activity.start_time) }}<template v-if="activity.end_time">–{{ fmtHM(activity.end_time) }}</template></span>
                <span class="meta">{{ activity.location }}</span>
                <span class="badge">{{ statusLabel(activity) || '报名中' }}</span>
                <ChevronRight class="activity-chevron" :size="20" aria-hidden="true" />
              </button>
              <button type="button" class="ghost activity-row-action" @click="openRoster(activity.id)">查看名单</button>
            </div>
          </div>
        </component>
      </PagedList>
      <p v-if="orgMoreBusy && !organizedUpcoming.length" class="meta" role="status">正在读取我发布的活动…</p>
      <div v-if="!organizedUpcoming.length && !orgError && !orgMoreBusy" class="meta"><p>暂无进行中或即将开始的活动。</p><button class="ghost" @click="go('publish')">去发布活动</button></div>
      <details v-if="organizedHistory.length" class="section-fold">
        <summary>已结束与已取消的发布记录（{{ organizedHistory.length }}）</summary>
        <div class="grouped-list">
          <div v-for="activity in organizedHistory" :key="'past-org-' + activity.id" class="activity-row">
            <button type="button" class="activity-row-main" @click="openDetail(activity.id)"><span class="activity-row-title">{{ activity.title }}</span><span class="meta">{{ fmtWeek(activity.start_time) }}</span><span class="meta">{{ activity.location }}</span><span class="badge">{{ statusLabel(activity) || '已结束' }}</span><ChevronRight class="activity-chevron" :size="20" aria-hidden="true" /></button>
            <button v-if="activity.status !== 'CANCELLED'" type="button" class="ghost activity-row-action" @click="openRoster(activity.id)">查看名单</button>
          </div>
        </div>
      </details>
    </div>
    <div v-else-if="myTab !== 'history'">
      <div v-if="myTab === 'waiting' && acceptSuccess" class="card"><h3 class="card-title">✓ 已接受递补，成为正式成员</h3><p class="meta">活动「{{ acceptSuccess.title }}」已在「已报名」中。</p><button class="ghost" @click="goSignedFromAccept()">查看我报名的活动</button></div>
      <div v-if="myTab === 'waiting' && notifInviteMissing" class="card" role="status"><h3 class="card-title">{{ notifInviteMissing.notification?.type === '候补' ? (notifInviteMissing.error ? '暂时无法查询这条候补记录' : '暂未找到这条候补记录') : (notifInviteMissing.error ? '暂时无法查询这条通知的目标' : '这条邀请已处理或已失效') }}</h3><p class="meta">{{ notifInviteMissing.notification?.type === '候补' ? ((notifInviteMissing.notification.read_at ? '' : '通知仍保留未读。') + '你可以重新查询，或查看原活动确认当前报名状态。') : (notifInviteMissing.error ? '读取失败不代表邀请失效，请重新查询或查看原活动。' : '当前没有对应的有效邀请；旧通知不会替你接受或拒绝新的邀请。') }}</p><button v-if="notifInviteMissing.error" class="ghost" @click="viewWaitingFromNotif(notifInviteMissing.notification)">重新查询通知目标</button><button class="ghost" @click="openDetail(notifInviteMissing.activityId)">查看原活动详情</button></div>
      <div v-if="myError" class="card load-error"><p>我的活动加载失败，请稍后重试</p><button class="primary" :disabled="myMoreBusy" @click="loadMy(myRetryAppend)">重试</button></div>
      <PagedList :key="myTab" ref="myListPager" :stable-order="myTab === 'waiting'" :name="'my-' + myTab" label="我的活动" :items="myTab === 'waiting' ? myWaitingGroups.flatMap(group => group.items) : visibleParticipations" :page-size="50" :load-more="loadMoreMy" :has-more="myHasMore" :busy="myMoreBusy" :source-page="myPage" :page-info="listPageInfo.my" :session="token" :reset-key="listEpoch.my" v-slot="{ pageItems }">
        <template v-if="myTab === 'waiting'">
          <template v-for="group in waitingGroups(pageItems)" :key="group.key">
            <h3 class="subhead">{{ group.title }}</h3>
            <MyActivityRows :groups="dateGroups(group.items, group.key === 'invited')" :context="context" />
          </template>
        </template>
        <MyActivityRows v-else :groups="dateGroups(pageItems.filter(row => !currentCheckins.some(entry => entry.row.id === row.id)))" :context="context" />
      </PagedList>
      <p v-if="myMoreBusy && !visibleParticipations.length" class="meta" role="status">正在读取我的活动…</p>
      <p v-if="!visibleParticipations.length && !myError && !myMoreBusy" class="meta">{{ myEmptyText }}</p>
      <button v-if="!visibleParticipations.length && !myError && !myMoreBusy" class="ghost" @click="go('hall')">去大厅</button>
    </div>
    <details class="section-fold my-history-fold" :open="myTab === 'history'" @toggle="toggleHistory">
      <summary>历史活动</summary>
      <template v-if="myTab === 'history'">
        <div v-if="myError" class="card load-error"><p>我的活动加载失败，请稍后重试</p><button class="primary" :disabled="myMoreBusy" @click="loadMy(myRetryAppend)">重试</button></div>
        <PagedList ref="myListPager" name="my-history" label="历史活动" :items="myFiltered" :page-size="50" :load-more="loadMoreMy" :has-more="myHasMore" :busy="myMoreBusy" :source-page="myPage" :page-info="listPageInfo.my" :session="token" :reset-key="listEpoch.my" v-slot="{ pageItems }">
          <MyActivityRows :groups="[{ key: 'history', title: '', items: pageItems }]" :context="context" history />
        </PagedList>
        <p v-if="!myFiltered.length && !myError && !myMoreBusy" class="meta">暂无历史记录。</p>
        <p class="hint my-history-explanation">活动结束、取消或你退出后，参与记录会出现在这里；放弃候补和邀请过期也会保留记录。</p>
      </template>
    </details>
  </section>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { ChevronRight, MoreHorizontal } from 'lucide-vue-next'
import { usePageContext } from './pageContext.js'
import { parseShanghai } from '../utils/time.js'
import PagedList from '../components/PagedList.vue'
import MyActivityRows from './MyActivityRows.vue'

const context = usePageContext('MyActivitiesPage')
const {
  acceptSuccess, api, fmtHM, fmtWeek, go, goSignedFromAccept, listEpoch, listPageInfo,
  loadMoreMy, loadMoreOrganized, loadMy, loadOrganized, membershipNotice, myEmptyText, myError,
  myFiltered, myHasMore, myListPager, myMoreBusy, myPage, myRetryAppend, myTab, myWaitingGroups,
  notifInviteMissing, openDetail, openRoster, orgError, orgHasMore, orgMoreBusy, orgPage,
  orgRetryAppend, organized, refreshMembership, statusLabel, token, user, viewWaitingFromNotif,
} = context
const { calibratedNow, doCheckin } = usePageContext('ActivityDetailPage')
const primaryTabs = [{ key: 'signed', label: '已报名' }, { key: 'waiting', label: '候补' }, { key: 'organized', label: '我发布' }]
const clock = ref(calibratedNow())
const timer = setInterval(() => { clock.value = calibratedNow() }, 1000)
const checkinDetails = ref({})
const checkinLoading = ref(false)
const checkinError = ref('')
let checkinGeneration = 0

function finished(activity) {
  return ['ENDED', 'CANCELLED'].includes(activity.activity_status || activity.status)
    || (Number.isFinite(parseShanghai(activity.end_time)) && parseShanghai(activity.end_time) <= clock.value)
}
const organizedUpcoming = computed(() => organized.value.filter(activity => !finished(activity)))
const organizedHistory = computed(() => organized.value.filter(finished))
const visibleParticipations = computed(() => myFiltered.value)
function checkinWindowOpen(activity) {
  const start = parseShanghai(activity.start_time), end = parseShanghai(activity.end_time)
  return (activity.activity_status || activity.status) === 'RUNNING'
    && Number.isFinite(start) && Number.isFinite(end)
    && clock.value >= start - 15 * 60000 && clock.value < Math.min(start + 30 * 60000, end)
}
const checkinCandidates = computed(() => myFiltered.value.filter(row => row.status === 'FORMAL' && checkinWindowOpen(row)))
const currentCheckins = computed(() => myTab.value === 'signed' ? visibleParticipations.value.flatMap(row => {
  const detail = checkinDetails.value[row.activity_id]
  return detail && checkinWindowOpen(detail) && detail.my_status === 'FORMAL' && !detail.my_checkin
    ? [{ row, detail }] : []
}) : [])

async function refreshCheckins() {
  const generation = ++checkinGeneration, session = token.value, owner = user.value?.id
  checkinDetails.value = {}
  checkinLoading.value = false
  checkinError.value = ''
  if (!session || myTab.value !== 'signed') return
  const candidates = checkinCandidates.value
  if (!candidates.length) return
  checkinLoading.value = true
  const results = await Promise.all(candidates.map(async row => {
    try {
      const detail = await api('/activities/' + row.activity_id)
      return String(detail?.activity_id || detail?.id) === String(row.activity_id) ? [row.activity_id, detail] : null
    } catch (_) { return null }
  }))
  if (generation !== checkinGeneration || session !== token.value || owner !== user.value?.id) return
  checkinDetails.value = Object.fromEntries(results.filter(Boolean))
  checkinError.value = results.some(result => !result) ? '部分活动的签到状态暂无法核对，请重试。' : ''
  checkinLoading.value = false
}
watch(() => JSON.stringify([token.value, user.value?.id, myTab.value, listEpoch.value.my,
  checkinCandidates.value.map(row => [row.activity_id, row.status, row.activity_status, row.start_time, row.end_time])]), refreshCheckins, { immediate: true })

function dateGroups(items, revealAll = false) {
  const today = new Date(clock.value + 8 * 3600000).toISOString().slice(0, 10)
  const tomorrow = new Date(clock.value + 8 * 3600000 + 86400000).toISOString().slice(0, 10)
  const groups = new Map()
  for (const item of items) {
    const date = String(item.start_time || '').slice(0, 10)
    const key = (item.activity_status || item.status) === 'RUNNING' && date < today ? today : date
    if (!groups.has(key)) groups.set(key, { key, title: key === today ? '今天' : key === tomorrow ? '明天' : key || '时间待确认', collapsed: key !== today && !revealAll, items: [] })
    groups.get(key).items.push(item)
  }
  return [...groups.values()].sort((first, second) => first.key.localeCompare(second.key))
}
function waitingGroups(items) {
  return myWaitingGroups.value.map(group => ({ ...group, items: group.items.filter(row => items.includes(row)) })).filter(group => group.items.length)
}
function toggleHistory(event) {
  if (event.target.open) myTab.value = 'history'
  else if (myTab.value === 'history') myTab.value = 'signed'
}
function closeMyTools(event) {
  const menu = event.currentTarget.closest('details')
  menu.open = false
  menu.querySelector('summary')?.focus()
}
function runMyTool(event, action) {
  closeMyTools(event)
  action()
}
function onMyToolsFocusOut(event) {
  if (!event.currentTarget.contains(event.relatedTarget)) event.currentTarget.open = false
}
onUnmounted(() => { clearInterval(timer); checkinGeneration++ })
</script>

<style scoped>
.my-more-menu { position: relative; }
.my-more-menu > summary { list-style: none; display: grid; place-items: center; cursor: pointer; }
.my-more-menu > summary::-webkit-details-marker { display: none; }
.my-more-actions { position: absolute; top: calc(100% + 8px); right: 0; z-index: 10; display: grid; min-width: 200px; padding: 8px; border: 1px solid var(--line); border-radius: 16px; background: var(--paper); box-shadow: 0 8px 24px #0001; }
.my-more-actions button { text-align: left; white-space: nowrap; }
.current-checkins { margin-block: 24px; }
.my-history-fold { margin-top: 24px; }
</style>
