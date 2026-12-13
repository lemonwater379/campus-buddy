<template>
  <component :is="group.collapsed ? 'details' : 'section'" v-for="group in groups" :key="group.key" :class="{ 'section-fold': group.collapsed }" v-bind="group.collapsed ? { open: group.items.some(row => String(row.id) === String(highlightPartId)) } : {}">
    <summary v-if="group.collapsed">{{ group.title }}（{{ group.items.length }}）</summary>
    <h3 v-else-if="group.title" class="subhead">{{ group.title }}</h3>
    <div class="grouped-list">
      <div v-for="row in group.items" :key="row.id" :data-part-id="row.id" tabindex="-1" class="activity-row card" :class="{ 'notif-target-card': highlightPartId === row.id }">
        <button type="button" class="activity-row-main" @click="openDetail(row.activity_id)">
          <span class="activity-row-title">{{ row.title }}</span>
          <span class="meta">{{ fmtWeek(row.start_time) }}<template v-if="row.end_time">–{{ fmtHM(row.end_time) }}</template></span>
          <span class="meta">{{ row.location }}</span>
          <span class="badge">{{ myStatusText(row) }}<template v-if="row.status === 'WAITING' && rankOf(row)"> · 第 {{ rankOf(row) }} 名</template></span>
          <ChevronRight class="activity-chevron" :size="20" aria-hidden="true" />
        </button>
        <div v-if="!history && row.status === 'INVITED' && !queueClosed(row)" class="invitation-row-info">
          <p v-if="row.invitation_expires_at" class="meta">请在 {{ fmtWeek(row.invitation_expires_at) }} 前确认<span v-if="inviteSecondsLeft(row.invitation_expires_at) !== undefined"> · {{ inviteSecondsLeft(row.invitation_expires_at) === null ? '邀请已过期' : '剩余 ' + inviteSecondsLeft(row.invitation_expires_at) + ' 秒' }}</span></p>
          <button v-if="row.invitation_id && inviteSecondsLeft(row.invitation_expires_at) !== null" type="button" class="primary activity-row-action" :disabled="invitationLocked(row.invitation_id)" @click="accept(row.invitation_id, { activityId: row.activity_id, title: row.title })">接受递补</button>
          <p class="hint">拒绝递补或放弃候补请进入详情；拒绝后将退出候补队列。</p>
        </div>
        <details v-if="history" :key="'my-history-' + row.id" class="participation-history my-card-history term-help" :open="myHistoryFor(row).open" @toggle="toggleMyHistory(row, $event)">
          <summary>参与轨迹 <span class="hint">仅自己可见</span></summary>
          <p class="hint">以下为历次参与事件，当前状态以卡片上方为准。</p>
          <p v-if="myHistoryFor(row).loading" role="status">正在读取参与记录…</p>
          <div v-else-if="myHistoryFor(row).error" role="alert"><p>{{ myHistoryFor(row).error }}</p><button type="button" class="ghost" @click="loadMyHistory(row)">重试读取记录</button></div>
          <PagedList v-else-if="myHistoryFor(row).items.length" :name="'my-part-history-' + row.id" label="本人参与事件" :items="myHistoryFor(row).items" :reset-key="row.id" :session="token" v-slot="{ pageItems: events, startIndex }">
            <ol :start="startIndex + 1"><li v-for="event in events" :key="event.id"><p><strong>{{ partEventTitle(event) }}</strong> · {{ fmtWeek(event.created_at) }}</p><p v-if="partEventTransition(event)" class="meta">{{ partEventTransition(event) }}</p><p v-if="partEventDetail(event)" class="hint">{{ partEventDetail(event) }}</p></li></ol>
          </PagedList>
          <p v-else-if="myHistoryFor(row).loaded">暂无参与事件记录。</p>
        </details>
      </div>
    </div>
  </component>
</template>

<script setup>
import { ChevronRight } from 'lucide-vue-next'
import PagedList from '../components/PagedList.vue'

const props = defineProps({ groups: Array, context: Object, history: Boolean })
const {
  accept, fmtHM, fmtWeek, highlightPartId, invitationLocked, inviteSecondsLeft, loadMyHistory,
  myHistoryFor, myStatusText, openDetail, partEventDetail, partEventTitle, partEventTransition,
  queueClosed, rankOf, toggleMyHistory, token,
} = props.context
</script>

<style scoped>
.invitation-row-info { padding: 0 16px 16px; }
.invitation-row-info p { margin-block: 8px; }
.my-card-history { margin: 0 16px 16px; }
</style>
