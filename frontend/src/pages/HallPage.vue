<template>
  <section class="hall-section simplified-hall">
    <div class="page-heading">
      <div><h2>活动大厅</h2><p class="meta">{{ hallSummary }}</p></div>
      <details class="hall-more-menu" @keydown.esc.stop.prevent="closeHallTools" @focusout="onHallToolsFocusOut">
        <summary ref="hallFiltersBtn" class="ghost tool-button" :aria-label="hallFilterActiveCount ? '更多大厅操作，已选 ' + hallFilterActiveCount + ' 项筛选' : '更多大厅操作'" title="更多大厅操作"><MoreHorizontal aria-hidden="true" /></summary>
        <div class="hall-more-actions">
          <button type="button" class="ghost" :disabled="hallLoading" @click="runHallTool($event, loadHall)">刷新活动大厅</button>
          <button type="button" class="ghost" :aria-expanded="hallFiltersOpen" aria-haspopup="dialog" aria-controls="hall-filters" @click="runHallTool($event, () => hallFiltersOpen = true)">更多筛选<span v-if="hallFilterActiveCount">（{{ hallFilterActiveCount }}）</span></button>
        </div>
      </details>
    </div>
    <div class="hall-rgb-hero" aria-hidden="true">
      <img class="hall-rgb-photo sys-img" :src="darkMode ? '/img/hero-dark.webp' : '/img/hero.webp'" alt="" />
      <canvas ref="heroCanvas" class="hero-canvas" aria-hidden="true"></canvas>
      <span>今天想做点什么？找个搭子一起去。</span>
    </div>
    <p v-if="hallCached" class="hall-cache-notice hint" role="status">离线缓存，可能不是最新；仅供浏览，报名、退出等操作暂不可用。</p>
    <label class="hall-search-field" :class="{ 'has-value': q }">
      <Search aria-hidden="true" /><span class="sr-only">搜索活动</span>
      <input v-model="q" aria-label="搜索活动" :placeholder="hallSearchPlaceholder" />
    </label>
    <div class="hall-category-chips" role="group" aria-label="活动类别快捷筛选">
      <button type="button" :aria-pressed="category === ''" @click="selectHallCategory('')">全部</button>
      <button v-for="activityCategory in activityCategories" :key="activityCategory" type="button" :aria-pressed="category === activityCategory" @click="selectHallCategory(activityCategory)">{{ activityCategory }}</button>
    </div>
    <div class="hall-quick-filters">
      <label class="hall-filter"><span class="hall-filter-label">日期</span>
        <select v-model="dateFilter" aria-label="按日期筛选" @change="onDateFilterChange">
          <option value="">全部日期</option><option value="今天">今天</option><option value="明天">明天</option><option value="周末">周末（周六/周日）</option><option value="custom">指定日期</option>
        </select>
      </label>
      <label v-if="dateFilter === 'custom'" class="hall-filter"><span class="hall-filter-label">指定日期</span><input v-model="datePick" type="date" aria-label="指定日期" /></label>
    </div>
    <div v-if="hallFiltersOpen" class="hall-filters-backdrop" aria-hidden="true" @click="closeHallFilters()"></div>
    <div id="hall-filters" ref="hallFiltersPanel" class="card hall-tools" :class="{ 'hall-filters-open': hallFiltersOpen }" :role="hallFiltersOpen ? 'dialog' : undefined" :aria-modal="hallFiltersOpen ? 'true' : undefined" :aria-label="hallFiltersOpen ? '筛选活动' : undefined" tabindex="-1">
      <div class="hall-filters-heading"><strong>更多筛选</strong><button type="button" class="ghost tool-button hall-filters-close" title="关闭筛选" aria-label="关闭筛选活动面板" @click="closeHallFilters()"><X aria-hidden="true" /></button></div>
      <label class="hall-filter"><span class="hall-filter-label">时段（按开始时刻）</span>
        <select v-model="timeSlot" aria-label="按时间段筛选（按开始时刻）">
          <option value="">全部时段</option><option value="凌晨">凌晨 0–6 点</option><option value="上午 6–9 点">上午 6–9 点</option><option value="上午 9–12 点">上午 9–12 点</option><option value="下午">下午 12–18 点</option><option value="晚上 18–21 点">晚上 18–21 点</option><option value="晚上 21–24 点">晚上 21–24 点</option>
        </select>
      </label>
      <label class="hall-filter"><span class="hall-filter-label">校区</span><select v-model="campus" aria-label="按校区筛选"><option value="">全部校区</option><option>望江</option><option>华西</option><option>江安</option><option>眉山</option><option>其他</option></select></label>
      <label class="hall-seat-filter"><input v-model="onlyHasSeats" type="checkbox" />还有名额</label>
      <div class="hall-filter-actions"><button type="button" class="primary" @click="closeHallFilters()">应用</button><button type="button" class="ghost tool-button" title="清空活动筛选" aria-label="清空活动筛选" @click="resetHallFilters"><Trash2 aria-hidden="true" /></button></div>
    </div>
    <p class="meta hall-order-note">可直接报名的活动优先，满员或已截止的随后；同档按开始时间排序，已结束活动默认折叠。</p>
    <div v-if="firstHallGuideVisible" class="card first-hall-guide" role="status"><span>挑个感兴趣的活动，点「报名」即可参加；点活动行可查看详情。</span><button type="button" class="ghost" @click="dismissFirstHallGuide">知道了</button></div>
    <p v-if="hallSearchBusy" class="hint" role="status">正在搜索全部活动…</p>
    <div v-if="hallLoading" class="card skeleton" aria-busy="true"><p>活动加载中，请稍候…</p><div class="skeleton-bar"></div><div class="skeleton-bar"></div></div>
    <div v-if="loadError" class="card load-error"><p>{{ loadError }}</p><button class="primary" @click="retryHall">重新加载</button></div>
    <div v-if="membershipNotice" class="card" role="status"><p>{{ membershipNotice.text }}</p><button type="button" class="ghost" :disabled="hallLoading || signupLocked" @click="refreshMembership(membershipNotice.activityId)">重新查询状态</button></div>
    <div v-if="!hallLoading && !loadError && !hallSearchIncomplete && !filteredHall.length" class="card empty-state">
      <p>{{ emptyHint }}</p>
      <button v-if="nightHint" type="button" class="ghost" @click="timeSlot = '晚上 21–24 点'">{{ nightHint }}</button>
      <p v-if="q.trim()" class="hint">没有含该词的活动，试试按类别浏览：<button v-for="activityCategory in activityCategories" :key="activityCategory" class="link-btn" @click="browseCategory(activityCategory)">{{ activityCategory }}</button></p>
      <button v-if="q.trim()" type="button" class="ghost" @click="browseAllStudyGroups">看看全部学习组</button>
      <div v-if="searchSuggestion" class="search-suggestion"><p>没有完全匹配的，看看这个？</p><p class="search-suggestion-title">{{ searchSuggestion.title }}</p><button class="ghost" @click="openDetail(searchSuggestion.id)">查看详情</button></div>
      <p v-if="q || campus || dateFilter || timeSlot || category">要不要自己发一个？</p>
      <button v-if="q || campus || dateFilter || timeSlot || category" class="primary" @click="goPublishWithQuery">去发活动</button>
      <p v-if="q" class="hint">求职、实习、竞赛组队等交流类活动请选择「学习组」；拼饭、拍照等兴趣活动请选择「其他」，在标题和介绍里写明关键词，方便别人搜到。</p>
      <button v-if="q" class="ghost" @click="clearSearch">看看最近的活动</button>
    </div>
    <PagedList name="hall-active" stable-order label="大厅活动" :items="hallActiveCards" :page-size="API_PAGE_SIZE" :load-more="loadMoreHall" :has-more="hallHasMore" :busy="hallLoading || hallMoreBusy" :source-page="hallPage" :page-info="listPageInfo.hall" :session="token" :reset-key="[listEpoch.hall, q, category, campus, dateFilter, dateFilter === 'custom' ? datePick : '', timeSlot, onlyHasSeats].join('|')" v-slot="{ pageItems }">
      <div class="grouped-list hall-list">
        <div v-for="(activity, index) in pageItems" :key="activity.id" class="activity-row hall-card" :style="catStyle(activity.category, index)" @pointermove="spot">
          <button type="button" class="activity-row-main hall-row-main" @click="openDetail(activity.id)">
            <img class="hall-row-cover" :class="{ 'sys-img': isSystemImage(coverImg(activity)) }" :src="coverImg(activity)" alt="" loading="lazy" />
            <span class="activity-row-copy"><strong class="card-title">{{ activity.title }}</strong><span class="meta">{{ fmtWeek(activity.start_time) }}<template v-if="activity.end_time">–{{ fmtHM(activity.end_time) }}</template></span><span class="meta">{{ activity.location }}</span></span>
            <span class="badge hall-status-badge">{{ statusLabel(activity) || (isFull(activity) ? '已满员' : '报名中') }}</span><ChevronRight class="row-chevron" aria-hidden="true" />
          </button>
          <button type="button" class="primary activity-row-action" :disabled="hallCardSignupState(activity).disabled || signupLocked" @click="requestSignup(activity)">{{ hallCardSignupState(activity).label }}</button>
        </div>
      </div>
    </PagedList>
    <details v-if="hallEndedCards.length" class="hall-ended-fold section-fold">
      <summary>已结束的活动（{{ hallEndedCards.length }} 个）</summary>
      <PagedList name="hall-ended" stable-order label="已结束活动" :items="hallEndedCards" :page-size="API_PAGE_SIZE" :load-more="loadMoreHall" :has-more="hallHasMore" :busy="hallLoading || hallMoreBusy" :source-page="hallPage" :page-info="listPageInfo.hall" :session="token" :reset-key="listEpoch.hall" v-slot="{ pageItems }">
        <div class="grouped-list hall-list"><div v-for="(activity, index) in pageItems" :key="'ended-' + activity.id" class="activity-row hall-card hall-card-ended" :style="catStyle(activity.category, index)" @pointermove="spot"><button type="button" class="activity-row-main hall-row-main" @click="openDetail(activity.id)"><img class="hall-row-cover" :class="{ 'sys-img': isSystemImage(coverImg(activity)) }" :src="coverImg(activity)" alt="" loading="lazy" /><span class="activity-row-copy"><strong class="card-title">{{ activity.title }}</strong><span class="meta">{{ fmtWeek(activity.start_time) }}<template v-if="activity.end_time">–{{ fmtHM(activity.end_time) }}</template></span><span class="meta">{{ activity.location }}</span></span><span class="badge hall-status-badge">{{ statusLabel(activity) || '已结束' }}</span><ChevronRight class="row-chevron" aria-hidden="true" /></button></div></div>
      </PagedList>
    </details>
    <div v-if="hallMoreError" class="card"><p class="field-hint warn-hint" role="alert">{{ hallMoreError }}<span v-if="q.trim()">；搜索范围尚未读取完整。</span></p><button class="ghost" :disabled="hallMoreBusy || hallLoading" @click="retryMoreHall">{{ hallMoreBusy ? '加载中…' : '重试加载更多活动' }}</button></div>
  </section>
</template>

<script setup>
import { ChevronRight, MoreHorizontal, Search, Trash2, X } from 'lucide-vue-next'
import { usePageContext } from './pageContext.js'
import PagedList from '../components/PagedList.vue'

const {
  API_PAGE_SIZE, activityCategories, browseAllStudyGroups, browseCategory, campus, catStyle, category, clearSearch,
  closeHallFilters, coverImg, darkMode, dateFilter, datePick, dismissFirstHallGuide, emptyHint, filteredHall,
  firstHallGuideVisible, fmtHM, fmtWeek, goPublishWithQuery, hallActiveCards, hallCached,
  hallCardSignupState, hallEndedCards, hallFilterActiveCount, hallFiltersBtn, hallFiltersOpen,
  hallFiltersPanel, hallHasMore, hallLoading, hallMoreBusy, hallMoreError, hallPage, hallSearchBusy,
  hallSearchIncomplete, hallSearchPlaceholder, hallSummary, heroCanvas, isFull, isSystemImage, listEpoch, listPageInfo, loadError,
  loadHall, loadMoreHall, membershipNotice, nightHint, onDateFilterChange, onlyHasSeats, openDetail,
  q, refreshMembership, requestSignup, resetHallFilters, retryHall, retryMoreHall,
  searchSuggestion, selectHallCategory, signupLocked, spot, statusLabel, timeSlot, token,
} = usePageContext('HallPage')

function runHallTool(event, action) {
  closeHallTools(event)
  action()
}
function closeHallTools(event) {
  const menu = event.currentTarget.closest('details')
  menu.open = false
  menu.querySelector('summary')?.focus()
}
function onHallToolsFocusOut(event) {
  if (!event.currentTarget.contains(event.relatedTarget)) event.currentTarget.open = false
}
</script>

<style scoped>
.hall-more-menu { position: relative; }
.hall-more-menu > summary { display: grid; place-items: center; list-style: none; cursor: pointer; }
.hall-more-menu > summary::-webkit-details-marker { display: none; }
.hall-more-actions { position: absolute; top: calc(100% + 8px); right: 0; z-index: 10; display: grid; min-width: 200px; padding: 8px; border: 1px solid var(--line); border-radius: 16px; background: var(--paper); box-shadow: 0 8px 24px #0001; }
.hall-more-actions button { text-align: left; white-space: nowrap; }
.hall-search-field { display: flex; align-items: center; gap: 8px; min-height: 48px; margin: 16px 0; padding: 0 16px; background: var(--paper-3); border-radius: 12px; }
.hall-search-field svg { flex: none; width: 20px; height: 20px; color: var(--grey); }
.hall-search-field input { flex: 1; min-width: 0; margin: 0; border: 0; background: transparent; box-shadow: none; }
.hall-search-field:not(.has-value):not(:focus-within) input { text-align: center; }
.hall-quick-filters { display: flex; flex-wrap: wrap; gap: 8px 16px; margin-bottom: 16px; }
.hall-quick-filters .hall-filter { display: flex; align-items: center; gap: 8px; min-width: 0; }
.hall-quick-filters select, .hall-quick-filters input { margin: 0; min-height: 44px; max-width: 100%; }
.simplified-hall .hall-tools { display: none; }
.simplified-hall .hall-tools.hall-filters-open { position: fixed; z-index: 1301; inset: 50% auto auto 50%; transform: translate(-50%, -50%); display: flex; flex-direction: column; align-items: stretch; gap: 16px; width: min(440px, calc(100vw - 32px)); max-height: calc(100dvh - 64px); overflow: auto; overscroll-behavior: contain; margin: 0; padding: 24px; box-sizing: border-box; }
.simplified-hall .hall-filters-backdrop { display: block; position: fixed; inset: 0; z-index: 1300; background: rgb(0 0 0 / 28%); }
.simplified-hall .hall-filters-heading, .simplified-hall .hall-filter-actions { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.simplified-hall .hall-tools .hall-filter { display: flex; flex-direction: column; align-items: stretch; gap: 8px; }
.simplified-hall .hall-tools select { flex: auto; width: 100%; margin: 0; min-height: 44px; }
.hall-list .hall-card { border: 0; border-bottom: 1px solid var(--line); box-shadow: none; background: transparent; transform: none; }
.hall-list .hall-card:last-child { border-bottom: 0; }
.activity-row-copy { display: grid; gap: 4px; min-width: 0; }
.activity-row-copy .card-title { margin: 0; font-size: 17px; font-weight: 600; }
.hall-list .hall-card::before, .hall-list .hall-card::after { display: none; }
@media (max-width: 640px) {
  .simplified-hall .hall-tools.hall-filters-open { inset: auto 0 0; transform: none; width: 100%; max-height: calc(100dvh - 80px); border-radius: 24px 24px 0 0; padding-bottom: max(24px, env(safe-area-inset-bottom)); }
  .hall-quick-filters { flex-direction: column; }
  .hall-quick-filters select, .hall-quick-filters input { flex: 1; min-width: 0; }
}
</style>
