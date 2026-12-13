<template>
  <section class="notifications-page" aria-labelledby="notifications-title">
      <div class="page-heading">
        <h2 id="notifications-title" class="subhead">通知</h2>
      </div>
      <p v-if="notifs.length" class="meta notif-page-summary">{{ notifPageSummary }}</p>
      <div class="notif-filter">
        <div class="notif-filter-left">
          <div class="notif-tabs segmented-control" role="tablist" aria-label="通知筛选" @keydown="onNotificationTabKeydown">
            <button type="button" role="tab" :aria-selected="notifFilter==='all'" :tabindex="notifFilter==='all' ? 0 : -1" :class="{active: notifFilter==='all'}" @click="notifFilter='all'">全部（{{ notifTotal }}）</button>
            <button type="button" role="tab" :aria-selected="notifFilter==='unread'" :tabindex="notifFilter==='unread' ? 0 : -1" :class="{active: notifFilter==='unread'}" @click="notifFilter='unread'">未读（{{ unread }}）</button>
          </div>
          <div ref="notifTypeMenuRoot" class="notif-type-filter" @focusout="onNotifTypeFocusOut">
            <button ref="notifTypeBtn" type="button" class="ghost tool-button notif-type-toggle" :class="{ active: notifType !== '' }" aria-label="更多通知操作" :title="'更多通知操作，当前类型：' + notifTypeLabel" aria-describedby="notif-type-description" :aria-expanded="notifTypeMenuOpen" aria-controls="notif-type-options" @click="toggleNotifTypeMenu">
              <MoreHorizontal :size="20" :stroke-width="1.75" aria-hidden="true" />
              <span v-if="notifType !== ''" class="notif-type-dot" aria-hidden="true"></span>
            </button>
            <span id="notif-type-description" class="sr-only">当前通知类型：{{ notifTypeLabel }}</span>
            <div v-show="notifTypeMenuOpen" id="notif-type-options" class="user-menu-pop notif-type-pop" :style="notifTypeMenuPlacement" role="group" aria-label="通知操作与类型筛选">
              <button type="button" :disabled="notifMoreBusy" @click="loadNotif(); closeNotifTypeMenu()">刷新通知</button>
              <p class="meta">筛选通知类型</p>
              <button v-for="g in NOTIF_TYPE_GROUPS" :key="g.key" type="button" :aria-pressed="notifType===g.key" @click="setNotifType(g.key); closeNotifTypeMenu()">
                <span>{{ g.label }}</span><Check v-if="notifType===g.key" :size="18" aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>
        <span v-if="notifs.length" class="notif-toolbar-actions">
          <button class="ghost notif-clear-read" :disabled="notifDeleteBusy" @click="clearReadNotifs">清空已读</button>
          <button class="ghost notif-readall" @click="readAll">全部标为已读</button>
        </span>
      </div>
      <!-- 任务 4（2026-11-18）：通知加载失败就地提示，不弹全局红字、也不显示空态。 -->
      <div v-if="notifError" class="card load-error">
        <p>通知加载失败，请稍后重试</p>
        <button class="primary" @click="loadNotif(notifFailedPage || notifPage || 1)">重试</button>
      </div>
      <div ref="notifListRoot" class="paged-list" data-list="notifications">
      <section v-for="section in notificationTypeSections" :key="section.key" class="notification-type-group" :aria-labelledby="'notification-type-' + section.key">
      <h3 :id="'notification-type-' + section.key" class="grouped-heading">{{ section.label }}<span class="meta">{{ section.groups.length }} 组</span></h3>
      <div class="grouped-list">
      <div v-for="g in section.groups" :key="g.key" class="card notif-row notif-card" :class="{'notif-unread': groupHasUnread(g)}" @click="readOne(g.latest)">
        <div class="notif-badge-row">
          <span class="badge badge-type" :class="{'badge-type-accent': g.latest.type === '邀请'}">{{ notifTypeText(notifGroupType(g.latest)) }}</span>
          <span v-if="g.count > 1" class="notif-group-count">· 共 {{ g.count }} 条</span>
          <span class="notif-state">
            <template v-if="groupHasUnread(g)"><span class="notif-dot" aria-hidden="true"></span><span class="unread">未读</span></template>
            <span v-else class="notif-read-text">已读</span>
          </span>
          <button type="button" class="ghost tool-button notif-delete-btn" :disabled="notifDeleteBusy"
            :aria-label="g.count > 1 ? '删除这组通知（共 ' + g.count + ' 条）' : '删除这条通知'"
            @click.stop="deleteNotifGroup(g)">
            <Trash2 :size="20" :stroke-width="1.75" aria-hidden="true" />
          </button>
        </div>
        <p class="notif-summary"><button type="button" class="notif-read-button" :aria-label="(g.latest.read_at ? '通知：' : '标为已读：') + g.latest.content" @click.stop="readOne(g.latest)">{{ g.latest.content }}</button></p>
        <p v-if="notifHasRank(g.latest)" class="meta notif-rank-note">以上名次是发这条通知时的，最新排名请点「查看当前排名」。</p>
        <div v-if="inviteCountdownText(g.latest) !== undefined" class="notif-keytime">
          <span class="cd-chip" :class="[notifCdClass(g.latest), { 'is-terminal': ['已接受', '已拒绝'].includes(inviteCountdownText(g.latest)) }]">{{ inviteCountdownText(g.latest) }}</span>
        </div>
        <p v-if="g.count > 1" class="meta notif-fold-note">同一活动 30 分钟内还有 {{ g.count - 1 }} 条同类通知，已折叠为最新一条。</p>
        <button v-if="g.count > 1" class="ghost notif-fold-toggle" @click.stop="toggleGroup(g.key)">{{ expandedGroups.has(g.key) ? '收起折叠的通知' : '展开被折叠的 ' + (g.count - 1) + ' 条' }}</button>
        <div v-if="expandedGroups.has(g.key)" class="notif-fold-list">
          <PagedList name="notif-fold" label="折叠通知" :items="g.items" v-slot="{ pageItems: foldedItems, startIndex }">
          <div v-for="(n, i) in foldedItems" :key="'fold-' + n.id" class="notif-fold-row">
            <button type="button" class="notif-fold-item" :aria-label="(n.read_at ? '通知：' : '标为已读：') + n.content" @click.stop="readOne(n)">
              <span v-if="!n.read_at" class="notif-dot" aria-hidden="true"></span>
              <span class="notif-fold-text">{{ notifTypeText(notifGroupType(n)) }}　第 {{ startIndex + i + 1 }} 条　{{ n.content }}<span v-if="notifHasRank(n)" class="meta">（发通知时的名次）</span></span>
              <span class="notif-fold-time nowrap">{{ fmtWeekSeconds(n.created_at) }}</span>
            </button>
            <button type="button" class="ghost tool-button notif-delete-btn" :disabled="notifDeleteBusy"
              :aria-label="'删除这条通知（第 ' + (startIndex + i + 1) + ' 条）'" @click.stop="deleteOneNotif(n)">
              <Trash2 :size="20" :stroke-width="1.75" aria-hidden="true" />
            </button>
          </div>
          </PagedList>
        </div>
        <div v-if="(notifInvitationActive(g.latest)) || (g.latest.type === '候补' && notifHasRank(g.latest)) || g.latest.activity_id != null" class="notif-action">
          <span class="notif-action-left">
            <button v-if="notifInvitationActive(g.latest)" class="primary notif-cta" @click.stop="viewWaitingFromNotif(g.latest)">查看递补</button>
            <button v-else-if="g.latest.type === '候补' && notifHasRank(g.latest)" class="ghost notif-rank-btn" @click.stop="viewWaitingFromNotif(g.latest)">查看当前排名</button>
            <button v-if="g.latest.activity_id != null" class="ghost" @click.stop="viewActivityFromNotif(g.latest)">查看活动</button>
          </span>
          <span class="meta notif-time">{{ fmtWeek(g.latest.created_at) }}</span>
        </div>
        <p v-else class="meta notif-time-only">{{ fmtWeek(g.latest.created_at) }}</p>
      </div>
      </div>
      </section>
      <PaginationControls v-if="notifPageCount > 1 || notifMoreBusy || notifError" label="通知" plain-language :page="notifPage || 1" :pages="notifPageCount" :busy="notifMoreBusy" @page="loadNotif" />
      </div>
      <p v-if="notifFilter==='all' && !groupedNotifs.length && !notifError && !notifType" class="meta">暂无通知。</p>
      <div v-if="notifFilter==='unread' && !visibleGroups.length && !notifError && !notifHasMore && !notifType" class="notif-empty">
        <p class="meta">没有未读通知</p>
        <button class="ghost" @click="notifFilter='all'">查看全部</button>
      </div>
      <div v-if="notifType && !visibleGroups.length && !notifError && !notifHasMore" class="notif-empty">
        <p>该类型暂无通知。</p>
        <button class="ghost" @click="setNotifType('')">清除类型筛选</button>
      </div>
    </section>
</template>

<script setup>
import { computed } from 'vue'
import { usePageContext } from './pageContext.js'
import { Check, MoreHorizontal, Trash2 } from 'lucide-vue-next'
import PagedList from '../components/PagedList.vue'
import PaginationControls from '../components/PaginationControls.vue'

const {
  NOTIF_TYPE_GROUPS, clearReadNotifs, closeNotifTypeMenu, deleteNotifGroup, deleteOneNotif, expandedGroups,
  fmtWeek, fmtWeekSeconds, groupHasUnread,
  groupedNotifs, inviteCountdownText, loadNotif, notifCdClass, notifDeleteBusy, notifError, notifFailedPage,
  notifFilter,
  notifGroupType, notifHasMore, notifHasRank, notifInvitationActive, notifListRoot, notifMoreBusy, notifPage,
  notifPageCount, notifPageSummary, notifTotal, notifType, notifTypeBtn, notifTypeLabel, notifTypeMenuOpen,
  notifTypeMenuPlacement, notifTypeMenuRoot, notifTypeText, notifs, onNotifTypeFocusOut, readAll, readOne,
  setNotifType, toggleGroup, toggleNotifTypeMenu, unread, user, view, viewActivityFromNotif,
  viewWaitingFromNotif, visibleGroups,
} = usePageContext('NotificationsPage')

const notificationTypeSections = computed(() => {
  const sections = NOTIF_TYPE_GROUPS.filter(typeGroup => typeGroup.key).map(typeGroup => ({
    key: typeGroup.key,
    label: typeGroup.label,
    groups: visibleGroups.value.filter(notificationGroup => typeGroup.types.includes(notifGroupType(notificationGroup.latest))),
  }))
  const knownTypes = new Set(NOTIF_TYPE_GROUPS.flatMap(typeGroup => typeGroup.types))
  for (const notificationGroup of visibleGroups.value) {
    const type = notifGroupType(notificationGroup.latest)
    if (knownTypes.has(type)) continue
    let section = sections.find(typeSection => typeSection.key === type)
    if (!section) {
      section = { key: type, label: notifTypeText(type), groups: [] }
      sections.push(section)
    }
    section.groups.push(notificationGroup)
  }
  return sections.filter(section => section.groups.length)
})

function onNotificationTabKeydown(event) {
  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return
  event.preventDefault()
  const nextFilter = event.key === 'Home' ? 'all' : event.key === 'End' ? 'unread' : notifFilter.value === 'all' ? 'unread' : 'all'
  notifFilter.value = nextFilter
  const tabs = event.currentTarget.querySelectorAll('[role="tab"]')
  tabs[nextFilter === 'all' ? 0 : 1]?.focus()
}
</script>
