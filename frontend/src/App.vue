<template>
  <header>
    <div class="header-shell">
      <div class="header-brand">
        <LogoMark class="logo" aria-hidden="true" />
        <h1>找个搭子</h1>
      </div>
      <nav v-if="user && !user.restricted" id="mobile-nav" ref="mobileNav" aria-label="站点导航" :class="{open: menuOpen}" @touchstart="onDrawerTouchStart" @touchend="onDrawerTouchEnd">
        <div class="nav-mobile-only nav-mobile-head">
          <strong>菜单</strong>
          <button type="button" class="ghost drawer-close" @click="closeDrawer()" aria-label="关闭菜单">×</button>
        </div>
        <button type="button" class="nav-item" :aria-current="navCurrent === 'hall' ? 'page' : undefined" @click="go('hall')">活动大厅</button>
        <button type="button" class="nav-item" :aria-current="navCurrent === 'my' ? 'page' : undefined" @click="go('my')">我的活动</button>
        <button type="button" class="nav-item" :aria-current="navCurrent === 'notif' ? 'page' : undefined" @click="go('notif')" :aria-label="unread ? '通知，未读 ' + unread + ' 条' : '通知'">通知<span v-if="unread" class="unread-badge" aria-hidden="true">{{ unread > 99 ? '99+' : unread }}</span></button>
        <button type="button" class="nav-item nav-cta" :aria-current="navCurrent === 'publish' ? 'page' : undefined" @click="go('publish')">发布活动</button>
        <p class="nav-mobile-greet nav-mobile-only">你好，{{ user.nickname }}（{{ user.account }}）</p>
        <button v-if="user.is_admin" type="button" class="nav-item nav-mobile-only" :aria-current="view === 'admin' ? 'page' : undefined" @click="go('admin')">治理工作台</button>
        <button type="button" class="nav-item nav-mobile-only" :aria-current="view === 'profile' ? 'page' : undefined" @click="openProfile">个人资料</button>
        <button type="button" class="nav-item nav-mobile-only" :aria-current="view === 'credit' ? 'page' : undefined" @click="go('credit')">我的信用</button>
        <button type="button" class="nav-item nav-mobile-only" :aria-current="view === 'password' ? 'page' : undefined" @click="go('password')">修改密码</button>
        <button type="button" class="nav-mobile-only" @click="logout">退出登录</button>
      </nav>
      <div class="header-right" :class="{'header-right-anon': !user}" :inert="user && menuOpen">
        <div v-if="user" ref="userMenu" class="user-menu" @focusout="onUserMenuFocusOut" @keydown.esc.stop="closeUserMenu(true)">
          <button ref="userMenuBtn" type="button" class="user-menu-btn" :class="{'account-current': ['profile', 'credit', 'password', 'admin'].includes(view)}" @click="userMenuOpen = !userMenuOpen" :aria-label="'账户选项：' + user.nickname" :aria-expanded="userMenuOpen" aria-controls="account-actions">
            <span class="user-menu-name">{{ user.nickname }}</span><span aria-hidden="true">▾</span>
          </button>
          <div v-show="userMenuOpen" id="account-actions" class="user-menu-pop">
            <p class="user-menu-greet"><strong>{{ user.nickname }}</strong><span>{{ user.account }}</span></p>
            <button v-if="user.is_admin && !user.restricted" type="button" :aria-current="view === 'admin' ? 'page' : undefined" @click="userMenuRun(() => go('admin'))">治理工作台</button>
            <button v-if="!user.restricted" type="button" :aria-current="view === 'profile' ? 'page' : undefined" @click="userMenuRun(openProfile)">个人资料</button>
            <button v-if="!user.restricted" type="button" :aria-current="view === 'credit' ? 'page' : undefined" @click="userMenuRun(() => go('credit'))">我的信用</button>
            <button v-if="!user.restricted" type="button" :aria-current="view === 'password' ? 'page' : undefined" @click="userMenuRun(() => go('password'))">修改密码</button>
            <button v-if="user.restricted" type="button" @click="userMenuRun(() => go('restricted'))">本人决定与申诉</button>
            <hr class="user-menu-sep" />
            <button type="button" @click="userMenuRun(logout)">退出登录</button>
          </div>
        </div>
        <!-- 任务 2（2026-11-21）：主题开关不再只给未登录态；登录后顶栏保留同一枚按钮，
             用户菜单与移动抽屉不再重复入口，避免同一状态出现两套开关。 -->
        <button type="button" class="ghost tool-button theme-btn" @click="toggleTheme" :aria-pressed="darkMode" :aria-label="darkMode ? '切换为浅色模式' : '切换为深色模式'" :title="darkMode ? '切换为浅色模式' : '切换为深色模式'"><Sun v-if="darkMode" aria-hidden="true" /><Moon v-else aria-hidden="true" /></button>
        <button v-if="user && !user.restricted" ref="menuBtn" type="button" class="menu-btn" @click="menuOpen = !menuOpen" :aria-expanded="menuOpen" aria-controls="mobile-nav" :aria-label="unread ? '菜单，通知未读 ' + unread + ' 条' : '菜单'">☰ 菜单<span v-if="unread" class="menu-unread-dot" aria-hidden="true"></span></button>
      </div>
    </div>
    <div v-if="user" class="nav-backdrop" :class="{show: menuOpen}" @click="closeDrawer()"></div>
  </header>
  <div class="site-notice">本网站仅用于课程设计展示使用，不对外开放</div>
  <!-- 手机底部标签栏（≤640px 显示）：四个常用入口放在拇指区；个人资料、治理等次要入口仍在菜单抽屉。
       文案不与顶栏导航同名，避免移动端测试按按钮名定位时出现歧义。 -->
  <nav v-if="user && !user.restricted" class="tabbar" aria-label="常用入口" :inert="menuOpen">
    <button type="button" :aria-current="navCurrent === 'hall' ? 'page' : undefined" @click="go('hall')"><span class="tab-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" focusable="false"><path d="M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8" /><path d="M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z" /></svg></span>大厅</button>
    <button type="button" :aria-current="navCurrent === 'my' ? 'page' : undefined" @click="go('my')"><span class="tab-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" focusable="false"><path d="M3 5h.01" /><path d="M3 12h.01" /><path d="M3 19h.01" /><path d="M8 5h13" /><path d="M8 12h13" /><path d="M8 19h13" /></svg></span>我的</button>
    <button type="button" class="tab-publish" :aria-current="navCurrent === 'publish' ? 'page' : undefined" @click="go('publish')"><span class="tab-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" focusable="false"><circle cx="12" cy="12" r="10" /><path d="M8 12h8" /><path d="M12 8v8" /></svg></span>发活动</button>
    <button type="button" :aria-current="navCurrent === 'notif' ? 'page' : undefined" @click="go('notif')" :aria-label="unread ? '消息，未读 ' + unread + ' 条' : '消息'"><span class="tab-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" focusable="false"><path d="m22 7-8.991 5.727a2 2 0 0 1-2.009 0L2 7" /><rect x="2" y="4" width="20" height="16" rx="2" /></svg><span v-if="unread" class="unread-badge">{{ unread > 99 ? '99+' : unread }}</span></span>消息</button>
  </nav>
  <main :class="{'workspace-main': user && (view === 'hall' || view === 'roster'), 'has-tabbar': user && !user.restricted}" :inert="menuOpen">
    <p v-if="user && !sessionSynced" class="session-sync-notice hint" role="status">{{ sessionSyncFailed ? '登录状态同步失败，保留本机已登录身份；联网后会自动重试。' : '正在同步登录状态，暂时显示本机已登录身份…' }}（{{ user.nickname }}）</p>
    <p v-if="user && !networkOnline" class="hint" role="status">当前离线，报名、退出等操作暂不可用，请联网并同步后再试。</p>
    <div v-if="msg && !authModal.visible" class="msg" :class="{'auth-success-toast': isAuthSuccessMsg(msg)}" :role="isAuthSuccessMsg(msg) ? 'status' : (!user && loginHint ? 'alert' : undefined)"><span class="msg-text">{{ msg }}<button v-if="msgAction && msg === msgAction.text" class="ghost msg-action" @click="msgAction.run()">查看我报名的活动</button></span><button class="msg-close" @click="msg=''" aria-label="关闭提示">×</button></div>
    <div v-if="withdrawNotice" class="msg withdraw-notice" aria-live="polite">
      <span class="msg-text">
      <b>{{ withdrawNoticeBusy ? (signupPending ? '等待确认…' : '正在报名…') : withdrawNotice.text }}</b>
      <span v-if="!withdrawNoticeBusy">随时可以</span><button v-show="!withdrawNoticeBusy" class="link-btn" :disabled="signupLocked" @click="resignupFromNotice">重新报名</button>
      </span>
      <button type="button" class="msg-close" @click="withdrawNotice = null" aria-label="关闭退出提示">×</button>
    </div>

    <LoginPage v-if="!user && view!=='recovery' && view!=='register'" />

    <RegisterPage v-if="!user && view==='register'" />

    <RestrictedAccount v-if="user?.restricted && view === 'restricted'" :api="api" :format-time="fmtWeek" @recovery="go('recovery')" @restored="restoreOrdinarySession" @logout="logout" />
    <RecoveryPage v-if="(!user || user.restricted) && view==='recovery'" />

    <HallPage v-if="user && view==='hall'" />

    <ActivityDetailPage v-if="user && view==='detail'" />

    <MyActivitiesPage v-if="user && view==='my'" />

    <CreditPage v-if="user && view==='credit'" />

    <ProfilePage v-if="user && view==='profile'" />

    <PasswordPage v-if="user && view==='password'" />

    <OrganizerRosterPage v-if="user && view==='roster'" />

    <NotificationsPage v-if="user && view==='notif'" />

    <GovernancePage v-if="user && user.is_admin && view==='admin'" />

    <PublishPage v-if="user && view==='publish'" />
    <footer v-if="user && demoMode" class="page-foot">
      <button class="danger" @click="resetDemo">⚠ 恢复演示数据</button>
      <span class="hint">危险操作：会清空当前业务数据并恢复种子数据，仅演示时使用。</span>
      <button class="ghost" @click="exitDemoMode">退出演示模式</button>
    </footer>
    <div v-if="picker" class="picker-backdrop" @click.self="picker = null">
      <div class="picker-pop" role="dialog" aria-modal="true" aria-label="选择日期时间">
        <h4>{{ pickerTitle }}</h4>
        <div class="picker-nav">
          <button class="ghost" @click="pickerPrevMonth">‹ 上月</button>
          <span class="picker-month">{{ pickerYear }} 年 {{ pickerMonth }} 月</span>
          <button class="ghost" @click="pickerNextMonth">下月 ›</button>
        </div>
        <div class="picker-grid">
          <span v-for="w in ['日','一','二','三','四','五','六']" :key="'w'+w" class="picker-week">{{ w }}</span>
          <span v-for="b in pickerBlanks" :key="'b'+b"></span>
          <button v-for="d in pickerDays" :key="'d'+d" :class="{active: d === pickerDay}" @click="pickerDay = d">{{ d }}</button>
        </div>
        <div class="picker-time">
          <label>时间 <select v-model.number="pickerHour" aria-label="小时"><option v-for="h in 24" :key="'h'+h" :value="h-1">{{ String(h-1).padStart(2,'0') }}</option></select> : <select v-model.number="pickerMinute" aria-label="分钟"><option v-for="m in 60" :key="'m'+m" :value="m-1">{{ String(m-1).padStart(2,'0') }}</option></select></label>
        </div>
        <p class="meta">已选：{{ pickerDisplay }}</p>
        <p class="hint">默认取当前时间后 1 小时，点日期或时间可改。</p>
        <button class="primary" @click="confirmPicker">确定</button>
        <button class="ghost" @click="picker = null">取消</button>
      </div>
    </div>
    <div v-if="authModal.visible" class="auth-modal-backdrop" @click.self="closeAuthModal()">
      <div ref="authModalCard" class="auth-modal-card" role="dialog" aria-modal="true" :aria-label="authModal.title">
        <p class="auth-modal-tag">{{ authModal.title }}</p>
        <p class="auth-modal-text">{{ authModal.text }}</p>
        <div v-if="authModal.input" class="message-box">
          <label class="field-label" for="confirm-note">{{ authModal.input.label }}</label>
          <input v-if="authModal.input.kind === 'text'" id="confirm-note" ref="authModalInput" v-model="authModal.input.value" type="text" :aria-required="!!authModal.input.required" :aria-invalid="!!authModalInputError" :aria-describedby="authModal.input.maxLength != null ? 'confirm-note-hint' : undefined" @keydown.enter.prevent="confirmAuthModal()" />
          <textarea v-else id="confirm-note" ref="authModalInput" v-model="authModal.input.value" rows="2" :aria-required="!!authModal.input.required" :aria-invalid="!!authModalInputError" :aria-describedby="authModal.input.maxLength != null ? 'confirm-note-hint' : undefined"></textarea>
          <p v-if="authModalInputError || authModal.input.maxLength != null" id="confirm-note-hint" class="field-hint" :class="{ 'warn-hint': authModalInputError }" :role="authModalInputError ? 'alert' : undefined">{{ authModalInputError || ('最多 ' + authModal.input.maxLength + ' 字') }}</p>
        </div>
        <div v-if="authModal.onConfirm" class="auth-modal-actions">
          <button ref="authModalCancelBtn" type="button" class="ghost" @click="closeAuthModal()">{{ authModal.cancelLabel || '取消' }}</button>
          <button ref="authModalConfirmBtn" type="button" class="primary" :disabled="!!authModalInputError" @click="confirmAuthModal()">{{ authModal.confirmLabel || '确认' }}</button>
        </div>
        <button v-else ref="authModalBtn" type="button" class="primary auth-primary" @click="closeAuthModal()">{{ authModal.confirmLabel || '知道了' }}</button>
      </div>
    </div>
    <footer class="app-footer"><span>找个搭子 v{{ APP_VERSION }}</span><template v-if="SHOW_ICP"><span class="foot-sep">·</span><a href="https://beian.miit.gov.cn/" target="_blank" rel="noopener">蜀ICP备2026072554号-1</a></template></footer>
  </main>
</template>

<script setup>
import { useAdminGovernance } from './composables/useAdminGovernance.js'
import { useProfile } from './composables/useProfile.js'
import { useNotificationPresentation } from './composables/useNotificationPresentation.js'
import {
  fmt, WEEK, periodWord, fmtWeek, fmtWeekSeconds, fmtHM, fmtWeekdayHM, parseShanghai, detailEndsLate,
  durationText, slotOf, startHour, startDateStr, startWeekday,
} from './utils/time.js'
import {
  ATT_RESULT_LABEL, attResultLabel, statusText, creditResultText, complaintStateText, appealStateText,
  recoveryStateText, recoveryTypeText,
} from './utils/statusLabels.js'
import {
  API_PAGE_SIZE, pagedItems, pagedHasMore, pageQuery, pageQuerySize, pageOf,
} from './utils/pagination.js'
import { ref, computed, watch, onMounted, onUnmounted, nextTick } from 'vue'
import { Moon, Sun } from 'lucide-vue-next'
import { providePageContext } from './pages/pageContext.js'
import LoginPage from './pages/LoginPage.vue'
import RegisterPage from './pages/RegisterPage.vue'
import RecoveryPage from './pages/RecoveryPage.vue'
import HallPage from './pages/HallPage.vue'
import ActivityDetailPage from './pages/ActivityDetailPage.vue'
import MyActivitiesPage from './pages/MyActivitiesPage.vue'
import CreditPage from './pages/CreditPage.vue'
import ProfilePage from './pages/ProfilePage.vue'
import PasswordPage from './pages/PasswordPage.vue'
import OrganizerRosterPage from './pages/OrganizerRosterPage.vue'
import NotificationsPage from './pages/NotificationsPage.vue'
import GovernancePage from './pages/GovernancePage.vue'
import PublishPage from './pages/PublishPage.vue'
import LogoMark from './components/LogoMark.vue'
import RestrictedAccount from './components/RestrictedAccount.vue'
import { readIdentity, saveIdentity, clearIdentity, readHall, saveHall } from './readonlyCache.js'
// 应用版本号：与 backend/pom.xml、frontend/package.json 三处同步维护（规则见仓库根 CHANGELOG.md）。
const APP_VERSION = '1.2.6'
// ICP 备案号只在已备案的腾讯云域名/IP 上悬挂；微软云（海外）等其他入口不显示
const SHOW_ICP = ['tangyuxiang.xyz', 'www.tangyuxiang.xyz', '43.143.97.80'].includes(window.location.hostname)
const view = ref('hall')
const passwordPolicy = ref({ minLength: 8, maxLength: 20 })
const passwordPolicyText = computed(() => `${passwordPolicy.value.minLength}–${passwordPolicy.value.maxLength} 位，含字母与数字`)
// 详情页从哪来（大厅 / 我的活动），返回时回到原地（2026-11-10 详情独立页）。
const detailFrom = ref('hall')
// 2026-12-17 活动详情直达链接：?activity=<id>（查询参数兼容现有单页与静态托管）。
// 普通账号打开直达详情；受限账号打开同一链接带回受限页（保留参数作尝试证据）；
// 未登录打开先登录，登录后自动进详情（受限则进受限页）。
function activityIdFromUrl() {
  const id = Number(new URLSearchParams(location.search).get('activity'))
  return Number.isInteger(id) && id > 0 ? id : null
}
function syncActivityUrl(id) {
  const url = new URL(location.href)
  if (id) url.searchParams.set('activity', String(id)); else url.searchParams.delete('activity')
  history.replaceState(null, '', url)
}
const menuOpen = ref(false)
const hallFiltersOpen = ref(false)
const hallFiltersBtn = ref(null), hallFiltersPanel = ref(null)
let hallFiltersInertNodes = []
let hallFiltersObserver = null
// 顶栏用户菜单（昵称按钮 + 下拉）：普通披露；Esc 关闭并把焦点交还昵称按钮，
// 焦点离开整个账户区时收起（点外/走完菜单项），不抢焦点。
const userMenuOpen = ref(false)
const userMenuBtn = ref(null)
const userMenu = ref(null)
// 2026-11-17：移动端抽屉的菜单钮与抽屉节点（仅呈现层引用）。
const menuBtn = ref(null), mobileNav = ref(null)
let drawerMq = null
const myTab = ref('signed')
const hallLoading = ref(false)
const loadError = ref('')
// 任务 4（2026-11-18）：失败状态分层呈现——后台拉取失败就地提示，不弹全局红字。
const notifError = ref('')
const myError = ref('')
const orgError = ref('')
const myMessagesError = ref('')
const signupError = ref('')
const detailReadError = ref(''), detailRefreshing = ref(false)
// OBS-5：本人参与事件流按需读取，默认不请求；切换活动/会话即作废。
const partHistory = ref({ pid: null, open: false, loading: false, error: '', loaded: false, items: [] })
let partHistorySeq = 0
// 2026-12-01 任务 5：历史卡轨迹按参与 ID 独立缓存，不与详情页单例共用。
const myPartHistories = ref({})
const emptyMyHistory = Object.freeze({ open: false, loading: false, error: '', loaded: false, items: [] })
const membershipNotice = ref(null)
let navigationSeq = 0, queueRefreshAt = 0
const acknowledgedConditions = new Map()
const loginBusy = ref(false)
const registerBusy = ref(false)
const signupBusy = ref(false)
const actionBusy = ref(new Set())
function actLocked(k) { return actionBusy.value.has(k) }
function actLock(k) { actionBusy.value = new Set(actionBusy.value).add(k) }
function actUnlock(k) {
  const next = new Set(actionBusy.value)
  next.delete(k)
  actionBusy.value = next
}
function cardActionLocked(aid) { return aid != null && actLocked('member-' + aid) }
function participationLocked(pid, aid) { return actLocked('part-' + pid) || cardActionLocked(aid) }
function invitationActivityId(id) {
  if (detail.value && String(detail.value.invitation_id) === String(id)) return detail.value.activity_id || detail.value.id
  return mine.value.find(p => String(p.invitation_id) === String(id))?.activity_id
}
function invitationLocked(id) { return actLocked('inv-' + id) || cardActionLocked(invitationActivityId(id)) }
function lockActionKeys(keys) {
  const distinct = [...new Set(keys)]
  if (distinct.some(actLocked)) return null
  const sessionToken = token.value
  distinct.forEach(actLock)
  return () => { if (token.value === sessionToken) distinct.forEach(actUnlock) }
}
// 2026-11-20 任务 1：报名类操作的即时加载态。signupPending 独立于 signupBusy，
// 避免 requestSignup 置位后被 signup() 开头的 signupBusy 守卫拦住；resignupBusy
// 管提示条/「我的活动」的重新报名；signupLocked 统一给提示条按钮做防重复点击。
const signupPending = ref(false)
const resignupBusy = ref(false)
const signupLocked = computed(() => signupPending.value || signupBusy.value || resignupBusy.value)
// 任务 7（2026-11-21）：重报握手把 busy 从 resignupBusy 交给 signupPending（条件确认框
// 打开期间后者为 true）。提示条只认 resignupBusy 会在弹框期间回退成「点这里重新报名」；
// 呈现层合并两者，请求/确认状态机保持不变。
const withdrawNoticeBusy = computed(() => resignupBusy.value || signupPending.value || signupBusy.value)
// 2026-11-20 任务 2：「还有名额」开关（纯前端过滤，默认关）。
const onlyHasSeats = ref(false)
const publishBusy = ref(false)
// 2026-12-16 多窗口多账号：token 存 sessionStorage 按窗口/标签隔离（刷新保留、关窗清除），
  // 单个浏览器多开窗口可各登一个账号。旧版 localStorage token 首次加载时迁移并删除，
  // 已登录窗口刷新不掉线，之后新开窗口不再继承。
  const token = ref((() => {
    try {
      let t = sessionStorage.getItem('token') || ''
      const legacy = localStorage.getItem('token')
      if (legacy) { localStorage.removeItem('token'); if (!t) { t = legacy; sessionStorage.setItem('token', t) } }
      return t
    } catch (_) { return '' }
  })())
const user = ref(token.value ? (readIdentity(localStorage.getItem('apiBase') || '') || { id: null, nickname: '已登录用户', account: '' }) : null)
const sessionSynced = ref(false), sessionSyncFailed = ref(false)
const sessionExpiredNotice = ref('')
const networkOnline = ref(navigator.onLine)
const hallCached = ref(false)
const writesUnavailable = computed(() => !networkOnline.value || (token.value && (!sessionSynced.value || hallCached.value)))
const account = ref(''), password = ref(''), nickname = ref('')
const msg = ref('')
const firstHallGuideVisible = ref(false)
const NEW_ACCOUNT_HALL_GUIDE_PENDING_KEY = 'cb_new_account_hall_guide_pending'
// 2026-11-19 靶子 B：接受递补成功后横幅内嵌的入口（只由 accept() 成功分支设置）。
const msgAction = ref(null) // { text, label, run }
const acceptSuccess = ref(null)
// G19（2026-11-20）：通知目标跳转链的本地呈现状态——待高亮的参与记录 id 与邀请失效提示。
const highlightPartId = ref(null)
const notifInviteMissing = ref(null) // { activityId }
function goSignedFromAccept() { acceptSuccess.value = null; myTab.value = 'signed'; go('my') }
// 任务 3（2026-11-15）：登录失败时在报错下方给出注册引导（通用一句，不区分账号是否存在）。
const loginHint = ref(false)
// 2026-11-17：注册独立页与登录/注册反馈浮层（呈现层状态，不改业务逻辑）。
const regErrors = ref({ account: '', nickname: '' })
const loginErrors = ref({ account: '', password: '' })
const showPwdLogin = ref(false), showPwdReg = ref(false)
const authReturn = ref(null)
const regPwdServerError = ref('')
const regPwdError = ref('')
const regFormError = ref('')
const passwordConfirm = ref('')
const regConfirmError = ref('')
const authModal = ref({ visible: false, title: '提示', text: '', focusAfter: null, confirmLabel: '', cancelLabel: '', onConfirm: null, onClose: null, confirmed: false })
const authModalBtn = ref(null)
const authModalCancelBtn = ref(null)
const authModalCard = ref(null)
const authModalConfirmBtn = ref(null)
const authModalInput = ref(null)
// 打开浮层前记录触发元素，关闭时（无 focusAfter 的路径）把焦点还回去。
let authModalTrigger = null
const hall = ref([]), detail = ref(null), mine = ref([]), organized = ref([]), notifs = ref([]), unread = ref(0)
// 任务 6（2026-11-19）：通知总条数（后端 /notifications 的 total），页签与顶部计数统一用它。
const notifTotal = ref(0)
const notifAllTotal = ref(0)
// 阶段三 CEM-10（2026-11-15）：我的信用（信用分 + 流水，GET /me/credit）。
const credit = ref(null), creditEntries = ref([])
// 阶段四 CEM-09（2026-11-15）：举报 / 出勤申诉 / 账号恢复 / 治理工作台。
const complaintForm = ref({ category: '', reason: '' })
const complaintTarget = ref('activity')   // 'activity' 举报活动 | 'organizer' 举报组织者
const reportOpen = ref(false)   // 详情页举报表单是否展开
const complaintBusy = ref(false)
const appealForm = ref({ reason: '' })
const appealBusy = ref(false)
const myAppeals = ref([]), myComplaints = ref([])
const recoveryForm = ref({ account: '', request_type: 1, reason: '', contact: '' })
const recoveryStep = ref('nav')
const recoveryMine = ref(loadRecoveryMine())   // 本机保存的 {id, query_token}（localStorage 'cb_recovery'）
const recoveryQueryForm = ref({
  id: recoveryMine.value ? String(recoveryMine.value.id) : '',
  query_token: recoveryMine.value ? recoveryMine.value.query_token : '',
})
const recoveryStatusData = ref(null)
const recoveryBusy = ref(false), recoveryQueryBusy = ref(false)
const resetForm = ref({ credential: '', new_password: '', confirm_password: '' }), resetBusy = ref(false)
const resetConfirmError = ref('')
const {
  adminData, adminLoading, adminBusyKey, adminResetCred, adminUserQuery, adminUserStatusFilter,
  adminUserBannedFilter, adminUserIsAdminFilter, adminActivitiesPath, adminActivityStatusFilter,
  adminActivityDelistedFilter, adminUserDetail, adminUserDetailLoading, adminUserDetailError,
  adminBanTarget, adminBanImpact,
  adminBanImpactBusy, adminBanForm, adminAppointForm, adminAttOpenId, adminAttRows, adminAttLoading,
  adminAttError, adminAttSeq, emptyAdminData, adminUsersPath, adminSections, adminSectionSummary,
  adminCollapsed, toggleAdminSection, jumpToAdminSection, adminActionText, impactTitles, loadAdmin,
  loadAdminUsers, loadAdminActivities, openAdminUserDetail, closeAdminUserDetail, adminExtKey, adminExtForm,
  toggleDeadlineExt, submitDeadlineExtension, handleComplaint,
  reviewAppeal, reviewRecovery, handleCreditReview, openBanImpact, banUser, retryDecision, unbanUser,
  delistActivity, relistActivity, isAdminOrganizerRow, adminAttResultText, adminAttCheckinAt,
  loadAdminAttendance, toggleAdminAttendance, submitOrganizerAttendance, appointAdmin, revokeAdmin,
} = useAdminGovernance({
  user, token, api, rememberListPage, pagedItems, showMsg, friendlyErr, modalConfirm, modalPrompt,
})

            // {reqId, account, credential, expires_at}：仅显示一次




// DG-ADM-01（2026-11-20）：活动治理里的出勤名单展开与组织者本人出勤核对。


                    // 快速切换活动时丢弃旧请求的响应

// UI pagination metadata only; source arrays and business caches keep their meaning.
const listPageInfo = ref({}), listEpoch = ref({ hall: 0, my: 0, org: 0, notif: 0, login: 0 })
const myListPager = ref(null)



// 首次完整加载后只初始化未手动操作的项；标记阻止后续刷新覆盖折叠状态，切换会话才重置。





function rememberListPage(key, response, fallbackSize = 50) {
  const rows = pagedItems(response)
  listPageInfo.value[key] = { page: pageOf(response), pageSize: response?.pageSize || response?.size || fallbackSize,
    total: Number.isInteger(response?.total) ? response.total : rows.length,
    remote: !Array.isArray(response) && Number.isInteger(response?.total) }
  return rows
}
watch(token, () => { listPageInfo.value = {} })
watch(token, () => {
  ++notifReadSeq
  notifPage.value = 1
  notifHasMore.value = false
  notifTotal.value = 0
  notifAllTotal.value = 0
})
const hallPage = ref(0), hallHasMore = ref(false), hallMoreBusy = ref(false)
// G07：搜索覆盖当前类别全部页；含防抖阶段，不把尚未读取完整误报为零结果。
const hallMoreError = ref('')
const hallSearchBusy = computed(() => !!q.value.trim() && (hallLoading.value || hallMoreBusy.value || (hallHasMore.value && !hallMoreError.value)))
const hallSearchIncomplete = computed(() => !!q.value.trim() && (hallLoading.value || hallHasMore.value || !!hallMoreError.value))
let hallReadSeq = 0, hallSweepSeq = null
const myPage = ref(0), myHasMore = ref(false), myMoreBusy = ref(false)
const orgPage = ref(0), orgHasMore = ref(false), orgMoreBusy = ref(false)
let myReadSeq = 0, orgReadSeq = 0
const myRetryAppend = ref(false), orgRetryAppend = ref(false)
const notifPage = ref(1), notifPageSize = ref(API_PAGE_SIZE), notifHasMore = ref(false), notifMoreBusy = ref(false), notifDeleteBusy = ref(false)
const notifListRoot = ref(null), notifFailedPage = ref(null)
let notifReadSeq = 0
// 未读页签仅筛当前原始 API 页里的已读状态；类型筛选由通知接口处理。
const notifFilter = ref('all')
const notifType = ref('')

function notifTypeParam() { return (NOTIF_TYPE_GROUPS.find(g => g.key === notifType.value)?.types || []).join(',') }
function setNotifType(key) { notifType.value = key; loadNotif() }
// 通知类型仅改披露呈现；六档映射、接口参数与 setNotifType 保持原样。
const notifTypeMenuOpen = ref(false), notifTypeBtn = ref(null), notifTypeMenuRoot = ref(null)
const notifTypeMenuPlacement = ref({})

function closeNotifTypeMenu(refocus = true) {
  if (!notifTypeMenuOpen.value) return
  notifTypeMenuOpen.value = false
  if (refocus) nextTick(() => notifTypeBtn.value?.focus({ preventScroll: true }))
}
function toggleNotifTypeMenu() {
  if (notifTypeMenuOpen.value) { closeNotifTypeMenu(); return }
  const frame = notifTypeBtn.value.closest('.notif-filter-left').getBoundingClientRect()
  const headerBottom = Math.max(0, document.querySelector('header')?.getBoundingClientRect().bottom || 0)
  const tabbarHeight = document.querySelector('.tabbar')?.getBoundingClientRect().height || 0
  const below = Math.max(0, window.innerHeight - tabbarHeight - frame.bottom - 16)
  const above = Math.max(0, frame.top - headerBottom - 16)
  const upwards = below < 300 && above > below
  notifTypeMenuPlacement.value = {
    top: upwards ? 'auto' : 'calc(100% + 8px)',
    bottom: upwards ? 'calc(100% + 8px)' : 'auto',
    maxHeight: Math.max(62, Math.floor(upwards ? above : below)) + 'px',
  }
  // 开层不抢焦点；Tab 自然进入选项，不修改 body 锁或滚动位置。
  notifTypeMenuOpen.value = true
}
function onNotifTypeOutsideClick(e) {
  if (notifTypeMenuOpen.value && !notifTypeMenuRoot.value?.contains(e.target)) closeNotifTypeMenu()
}
function onNotifTypeFocusOut(e) {
  if (e.relatedTarget && !notifTypeMenuRoot.value?.contains(e.relatedTarget)) closeNotifTypeMenu(false)
}
watch([view, token, () => user.value?.id], () => closeNotifTypeMenu(false), { flush: 'sync' })
const q = ref(''), category = ref(''), timeSlot = ref('')
// 2026-11-22：大厅筛选拆「日期 × 时段」两维；dateFilter 为空 = 不限日期，custom 时用 datePick（YYYY-MM-DD）。
const dateFilter = ref(''), datePick = ref('')
// 指定日期属于日期筛选；搜索词不计入筛选按钮的激活项数。
const hallFilterActiveCount = computed(() => [dateFilter.value, timeSlot.value, campus.value, category.value, onlyHasSeats.value].filter(Boolean).length)
// 任务 2（2026-11-11）：登录页侧栏的大厅摘要（公开接口，未登录也能看）。
const loginHall = ref([])
const activityCategories = ['羽毛球', '桌游', '学习组', '其他']
const loginPreviewQuery = ref('')
const loginPreviewCategory = ref('')
const loginPreviewPath = computed(() => {
  let path = '/activities?order=preview'
  const keyword = loginPreviewQuery.value.trim()
  if (keyword) path += '&q=' + encodeURIComponent(keyword)
  if (loginPreviewCategory.value) path += '&category=' + encodeURIComponent(loginPreviewCategory.value)
  return path + '&' + pageQuerySize(10).toString()
})
let loginHallReadSeq = 0, loginPreviewSearchTimer = null
const loginPreviewLoading = ref(false)
function filterLoginPreview(items) {
  return loginPreviewCategory.value ? items.filter(a => a.category === loginPreviewCategory.value) : items
}
// 修复项 5（2026-11-22）：侧栏预览的空态/失败态只影响呈现，不改数据与接口。
const loginHallError = ref(false)
const loginPreviewItems = ref(null)
const loginPreviewEmptyText = computed(() => {
  if (loginHallError.value) return '大厅活动暂时无法读取，登录后可在大厅查看。'
  if (loginPreviewLoading.value || !listPageInfo.value['login-preview']) return '正在读取大厅活动…'
  const keyword = loginPreviewQuery.value.trim()
  if (keyword) return `没有找到含「${keyword}」的活动，换个关键词试试`
  if (loginPreviewCategory.value) return `当前筛选（「${loginPreviewCategory.value}」分类）下暂无活动，换个条件试试`
  return '大厅暂无活动，登录后可稍后再来看看。'
})
// 翻页后把侧栏内部列表回到顶部；页面本身不因分页控件而跳动（scroll-on-page=false）。
function resetLoginPreviewScroll() {
  if (loginPreviewItems.value) loginPreviewItems.value.scrollTop = 0
}
// 任务 9：深色模式开关（localStorage 'theme' 持久化；首次访问跟随系统偏好）。
const darkMode = ref(localStorage.getItem('theme')
  ? localStorage.getItem('theme') === 'dark'
  : (typeof window !== 'undefined' && !!window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches))
// 配色方案（与深色模式独立组合，localStorage 'accent' 持久化）。
const ACCENTS = { violet: '星紫', lagoon: '湖青', sunset: '晚霞' }
const accent = ref('violet')
const heroCanvas = ref(null)
// 类别色：卡片色条、类别徽章、名额环、星图共用（CSS 变量 --cat）。
const CAT_COLORS = { 羽毛球: '#8b6ff0', 桌游: '#a78bfa', 学习组: '#7c5cf0', 其他: '#b79cff' }
const CAT_INK = { 羽毛球: '#2e1065', 桌游: '#3b1d8f', 学习组: '#2e1065', 其他: '#4c2a9e' }
function catStyle(category, i) { return { '--cat': CAT_COLORS[category] || CAT_COLORS['其他'], '--cat-ink': CAT_INK[category] || CAT_INK['其他'], '--i': i } }
// 卡片聚光：指针位置写进 CSS 变量，由 CSS 画跟随光斑（只在有鼠标的设备上可见）。
function spot(e) {
  const r = e.currentTarget.getBoundingClientRect()
  e.currentTarget.style.setProperty('--mx', (e.clientX - r.left) + 'px')
  e.currentTarget.style.setProperty('--my', (e.clientY - r.top) + 'px')
}
const reduceMotion = () => typeof window !== 'undefined' && !!window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches
// 首屏星图：四种类别色的小点缓慢漂移，彼此靠近时连线——一个人找到搭子的样子。
// 指针附近的点会被吸过来；页面隐藏时暂停；减少动态效果时只画一帧。
let heroStop = null
function startConstellation(cv) {
  if (heroStop) heroStop()
  if (!cv || typeof ResizeObserver === 'undefined') return
  const ctx = cv.getContext('2d'), colors = Object.values(CAT_COLORS)
  let w = 0, h = 0, raf = 0, pointer = null
  const dots = []
  function resize() {
    const dpr = Math.min(2, window.devicePixelRatio || 1)
    w = cv.clientWidth; h = cv.clientHeight
    cv.width = w * dpr; cv.height = h * dpr; ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    const want = Math.round(Math.min(70, w * h / 5200))
    while (dots.length < want) dots.push({ x: Math.random() * w, y: Math.random() * h, vx: (Math.random() - .5) * .35, vy: (Math.random() - .5) * .35, r: 1.6 + Math.random() * 2.4, c: colors[dots.length % 4] })
    dots.length = want
  }
  function frame() {
    ctx.clearRect(0, 0, w, h)
    for (const d of dots) {
      if (pointer) { const dx = pointer.x - d.x, dy = pointer.y - d.y; if (dx * dx + dy * dy < 26000) { d.vx += dx / 9000; d.vy += dy / 9000 } }
      d.vx *= .985; d.vy *= .985; d.x += d.vx; d.y += d.vy
      if (d.x < 0 || d.x > w) d.vx *= -1
      if (d.y < 0 || d.y > h) d.vy *= -1
    }
    for (let i = 0; i < dots.length; i++) for (let j = i + 1; j < dots.length; j++) {
      const a = dots[i], b = dots[j], q = (a.x - b.x) ** 2 + (a.y - b.y) ** 2
      if (q < 9000) {
        const g = ctx.createLinearGradient(a.x, a.y, b.x, b.y)
        g.addColorStop(0, a.c); g.addColorStop(1, b.c)
        ctx.globalAlpha = (1 - q / 9000) * .55; ctx.strokeStyle = g; ctx.lineWidth = 1.1
        ctx.beginPath(); ctx.moveTo(a.x, a.y); ctx.lineTo(b.x, b.y); ctx.stroke()
      }
    }
    ctx.globalAlpha = 1
    for (const d of dots) { ctx.fillStyle = d.c; ctx.beginPath(); ctx.arc(d.x, d.y, d.r, 0, Math.PI * 2); ctx.fill() }
    if (!reduceMotion() && !document.hidden) raf = requestAnimationFrame(frame)
  }
  const host = cv.parentElement
  const onMove = e => { const r = cv.getBoundingClientRect(); pointer = { x: e.clientX - r.left, y: e.clientY - r.top } }
  const onLeave = () => { pointer = null }
  const onVis = () => { cancelAnimationFrame(raf); if (!document.hidden) frame() }
  const ro = new ResizeObserver(() => { resize(); if (reduceMotion()) frame() })
  ro.observe(cv)
  host.addEventListener('pointermove', onMove); host.addEventListener('pointerleave', onLeave)
  document.addEventListener('visibilitychange', onVis)
  resize(); frame()
  heroStop = () => { cancelAnimationFrame(raf); ro.disconnect(); host.removeEventListener('pointermove', onMove); host.removeEventListener('pointerleave', onLeave); document.removeEventListener('visibilitychange', onVis); heroStop = null }
}
watch(heroCanvas, cv => startConstellation(cv))
// 任务 4：演示模式开关。普通用户默认看不到页脚恢复按钮；演示时在地址后加
// ?demo=1 一次即可开启（写入 localStorage 'demoMode'），页脚出现恢复入口与退出按钮。
const demoMode = ref(localStorage.getItem('demoMode') === '1')
// 任务 3：已展开的通知折叠组（key 含类型，见 groupedNotifs）。
const expandedGroups = ref(new Set())
// 任务 19：退出后的明显提示条（带重新报名入口），5 秒后自动消失。
const withdrawNotice = ref(null)
// 任务 7：组织者名单视图的数据与错误。
const rosterActivity = ref(null), rosterError = ref('')
const detailRosterState = ref(null), rosterState = ref(null)
const rosterTargetId = ref(null), rosterLoading = ref(false)
let rosterSeq = 0
const activityEditId = ref(null)
// 阶段二 CEM-08（2026-11-15）：详情页签到与出勤反馈状态。
const checkinCode = ref(null)          // {code, seconds_left, window_start, window_end}
const checkinFetchedAt = ref(0)        // 拉取签到码时的本地时间戳（算剩余秒数用）
const checkinFetching = ref(null)      // 去重：正在拉取的 activity id（null = 空闲）
const checkinAutoLoadAt = ref(0)       // ST-11-08：窗内自动读码的上次尝试时间（节流 10 秒）
const attendanceList = ref([])         // 组织者出勤核对行（每行补 _result / _evidence）
const evalForm = ref({ rating: 5, content: '' })
const evalBusy = ref(false)
const savingAttendanceId = ref(null)   // 正在保存的 user_id（按行禁用）
const form = ref({ title: '', category: '', location: '', capacity: 4, deadline: '', start_time: '', end_time: '', description: '', conditions: '' })
// 任务 16（2026-11-19）：发布表单三个时间栏的就地格式报错（失焦校验，输入过程中不闪）。
const dtErrors = ref({ deadline: '', start_time: '', end_time: '' })
const publishErrors = ref({ title: '', category: '', location: '', capacity: '', description: '', conditions: '' })
const rescheduleErrors = ref({ deadline: '', start_time: '', end_time: '' })
// 2026-11-17：发布活动的封面选择（默认轮换 / 图库 / 上传），与表单数据分开存。
const coverChoice = ref('default')       // 'default' | 'gallery' | 'upload'
const coverGallery = ref('')             // '/img/cover-N.webp'
const coverUploaded = ref('')            // '/uploads/<uuid>.<ext>'
const coverUploading = ref(false)
const coverUploadError = ref('')
const selectedCover = computed(() => {
  if (coverChoice.value === 'gallery') return coverGallery.value
  if (coverChoice.value === 'upload') return coverUploaded.value
  return ''
})
// 2026-11-17：详情页组织者视角的封面编辑（独立状态，打开详情时按 cover_url 回显）。
const editCoverChoice = ref('default')
const editCoverGallery = ref('')
const editCoverUploaded = ref('')
const editCoverUploading = ref(false)
const editCoverError = ref('')
const editCoverBusy = ref(false)
const editSelectedCover = computed(() => {
  if (editCoverChoice.value === 'gallery') return editCoverGallery.value
  if (editCoverChoice.value === 'upload') return editCoverUploaded.value
  return ''
})
// 任务 11：演示快捷登录改为下拉自选，默认不选组织者号。
const quickAccount = ref('')
// 任务 5：校区筛选（地点文本派生，不加字段）。
const campus = ref('')
// 任务 8/18：每秒刷新一次的时钟，驱动报名截止倒计时与递补邀请剩余秒数。
const nowTick = ref(Date.now())
const hallSearchExamples = ['试试搜：羽毛球、自习', '试试搜：拼饭、二食堂', '试试搜：拍照、外拍', '试试搜：桌游、考研']
const hallSearchPlaceholder = computed(() => hallSearchExamples[Math.floor(nowTick.value / 4000) % hallSearchExamples.length])
// 任务 9：留言草稿（详情页）与回复草稿（按留言 id）。
const messageDraft = ref('')
// 任务 17（2026-11-10）：本人发过的留言及组织者回复（GET /api/activities/{id}/messages）。
const myMessages = ref([])
const replyDrafts = ref({})
// 任务 21：活动自身状态表（activity_id -> status），/api/my 不含活动状态，
// 由公开的 /api/activities 补齐，用于隐藏已取消活动的「重新报名」。
const activityStatusMap = ref({})
// 任务 10：候补排名缓存（参与 id -> 名次），/api/my 无 rank 时由详情接口补齐。
const waitingRanks = ref({})
// 任务 10：改密码表单。
const pwForm = ref({ oldPw: '', newPw: '', confirmPw: '' })
const pwBusy = ref(false)
const pwConfirmError = ref('')
// G01：个人资料页（昵称 + 本人可选联系方式）。联系方式只在资料页读取/编辑，
// 不进入活动公开详情、名单或其他用户视图。
const {
  profileForm, profileErrors, profileError, profileBusy, profileLoading, profileLoaded, invalidateProfile,
  openProfile, saveProfile,
} = useProfile({
  user, view, token, go, api, friendlyErr, showMsg,
})





// 任务 2：改时间表单（组织者视角，仅报名截止前）。
// G24：activityId 仅作前端草稿归属标记（不提交、不新增业务字段），防止把 A 的草稿改到 B 上。
const rescheduleOpen = ref(false)
const rescheduleForm = ref({ deadline: '', start_time: '', end_time: '', activityId: null })
const rescheduleBusy = ref(false)
// 任务 12：自定义日期时间选择器状态（target: 'form' 发布表单 | 'reschedule' 改时间）。
const picker = ref(null)
const pickerYear = ref(2026), pickerMonth = ref(11), pickerDay = ref(9), pickerHour = ref(18), pickerMinute = ref(0)
// 任务 18：已触发过自动刷新的过期邀请（按活动 id 去重，避免每秒重复拉取）。
const expiredRefreshed = ref(new Set())
let tickTimer = null
// 任务 1（2026-11-14）：提示条自动消失按实例 id 比对，避免旧定时器清掉同文案的新提示。
let msgSeq = 0
function showMsg(text, ms = 5000) {
  if (sessionExpiredNotice.value && !token.value) { msg.value = sessionExpiredNotice.value; return }
  const id = ++msgSeq
  msg.value = text
  // 只有当前 msg 仍是本条文案时才清空：避免旧定时器误删期间直接赋值设置的报错。
  if (ms) setTimeout(() => { if (msgSeq === id && msg.value === text) msg.value = '' }, ms)
}
// 认证成功文案不转为失败浮层；退出时清掉已过期的成功横幅。
function isAuthSuccessMsg(text) {
  return text === '登录成功' || text === '注册成功，已自动登录'
}
// G24（2026-11-20）：详情请求序号。切换活动后旧请求迟到返回时按序号丢弃，
// 避免把上一个活动的详情/错误提示盖到当前页面；同活动刷新同样递增序号（视为最新请求）。
let detailSeq = 0
// 任务 9（2026-11-16）：候补成功提示写明 2 分钟确认窗口（窗口本身仍为 120 秒，SRS R3）。
function waitlistMsg(rank) {
  const base = rank ? `你已进入候补队列，第 ${rank} 名` : '你已进入候补队列'
  return base + '。收到递补邀请后请在 2 分钟内确认，超时顺延给下一位'
}
// 任务 1（2026-11-19）：候补报名时给时间冲突非阻塞提醒。后端有意不拦候补
// （只在接受递补转正式时查冲突），前端只按「我」的正式报名做提醒。
// 任务 1（2026-11-19）：/my 的报名记录只有 start_time、没有 end_time，
// 缺失时按 activity_id 拉一次活动详情补 end_time；拉取失败就跳过该条，绝不阻断提醒主流程。
async function conflictingFormalTitles(a) {
  if (!a || !a.start_time || !a.end_time) return []
  const s = parseShanghai(a.start_time), e = parseShanghai(a.end_time)
  if (!(s < e)) return []
  const selfId = a.activity_id || a.id
  const titles = []
  for (const p of mine.value) {
    if (!p || p.status !== 'FORMAL') continue
    if ((p.activity_id ?? p.id) === selfId) continue
    if (!p.start_time) continue
    let endTime = p.end_time
    if (!endTime && p.activity_id != null) {
      try {
        const det = await api('/activities/' + p.activity_id)
        if (det && det.end_time) endTime = det.end_time
      } catch (_) { /* 详情拉取失败：跳过该条，不影响报名提示 */ }
    }
    if (!endTime) continue
    const ps = parseShanghai(p.start_time), pe = parseShanghai(endTime)
    if (!(ps < pe)) continue
    // 起止严格重叠才算冲突，首尾相接不算。
    if (ps < e && s < pe) titles.push(p.title || ('活动 #' + p.activity_id))
  }
  return titles
}

const headers = () => token.value ? { 'Authorization': 'Bearer ' + token.value, 'Content-Type': 'application/json' } : { 'Content-Type': 'application/json' }
// 手机原生 App 用：后端不在本机时，在此填电脑地址（如 http://192.168.1.5:8080），留空则用当前页面地址（网页/PWA 默认）
const apiBase = ref(localStorage.getItem('apiBase') || '')
// 后端地址只在 Capacitor 原生 App 里才需要（页面不在服务器上，相对 /api/ 走不通，
// 须指明后端地址）；网页 / PWA 与后端同源，默认就是当前地址，不用填也不显示（2026-11-10 用户问）。
const isCapacitor = ref(typeof window !== 'undefined' && !!window.Capacitor)
function saveApiBase() { localStorage.setItem('apiBase', apiBase.value.trim()) }
// 2026-11-15 规格：统一走 /api/v1，解包 envelope；失败时抛出带 code / data 的错误。
function newIdemKey() {
  try { if (typeof crypto !== 'undefined' && crypto.randomUUID) return crypto.randomUUID() } catch (_) { /* 老浏览器兜底 */ }
  return 'idem-' + Date.now() + '-' + Math.random().toString(36).slice(2)
}
// G12（2026-11-20）：按操作缓存幂等键，结果不确定时重试沿用原键。
const idemKeyCache = new Map()
function idemKeyFor(scope) {
  if (!idemKeyCache.has(scope)) idemKeyCache.set(scope, newIdemKey())
  return idemKeyCache.get(scope)
}
function clearIdemKey(scope) { idemKeyCache.delete(scope) }
// 同一逻辑请求经冲突确认后换了载荷：不确定失败的重试必须连同确认阶段一起保留。
const pendingConfirmations = new Map()
async function postRetryable(path, body) {
  const scope = 'POST:' + path + ':' + JSON.stringify(body ?? null)
  const key = idemKeyFor(scope), sessionToken = token.value
  try {
    const result = await api(path, 'POST', body, { idempotencyKey: key })
    if (token.value === sessionToken) clearIdemKey(scope)
    return result
  } catch (e) {
    if (token.value === sessionToken && !isUncertainErr(e)) clearIdemKey(scope)
    throw e
  }
}
// 无 HTTP 状态（如网络错误）或 5xx 时，无法确定写入是否完成。
// G12：IDEMPOTENCY_IN_PROGRESS 表示原请求仍在执行、结果未定，同样按不确定处理：
// 调用方据此保留原幂等键重试，不得清键，提示处理中可重试。
function isUncertainErr(e) {
  if (e?.code === 'IDEMPOTENCY_IN_PROGRESS') return true
  const status = e?.status
  return !status || status >= 500
}
function apiFail(message, code, data, status) {
  const e = new Error(message || '请求失败')
  e.code = code
  e.data = data
  if (status) e.status = status
  return e
}
let serverOffsetMs = 0
// G13 单调守卫：最近一次采用的校准所对应的服务端时刻；旧回执不得把时钟回拨。
let serverCalibratedServerMs = 0
function calibratedNow() { return Date.now() + serverOffsetMs }
function unwrapEnvelope(j, r) {
  const status = r.status
  const isObj = !!j && typeof j === 'object' && !Array.isArray(j)
  const hasEnvelope = isObj && ('data' in j || 'error' in j || 'ok' in j || 'success' in j || 'code' in j)
  if (!hasEnvelope) {
    if (!r.ok) {
      const m = (isObj && (j.message || j.error || j.msg)) || ('请求失败 ' + status)
      throw apiFail(m, status, isObj ? j : null, status)
    }
    return j
  }
  const errObj = isObj && j.error && typeof j.error === 'object' ? j.error : null
  const okFlag = isObj ? (j.ok ?? j.success) : undefined
  const code = isObj ? j.code : undefined
  const codeOk = code === undefined || code === null || [0, 200, '0', '200', 'OK', 'SUCCESS', 'ok', 'success'].includes(code)
  if (!r.ok || errObj || okFlag === false || (okFlag === undefined && !codeOk)) {
    const message = (errObj && (errObj.message || errObj.msg)) || (isObj && (j.message || j.msg))
      || (typeof j.error === 'string' ? j.error : '') || ('请求失败 ' + status)
    const errCode = (errObj && (errObj.code ?? errObj.error_code)) ?? code ?? status
    const errData = errObj ? (errObj.data ?? null) : (isObj ? (j.data ?? null) : null)
    if (errCode === 'ACCOUNT_RESTRICTED' && user.value && !user.value.restricted) {
      clearAccountState()
      user.value = { ...user.value, banned: true, restricted: true }
      view.value = 'restricted'
    }
    throw apiFail(message, errCode, errData, status)
  }
  let data = isObj && 'data' in j ? j.data : j
  // 分页元信息在 envelope 外层时合并进 data，避免丢失 has_more / total。
  if (isObj && j.meta && data && typeof data === 'object' && !Array.isArray(data)) {
    data = typeof j.meta === 'object' ? { ...j.meta, ...data } : data
  }
  if (isObj && j.serverTime) {
    const st = parseShanghai(j.serverTime)
    if (Number.isFinite(st)) {
      // G13 单调守卫：候选校准时刻早于已采用校准时刻超过 1000ms 容差的，
      // 一律视为旧回执（幂等重放）而忽略；正常新响应的校准效果不变。
      if (st >= serverCalibratedServerMs - 1000) {
        serverCalibratedServerMs = Math.max(serverCalibratedServerMs, st)
        serverOffsetMs = st - Date.now()
        // G13：首帧立即校时，不能等下一秒 tick 才修正已过期/剩余61分钟的错误入口。
        nowTick.value = st
      }
    }
  }
  return data
}
async function api(path, method = 'GET', body, opts = {}) {
  if (method !== 'GET' && method !== 'HEAD' && writesUnavailable.value && path !== '/login') {
    requireLiveConnection()
    throw apiFail('当前离线或同步未完成，操作暂不可用，请联网并同步后再试', 'OFFLINE_READ_ONLY', null, 400)
  }
  const requestToken = token.value
  if (requestToken && !['GET', 'HEAD'].includes(method) && path !== '/login') {
    if (!await ensureFreshSession(requestToken)) throw apiFail('登录状态暂无法核验，请联网后重试', 'SESSION_CHECK_FAILED', null, 503)
    if (requestToken !== token.value) throw apiFail('登录已失效，请重新登录后重试', 'UNAUTHORIZED', null, 401)
  }
  const root = (apiBase.value.trim().replace(/\/$/, '') || '') + '/api/v1'
  const h = headers()
  // 写操作带幂等键；同一逻辑操作重试时复用调用方传入的 key。
  if (method !== 'GET' && method !== 'HEAD') h['Idempotency-Key'] = opts.idempotencyKey || newIdemKey()
  const r = await fetch(root + path, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body) })
  const j = await r.json().catch(() => null)
  if (r.status === 401 && path !== '/login') expireSession(requestToken, j?.message || j?.error?.message)
  return unwrapEnvelope(j, r)
}
// 409 分流（G12）：仅业务冲突 CONFLICT 走「先让用户确认，再带 confirmConflict 与 conflictToken 重试」。
// IDEMPOTENCY_IN_PROGRESS 是结果不确定（见 isUncertainErr：保留原键、不弹确认）；
// IDEMPOTENCY_CONFLICT 与无 code 的其余 409 都是确定失败（普通报错、清键、不弹确认）。
// 重试 body 已变化，用新的幂等键，避免服务端回放上一次冲突响应。
function isConflict(e) {
  return !!e && e.code === 'CONFLICT'
}
function conflictText(e) {
  const d = e && e.data
  const conflict = Array.isArray(d?.conflicts) ? d.conflicts[0] : null
  if (conflict?.title && conflict.start_time && conflict.end_time) {
    const end = String(conflict.start_time).slice(0, 10) === String(conflict.end_time).slice(0, 10)
      ? fmtHM(conflict.end_time) : fmt(conflict.end_time)
    return `与已报名的「${conflict.title}」（${fmt(conflict.start_time)}–${end}）时间重叠，请先退出该活动或调整时间。`
  }
  return (d && (d.message || d.reason || d.detail)) || (e && e.message) || '当前状态已变化'
}
const CONFLICT_CANCELLED = Symbol('conflict-cancelled')
// ST-11-05：报名/接受邀请的冲突快照确认。409 响应带 conflicts 与 conflictToken 时，
// 先让用户确认，再带 confirmConflict: true 及原样 conflictToken 重试；
// 再次 409（令牌失效）时更新摘要与令牌、再次请用户确认；用户取消则停止。
// 重试 body 已变化，用新的幂等键，避免服务端回放上一次冲突响应。
async function postConfirmable(path, body, idempotencyKey, fallbackText, cancelText) {
  const sessionToken = token.value
  let pending = pendingConfirmations.get(idempotencyKey)
  let currentBody = pending ? pending.body : body
  let currentKey = pending ? pending.key : idempotencyKey
  for (;;) {
    try {
      const result = await api(path, 'POST', currentBody, { idempotencyKey: currentKey })
      pendingConfirmations.delete(idempotencyKey)
      return result
    } catch (e) {
      if (!isConflict(e)) {
        if (!isUncertainErr(e)) pendingConfirmations.delete(idempotencyKey)
        throw e
      }
      if (token.value !== sessionToken) throw e
      if (!await modalConfirm(conflictText(e) + (fallbackText ? '\n' + fallbackText : '') + '\n是否继续？')) {
        if (cancelText) showMsg(cancelText, 3000)
        return CONFLICT_CANCELLED
      }
      const nextBody = { ...(currentBody || {}), confirmConflict: true }
      if (e?.data?.conflictToken) nextBody.conflictToken = e.data.conflictToken
      const nextKey = newIdemKey()
      pendingConfirmations.set(idempotencyKey, { body: nextBody, key: nextKey })
      currentBody = nextBody
      currentKey = nextKey
    }
  }
}
// 任务 5：只改展示文案，不改语义。放弃候补 = WITHDRAWN 且仍在排队记录里
// （详情 my_queued_at 有值；/api/my 的 queued_at 有值且 joined_at 为空）。
// 正式成员退出 = WITHDRAWN 且 joined_at 有值（detail 无排队时间）。
function isQueuedWithdrawDetail(d) { return !!d && d.my_status === 'WITHDRAWN' && !!d.my_queued_at }
function isQueuedWithdrawRecord(p) { return !!p && p.status === 'WITHDRAWN' && !!p.queued_at && !p.joined_at }
// 详情对象看 my_status，/api/my 记录看 status；组织者名单仍用 statusText()。
function myStatusText(obj) {
  if (!obj) return ''
  const st = obj.my_status !== undefined ? obj.my_status : obj.status
  if (['WAITING', 'INVITED'].includes(st) && queueClosed(obj)) return queueResultText(obj)
  // G14：EXPIRED 行优先显示后端下发的结果说明（如「报名已截止，未获得名额」），无 note 时仍为「已过期」。
  if (st === 'EXPIRED' && obj.result_note) return obj.result_note
  if (st !== 'WITHDRAWN') return statusText(st)
  const queued = obj.my_status !== undefined ? isQueuedWithdrawDetail(obj) : isQueuedWithdrawRecord(obj)
  return queued ? '已放弃候补' : '已退出'
}
// 任务 10：候补名次（优先 /api/my 自带的 rank 字段，其后是详情接口补的缓存）。
function rankOf(p) { return queueClosed(p) ? undefined : (p.my_rank ?? p.rank ?? waitingRanks.value[p.id]) }
// 任务 21：已取消活动不显示「重新报名」（参与状态 CANCELLED 本身不在候选中）。
function showResignup(p) {
  return ['WITHDRAWN', 'EXPIRED'].includes(p.status) && activityStatusMap.value[p.activity_id] !== 'CANCELLED'
}
// 任务 8：报名截止倒计时（只显示，不改变报名判定逻辑；每秒由 nowTick 刷新）。
// 补充任务 8（2026-11-15）：已过截止时置空——大厅卡片名额行不再重复
// 标题徽标上的「报名已截止」（statusLabel 负责）；详情页该文案本就有
// deadlinePassed 守卫，不受影响。
function deadlineCountdown(a) {
  if (!a || !a.deadline || ['CANCELLED', 'ENDED'].includes(a.status)) return ''
  const diff = parseShanghai(a.deadline) - nowTick.value
  if (diff <= 0) return ''
  const mins = Math.floor(diff / 60000)
  if (mins < 1) return '距截止还有不到 1 分钟'
  if (mins < 60) return `距截止还有 ${mins} 分钟`
  const h = Math.floor(mins / 60), r = mins % 60
  return r ? `距截止还有 ${h} 小时 ${r} 分钟` : `距截止还有 ${h} 小时`
}



// 任务 18：递补邀请剩余秒数。undefined = 无过期时间（不显示倒计时，
// 按钮照常可点）；null = 已过期；数字 = 剩余秒数。
function inviteSecondsLeft(exp) {
  if (!exp) return undefined
  const diff = parseShanghai(exp) - nowTick.value
  if (diff <= 0) return null
  return Math.floor(diff / 1000)
}
// 2026-11-17：详情页递补邀请倒计时文案（秒级，由 nowTick 每秒刷新）。
function inviteRemainText(exp) {
  const s = inviteSecondsLeft(exp)
  if (s === undefined || s === null) return ''
  return Math.floor(s / 60) + ' 分 ' + (s % 60) + ' 秒'
}
// 阶段二 CEM-08：签到码剩余秒数。以后端返回的 seconds_left 为初值，
// 减去本地已流逝的秒数；后端没给 seconds_left 时退回按 window_end 计算。
const checkinSecondsLeft = computed(() => {
  const c = checkinCode.value
  if (!c) return 0
  if (typeof c.seconds_left === 'number') {
    const elapsed = Math.floor((nowTick.value - checkinFetchedAt.value) / 1000)
    return Math.max(0, c.seconds_left - elapsed)
  }
  if (c.window_end) return Math.max(0, Math.floor((parseShanghai(c.window_end) - nowTick.value) / 1000))
  return 0
})



// 任务 9：深色模式切换（只用 REA v4 深色 token，见 style.css body.dark）。
function applyTheme() {
  document.body.classList.toggle('dark', darkMode.value)
  document.body.dataset.accent = accent.value
  localStorage.setItem('theme', darkMode.value ? 'dark' : 'light')
  localStorage.setItem('accent', accent.value)
}
function toggleTheme() { darkMode.value = !darkMode.value; applyTheme(); drawCapRings(false) }
function cycleAccent() {
  const keys = Object.keys(ACCENTS)
  accent.value = keys[(keys.indexOf(accent.value) + 1) % keys.length]
  applyTheme(); drawCapRings(false)
}
// 任务 4：退出演示模式（恢复按钮随之隐藏，功能本身保留，?demo=1 可再开）。
function exitDemoMode() { demoMode.value = false; localStorage.removeItem('demoMode') }
// 任务 2：报名是否可点——状态是前后端唯一口径（任务 1 定方案 (a) 后，
// READY 且截止未到会在一个 sweep 周期内自动翻回 OPEN；此处只按状态 + 截止展示）。
function deadlinePassed(a, at = nowTick.value) {
  if (!a || !a.deadline) return false
  return parseShanghai(a.deadline) <= at
}
// G14：只派生动作/文案，不擅自把服务端 WAITING 快照写成 EXPIRED。
function queueClosed(a, at = nowTick.value) {
  return !!a && (['READY', 'RUNNING', 'ENDED', 'CANCELLED'].includes(a.activity_status || a.status)
    || deadlinePassed(a, at))
}
function queueResultText(a) {
  const phase = a?.activity_status || a?.status
  if (phase === 'CANCELLED') return '活动已取消，候补已失效'
  if (phase === 'ENDED') return '活动已结束，未获得名额'
  return '报名已截止，未获得名额'
}
function joinsQueue(a) { return isFull(a) || Number(a?.waiting_count ?? a?.waiting ?? 0) > 0 }
function canLeaveParticipation(p) {
  if (p.status === 'FORMAL') return !activityStarted(p)
  return ['WAITING', 'INVITED'].includes(p.status) && !queueClosed(p)
    && (p.status !== 'INVITED' || inviteSecondsLeft(p.invitation_expires_at) !== null)
}
// G15：阶段或校准后的开始时刻均可关闭正式退出；提交时使用当下时间再核一次。
function activityStarted(a, at = nowTick.value) {
  if (!a) return false
  if (['RUNNING', 'ENDED'].includes(a.activity_status || a.status)) return true
  const ts = parseShanghai(a.start_time)
  return Number.isFinite(ts) && ts <= at
}
function canSignup(a) {
  if (!a) return false
  return a.status === 'OPEN' && !deadlinePassed(a)
}
// 任务 2：大厅卡片 / 详情标题的不可报标识文案（OPEN 无标识）。
function statusLabel(a) {
  if (!a) return ''
  if (a.status === 'CANCELLED') return '已取消'
  if (a.status === 'ENDED') return '已结束'
  if (a.status === 'RUNNING') return '进行中'
  if (deadlinePassed(a)) return '报名已截止'
  if (a.status === 'READY') return '报名未开始'
  return ''
}
// 任务 8（2026-11-21）：空串 / null / 纯空白 / 「无」都按“没有条件”呈现兜底指引；
// 只影响该指引的显示，不改条件行原文与确认框的已读条件语义。
function hasRealConditions(a) {
  const text = String(a?.conditions ?? '').trim()
  return !!text && text !== '无'
}
// ===== 2026-11-17：详情页行动卡辅助（呈现层；判定只用现有字段，不新增接口） =====
// 剩余名额 = 容量 − 正式 − 有效预留（§6.4.1「可用名额扣除有效预留」），不低于 0。
function remainingSeats(a) {
  if (!a) return 0
  const formal = a.formal_count ?? a.formal ?? 0
  const reserved = a.reserved_count ?? a.reserved ?? 0
  return Math.max(0, (a.capacity ?? 0) - formal - reserved)
}
// 「仅剩」阈值：剩余 ≤ 3 或占用（正式 + 预留）≥ 80% 容量。
function scarceSeats(a) {
  if (!a || !a.capacity) return false
  const formal = a.formal_count ?? a.formal ?? 0
  const reserved = a.reserved_count ?? a.reserved ?? 0
  return remainingSeats(a) <= 3 || (formal + reserved) >= a.capacity * 0.8
}
// 报名截止分级：>24h 充裕 / ≤24h 临期 / ≤1h 紧急 / 已过期。
function deadlineUrgency(a) {
  if (!a || !a.deadline) return 'expired'
  const ts = parseShanghai(a.deadline)
  if (!Number.isFinite(ts)) return 'expired'
  const diff = ts - nowTick.value
  if (diff <= 0) return 'expired'
  if (diff <= 3600 * 1000) return 'urgent'
  if (diff <= 24 * 3600 * 1000) return 'soon'
  return 'ample'
}
// 终态句：不写标题徽标上的状态词原词（已取消 / 已结束 / 报名已截止）。
// 注意：READY 按 SweepService 语义就是「截止已过、活动待开始」，所以 deadlinePassed 分支
// 必须先于 READY 判断；READY 且截止未到只存在于一个 sweep 周期内的瞬时窗口，
// 此时报名入口本就关闭，落到「暂时无法报名」才是实话（2026-11-17 验收发现：
// 旧写法先判 READY 会让已截止活动显示自相矛盾的「报名尚未开始」）。
function signupTerminalText(a) {
  if (!a) return ''
  if (['WAITING', 'INVITED'].includes(a.my_status) && queueClosed(a)) return queueResultText(a)
  // G14：详情默认视图同口径，EXPIRED 且有 result_note 时显示该结果说明。
  if (a.my_status === 'EXPIRED' && a.result_note) return a.result_note
  if (a.status === 'CANCELLED') return '组织者取消了本次活动'
  if (a.status === 'ENDED') return '活动已于 ' + fmtWeek(a.end_time) + ' 结束'
  if (a.status === 'RUNNING') return '活动正在进行中'
  if (deadlinePassed(a)) return '报名已于 ' + fmtWeek(a.deadline) + ' 截止'
  return '暂时无法报名'
}
// 行动卡主状态：参与状态优先，其次可报名，最后终态。
// 正式退出另由 G15 的开始时间守卫收起，不影响已报名状态和签到展示；
// 候补截止/终态的完整呈现另属 G14。
// CANCELLED 始终终态（旧实现也不显示退出按钮）。
const detailActionState = computed(() => {
  const a = detail.value
  if (!a) return 'none'
  if (a.status === 'CANCELLED') return 'terminal'
  if (['WAITING', 'INVITED'].includes(a.my_status) && queueClosed(a)) return 'terminal'
  if (a.my_status === 'INVITED') return 'invited'
  if (a.my_status === 'WAITING') return 'waiting'
  if (a.my_status === 'FORMAL') return 'formal'
  if (canSignup(a)) return 'signup'
  return 'terminal'
})
// 任务 6（2026-11-20）：时段筛选先排除已结束活动（ENDED 或已过结束时间）。
// 只在选中时段档时生效；默认大厅列表不调用，排序与已结束项保持现状（11-15/11-16 决定不动）。
function activityEnded(a) {
  if (!a) return false
  if (a.status === 'ENDED' || a.status === 'CANCELLED') return true
  return !!a.end_time && parseShanghai(a.end_time) <= nowTick.value
}
// 任务（2026-11-30 用户定）：大厅展示上限——活动结束满 7 天不再展示。
function hallStaleEnded(a) {
  if (!a || a.status !== 'ENDED' || !a.end_time) return false
  const ts = parseShanghai(a.end_time)
  return Number.isFinite(ts) && ts + 7 * 24 * 3600 * 1000 <= nowTick.value
}
// 任务 11（2026-11-20）：「今天就能去」徽标——开始日期是东八区今天且尚未开始。
// 日期只取前 10 位，与 deadlineIsToday / isNewToday 同口径；已结束的不显示。
function startsTodayUpcoming(a) {
  if (!a || !a.start_time) return false
  if (startDateStr(a) !== shanghaiTodayStr()) return false
  if (a.status === 'ENDED' || a.status === 'CANCELLED') return false
  const ts = parseShanghai(a.start_time)
  return Number.isFinite(ts) && ts > nowTick.value
}
function isFull(a) {
  if (!a) return false
  const formal = a.formal_count ?? a.formal ?? 0
  const reserved = a.reserved_count ?? a.reserved ?? 0
  return formal + reserved >= (a.capacity ?? 0)
}
// 任务 8（2026-11-10）：当日新发布判断。created_at 是东八区墙钟字符串，
// 前 10 位即东八区日期；今天的日期按 +08:00 算，与浏览器时区无关。
function shanghaiTodayStr() {
  const d = new Date(Date.now() + 8 * 3600 * 1000)
  return d.toISOString().slice(0, 10)
}
// 任务 12（2026-11-13）：时间框示例日期动态生成，不再写死已过期的 2026-11-09/10。
// 报名截止示例取今天 21:00，开始/结束示例取明天 10:00/12:00（东八区日期）。
const todayStr = computed(() => shanghaiTodayStr())
const tomorrowStr = computed(() => {
  const d = new Date(shanghaiTodayStr() + 'T00:00:00Z')
  d.setUTCDate(d.getUTCDate() + 1)
  return d.toISOString().slice(0, 10)
})
function isNewToday(a) {
  if (!a || !a.created_at) return false
  const m = String(a.created_at).match(/^(\d{4}-\d{2}-\d{2})/)
  return !!m && m[1] === shanghaiTodayStr()
}
// 任务 8：报名截止日期就是东八区今天（只取日期前 10 位，与 isNewToday 同口径）。
function deadlineIsToday(a) {
  if (!a || !a.deadline) return false
  const m = String(a.deadline).match(/^(\d{4}-\d{2}-\d{2})/)
  return !!m && m[1] === shanghaiTodayStr()
}
// 任务 10（2026-11-20）：截止日期是东八区明天——沿用 deadlineIsToday 的日期取法。
function shanghaiTomorrowStr() {
  const d = new Date(shanghaiTodayStr() + 'T00:00:00Z')
  d.setUTCDate(d.getUTCDate() + 1)
  return d.toISOString().slice(0, 10)
}
function deadlineIsTomorrow(a) {
  if (!a || !a.deadline) return false
  const m = String(a.deadline).match(/^(\d{4}-\d{2}-\d{2})/)
  return !!m && m[1] === shanghaiTomorrowStr()
}
// 任务 10（2026-11-20）：倒计时旁的人话截止点——今天/明天用相对说法，
// 更远的日期给完整绝对日期；统一带星期与时段（复用 WEEK / periodWord，
// 不引入日期库）。如「明天（周六）晚上 21:09」「2026-11-24（周二）晚上 21:09」。
function deadlineHumanPoint(a) {
  if (!a || !a.deadline) return ''
  const m = String(a.deadline).replace('T', ' ').match(/^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})/)
  if (!m) return ''
  const d = new Date(+m[1], +m[2] - 1, +m[3], +m[4], +m[5])
  const day = deadlineIsToday(a) ? '今天' : (deadlineIsTomorrow(a) ? '明天' : `${m[1]}-${m[2]}-${m[3]}`)
  return `${day}（${WEEK[d.getDay()]}）${periodWord(+m[4])} ${m[4]}:${m[5]}`
}
// 批次 C / 任务 15：纯展示的提前量，复用东八区解析，不改变截止/报名判定。
function deadlineGapText(a) {
  if (!a || !a.deadline || !a.start_time) return ''
  const gap = parseShanghai(a.start_time) - parseShanghai(a.deadline)
  if (!(gap > 0) || !Number.isFinite(gap)) return ''
  const mins = Math.floor(gap / 60000)
  if (mins < 1) return '比开始早不到 1 分钟'
  if (mins < 60) return `比开始早 ${mins} 分钟`
  const h = Math.floor(mins / 60), r = mins % 60
  return r ? `比开始早 ${h} 小时 ${r} 分钟` : `比开始早 ${h} 小时`
}
// 任务 10：截止角标口径收敛——今天→今天截止、明天→明天截止、其余→即将截止。
function deadlineBadgeText(a) {
  if (deadlineIsToday(a)) return '今天截止'
  if (deadlineIsTomorrow(a)) return '明天截止'
  return '即将截止'
}
// 任务 5：大厅卡片按钮按「我的状态」变文案。任务 21：已取消活动只写「查看详情」。
// 任务 4（2026-11-17）：候补写「候补中 · 查看详情」，与正式成员区分。
// G23（2026-11-20）：INVITED 与 FORMAL 分开——INVITED 写「待确认 · 查看详情」，
// 与全站 statusText 的「待确认」口径一致；FORMAL 仍为「已报名 · 查看详情」。
function cardButtonText(a) {
  if (a.status === 'CANCELLED') return '查看详情'
  if (a.my_status === 'WAITING') return '候补中 · 查看详情'
  if (a.my_status === 'INVITED') return '待确认 · 查看详情'
  return a.my_status === 'FORMAL' ? '已报名 · 查看详情' : '查看详情'
}
// 大厅只派生按钮呈现；报名资格、候补判断与提交仍复用详情页同一套函数。
function hallCardSignupState(a) {
  if (a?.my_status === 'FORMAL') return { kind: 'formal', label: '已报名', disabled: true }
  if (a?.my_status === 'WAITING') return { kind: 'waiting', label: '候补中', disabled: true }
  if (a?.my_status === 'INVITED') return { kind: 'invited', label: '待确认', disabled: true }
  if (canSignup(a)) return { kind: 'signup', label: joinsQueue(a) ? '加入候补' : '报名', disabled: false }
  return { kind: 'unavailable', label: statusLabel(a) || signupTerminalText(a) || '暂不可报名', disabled: true }
}
// 任务 5：校区派生（地点文本含校区词即命中；四词皆无归「其他」；
// 地点含多个校区词时，筛任一命中词都列出）。
function campusOf(location) {
  const loc = location || ''
  if (loc.includes('望江')) return '望江'
  if (loc.includes('华西')) return '华西'
  if (loc.includes('江安')) return '江安'
  if (loc.includes('眉山')) return '眉山'
  return '其他'
}
// 校区仅从既有地点文本派生；未写明时不编造，多校区地点保留全部命中词。
function campusLabel(location) {
  return ['望江', '华西', '江安', '眉山'].filter(c => String(location || '').includes(c)).join(' / ')
}
function selectHallCategory(c) {
  if (category.value === c) return
  category.value = c
  loadHall()
}
function resetHallFilters() {
  const categoryChanged = category.value !== ''
  dateFilter.value = ''; datePick.value = ''; timeSlot.value = ''
  campus.value = ''; category.value = ''; onlyHasSeats.value = false
  if (categoryChanged) loadHall()
}
// 专用“全部学习组”入口清掉可能冲突的旧筛选，继续复用现有分页请求。
function browseAllStudyGroups() {
  q.value = ''; category.value = '学习组'; campus.value = ''
  dateFilter.value = ''; datePick.value = ''; timeSlot.value = ''; onlyHasSeats.value = false
  loadHall()
}
// 任务 5：登录页种子说明改实时数据（大厅已加载时取现况）。
// 任务 13：区分「大厅确实无活动」与「当前筛选下无活动」。
// 任务 15：数字与列表一致——列出筛选后的全部活动，不再只取前 3 个。
// 2026-11-22：日期与时段两维都进空态判断，提示里按当前生效的维度组合说明。
const dateFilterText = computed(() => {
  if (dateFilter.value === '今天') return '今天'
  if (dateFilter.value === '明天') return '明天'
  if (dateFilter.value === '周末') return '周末'
  if (dateFilter.value === 'custom') return datePick.value || '指定日期'
  return ''
})
// 首屏一句现况：可报名活动数与空余名额（已扣除有效预留，与卡片同口径）。
const hallSummary = computed(() => {
  if (hallLoading.value && !hall.value.length) return '正在看看大家都约了什么…'
  const open = hall.value.filter(canSignup)
  if (!open.length) return '现在还没有可报名的活动，发一个，等人来找你。'
  const seats = open.reduce((n, a) => n + remainingSeats(a), 0)
  return `${open.length} 个活动正在招人，还空着 ${seats} 个名额。`
})
const emptyHint = computed(() => {
  if (q.value) return `没有找到含「${q.value}」的活动，换个关键词试试`
  if (dateFilter.value === 'custom' && !datePick.value) return '请选择要查看的日期'
  const parts = []
  if (dateFilterText.value) parts.push(dateFilterText.value)
  if (timeSlot.value) parts.push(`「${timeSlot.value}」时段`)
  if (campus.value) parts.push(`「${campus.value}」校区`)
  if (category.value) parts.push(`「${category.value}」分类`)
  if (parts.length) return `当前筛选（${parts.join('、')}）下暂无活动，换个条件试试`
  return '暂无活动，快来发布第一个吧'
})
// 2026-11-22：凌晨档的建议入口随日期维度改写；周末/其他指定日期没有「今晚」语义时不显示。
const nightHint = computed(() => {
  if (timeSlot.value !== '凌晨' || q.value.trim()) return ''
  if (!dateFilter.value || dateFilter.value === '今天') return '看看今晚 21–24 点的活动'
  if (dateFilter.value === '明天') return '看看明晚 21–24 点的活动'
  if (dateFilter.value === 'custom' && datePick.value === shanghaiTodayStr()) return '看看今晚 21–24 点的活动'
  return ''
})
// 2026-11-22：切到「指定日期」时预填东八区今天，避免空日期把列表无故清空；用户可再改。
function onDateFilterChange(e) {
  if (e.target.value === 'custom' && !datePick.value) datePick.value = shanghaiTodayStr()
}
// 任务 13（2026-11-10）：搜索空结果的「去发活动」入口，标题预填搜索词。
function goPublishWithQuery() {
  form.value.title = q.value.trim()
  view.value = 'publish'
}
// 任务 14（2026-11-14）：空态通用入口——清空全部筛选，回到大厅全部列表。
function clearSearch() {
  q.value = ''
  category.value = ''
  timeSlot.value = ''
  dateFilter.value = ''
  datePick.value = ''
  campus.value = ''
  onlyHasSeats.value = false
  loadHall()
}
// 任务 9（2026-11-18）：搜索 0 结果时按类别浏览——清掉搜索词、设类别、重拉大厅。
function browseCategory(c) { q.value = ''; category.value = c; loadHall() }
// 任务 6 + 任务 12：大厅前端筛选。搜索在前端做（后端 /api/activities 的 q
// 只按标题 LIKE，改后端不在本轮前端任务内）：匹配标题 + 介绍 + 参与条件 +
// 地点（任务 4）；q 本身是「凌晨/上午/下午/晚上」时段词时，也按开始时间
// 归属匹配；再叠加时间段下拉、校区下拉筛选（任务 5，地点文本派生）。
// 类别仍走后端参数。
// G07（2026-11-20）：搜索时 ensureHallFullyLoaded 先逐页拉全，filteredHall 因此能
// 覆盖未加载页；匹配口径不变（标题 + 介绍 + 条件 + 地点）。
// 2026-11-20 任务 2：满员卡片只看「正式 + 有效预留」是否占满容量来判断已满员，不再让截止时间/状态改变这一判断。
function fullBySeats(a) {
  if (!a) return false
  return (a.formal_count ?? a.formal ?? 0) + (a.reserved_count ?? a.reserved ?? 0) >= (a.capacity ?? 0)
}
// 2026-11-20 任务 2：「还有名额」只保留正式未满且仍在报名的活动；满员与已结束均筛掉。
function hasOpenSeat(a) {
  if (!a) return false
  const today = shanghaiTodayStr()
  if (a.status === 'ENDED' || a.status === 'CANCELLED' || deadlinePassed(a)) return false
  if (a.end_time && String(a.end_time).slice(0, 10) < today) return false
  return !fullBySeats(a)
}
const filteredHall = computed(() => {
  // 任务 9（2026-11-10）：已取消活动默认不在大厅列出。
  let list = hall.value.filter(a => a.status !== 'CANCELLED' && !hallStaleEnded(a))
  const needle = q.value.trim().toLowerCase()
  if (needle) {
    const periodWords = ['凌晨', '上午', '下午', '晚上']
    list = list.filter(a => {
      const hay = `${a.title || ''} ${a.description || ''} ${a.conditions || ''} ${a.location || ''}`.toLowerCase()
      if (hay.includes(needle)) return true
      if (periodWords.includes(needle)) {
        const h = startHour(a)
        if (h === null) return false
        // 任务 10：「上午」仍覆盖 6–12 点两档，不只匹配其中一档。
        if (needle === '上午') return h >= 6 && h < 12
        // 任务 15：「晚上」仍覆盖 18–24 点两档，不只匹配其中一档。
        if (needle === '晚上') return h >= 18
        return slotOf(h) === needle
      }
      return false
    })
  }
  if (campus.value) {
    list = list.filter(a => campus.value === '其他'
      ? campusOf(a.location) === '其他'
      : (a.location || '').includes(campus.value))
  }
  // 2026-11-22：日期维度与时段维度 AND 组合；任一日期档都排除已结束活动。
  // 今天/周末保留原「选档排除已结束」语义；明天与指定日期同口径，只按开始日期（墙钟前 10 位）匹配。
  if (dateFilter.value) {
    list = list.filter(a => {
      if (activityEnded(a)) return false
      if (dateFilter.value === '今天') return startDateStr(a) === shanghaiTodayStr()
      if (dateFilter.value === '明天') return startDateStr(a) === tomorrowStr.value
      if (dateFilter.value === '周末') {
        const w = startWeekday(a)
        return w === 0 || w === 6
      }
      if (dateFilter.value === 'custom') return !!datePick.value && startDateStr(a) === datePick.value
      return true
    })
  }
  if (timeSlot.value) {
    list = list.filter(a => {
      // 任务 6（2026-11-20）：任一时段档都排除已结束活动；默认列表不走这里，排序不动。
      if (activityEnded(a)) return false
      const h = startHour(a)
      return h !== null && slotOf(h) === timeSlot.value
    })
  }
  if (onlyHasSeats.value) list = list.filter(hasOpenSeat)
  return list
})
// 任务 4（2026-11-21）：默认大厅把已结束活动收进一行原生 details 折叠；
// 任一筛选/搜索生效时保持原行为（已结束项按原规则参与筛选，不折叠）。
const hallHasFilters = computed(() => !!q.value.trim() || !!campus.value || !!dateFilter.value || !!timeSlot.value || !!category.value || onlyHasSeats.value)
const hallActiveCards = computed(() => hallHasFilters.value ? filteredHall.value : filteredHall.value.filter(a => !activityEnded(a)))
const hallEndedCards = computed(() => hallHasFilters.value ? [] : filteredHall.value.filter(activityEnded))
const endedHallTitleSummary = computed(() => {
  const titles = hallEndedCards.value.map(a => String(a.title || '').trim()).filter(Boolean)
  const shown = titles.slice(0, 3)
  if (titles.length > shown.length) shown.push('…')
  return shown.join('、')
})
// 任务 10：有搜索词且当前 0 结果（不含加载中/加载失败/补拉中）时，隐藏大厅横幅与空态封面。
const searchNoResult = computed(() => !!q.value.trim() && !hallSearchIncomplete.value && !loadError.value && !filteredHall.value.length)
// 任务 11：搜索 0 结果时，从可报名活动（OPEN、未取消、未过截止）里挑最接近的一个；
// 全部分数 ≤1 时返回 null，不强行推荐、不编造。
const searchSuggestion = computed(() => {
  // G07（2026-11-20）：补拉中结果还可能变化，先不给出推荐。
  if (hallSearchIncomplete.value) return null
  const needle = q.value.trim().toLowerCase()
  if (!needle || filteredHall.value.length) return null
  const engSyn = ['英语', '口语', '外语', '语言', 'english'].some(w => needle.includes(w))
  const photoSyn = ['拍照', '摄影', '约拍', '相机'].some(w => needle.includes(w))
  let best = null, bestScore = 0
  for (const a of hall.value) {
    if (a.status !== 'OPEN' || deadlinePassed(a)) continue
    const title = String(a.title || '').toLowerCase()
    const desc = String(a.description || '').toLowerCase()
    const cond = String(a.conditions || '').toLowerCase()
    const loc = String(a.location || '').toLowerCase()
    const text = `${title} ${desc} ${cond} ${loc}`
    let score = 0
    if (title.includes(needle)) score += 6
    if (desc.includes(needle)) score += 3
    if (cond.includes(needle)) score += 2
    if (loc.includes(needle)) score += 2
    for (const ch of needle) if (ch.trim() && text.includes(ch)) score += 0.5
    if (engSyn && a.category === '学习组') score += 4
    // 「球拍」里的「拍」不是拍照：先去掉「球拍」再判拍照相关，避免搜「拍照」推荐羽毛球活动。
    if (photoSyn && /拍(?!球)|相机|照片/.test(text.replaceAll('球拍', ''))) score += 4
    if (score > bestScore) { bestScore = score; best = a }
  }
  // 阈值 >1：单字偶然命中（如「拍照」的「拍」撞上「球拍」得 0.5 分）不推荐；
  // 同义词/子串命中（≥2 分）才推荐。无任何接近活动时返回 null，不编造。
  return bestScore > 1 ? best : null
})
// G08：活动已 ENDED 但参与记录仍是 FORMAL 的条目，从「已报名」归入「历史」。
function isEndedFormal(p) {
  return p.status === 'FORMAL' && (activityStatusMap.value[p.activity_id] === 'ENDED' || p.activity_status === 'ENDED')
}
// 任务 15：「我的活动」四个视图（SRS §3.3.7 / SDD CEM-06 的文档要求视图）。
const myFiltered = computed(() => {
  if (myTab.value === 'signed') return mine.value.filter(p => p.status === 'FORMAL' && !isEndedFormal(p))
  if (myTab.value === 'waiting') return mine.value.filter(p => ['WAITING', 'INVITED'].includes(p.status) && !queueClosed(p))
  // G05：已截止（校准时钟过 deadline，queueClosed 含 deadlinePassed 与阶段收尾）的 WAITING/INVITED 归历史，与服务端 my() 的 HISTORY 口径一致；历史卡上由 myStatusText 给结果文案。
  if (myTab.value === 'history') return mine.value.filter(p => ['WITHDRAWN', 'EXPIRED', 'CANCELLED'].includes(p.status) || isEndedFormal(p) || (['WAITING', 'INVITED'].includes(p.status) && queueClosed(p)))
  return mine.value
})
// G09：「候补」页签按状态分区渲染：INVITED（待确认）在前，WAITING（排队中）在后。
// G05：已截止/已收尾的 WAITING/INVITED 不再留在候补组，改归「历史」（见 myFiltered）。
const myWaitingGroups = computed(() => [
  { key: 'invited', title: '待确认', items: mine.value.filter(p => p.status === 'INVITED' && !queueClosed(p)) },
  { key: 'waiting', title: '排队中', items: mine.value.filter(p => p.status === 'WAITING' && !queueClosed(p)) }
])
const myEmptyText = computed(() => {
  // 任务 2（2026-11-13）：已报名页签为空但名下有候补/递补邀请时，引导去「候补」页签；
  // 完全没有报名或候补记录时仍用原句。
  const hasWaiting = mine.value.some(p => ['WAITING', 'INVITED'].includes(p.status))
  return {
    signed: hasWaiting
      ? '暂无已报名的活动。你的候补报名在「候补」页签。'
      : '暂无已报名的活动。',
    waiting: '暂无候补中的活动。', history: '暂无历史记录。'
  }[myTab.value] || '暂无参与记录。'
})











// 任务 7：名单视图分组（正式 / 待确认 / 候补；待确认单列）。
// 2026-11-15 规格：roster 改为分页对象（{items,...}），兼容旧数组返回。
function rosterItems(obj) {
  const r = obj && obj.roster
  if (!r) return []
  return Array.isArray(r) ? r : (r.items || r.list || [])
}
const rosterSectionKeys = { FORMAL: ['confirmed', 'Confirmed'], INVITED: ['pending', 'Pending'], WAITING: ['waiting', 'Waiting'] }
function seedRoster(slot, d) {
  if (!d.roster && !d.roster_sections) { slot.value = null; return }
  const id = d.activity_id || d.id, items = rosterItems(d)
  const previous = String(slot.value?.activityId) === String(id) ? slot.value : null
  if (Object.values(rosterSectionKeys).every(([key]) => d.roster_sections?.[key])) {
    // 优先消费现行三类服务端分页；不预取全名单，也不把混合首批误当分类全集。
    const sections = Object.fromEntries(Object.entries(rosterSectionKeys).map(([type, [key]]) => {
      const part = d.roster_sections[key]
      return [type, { items: pagedItems(part), page: pageOf(part), pageSize: part.pageSize || 10,
        total: part.total, busy: false, error: '', failedPage: null }]
    }))
    slot.value = { mode: 'sections', activityId: id, sections, tab: previous?.tab || 'FORMAL', complete: true }
    return
  }
  // 旧响应兼容：先按原有混合分页读全，再在前端独立分三类分页。
  slot.value = { mode: 'mixed', activityId: id, items, page: pageOf(d.roster, 1),
    complete: !pagedHasMore(d.roster, items.length), busy: false, error: '',
    tab: previous?.tab || 'FORMAL', pages: { ...(previous?.pages || { FORMAL: 1, INVITED: 1, WAITING: 1 }) } }
  void loadRosterRemainder(slot)
}
async function loadRosterSection(slot, type, page) {
  const state = slot.value, section = state?.sections?.[type]
  if (state?.mode !== 'sections' || !section || section.busy || !Number.isInteger(page) || page < 1) return
  const c = membershipContext(state.activityId)
  const current = () => slot.value === state && currentMembershipContext(c)
  const param = 'roster' + rosterSectionKeys[type][1]
  section.busy = true; section.error = ''; section.failedPage = page
  try {
    for (let attempt = 0; attempt < 2; attempt++) {
      const q = new URLSearchParams({ [param + 'Page']: page, [param + 'PageSize']: section.pageSize })
      const fresh = await api('/activities/' + state.activityId + '?' + q)
      if (!current()) return
      if (!fresh.roster && !fresh.roster_sections) {
        slot.value = null
        if (slot === detailRosterState) detail.value = fresh
        else { rosterActivity.value = null; rosterError.value = '当前无权查看名单，请返回活动详情。' }
        return
      }
      const part = fresh.roster_sections?.[rosterSectionKeys[type][0]]
      if (!part || pageOf(part) !== page || !Number.isInteger(part.total)) throw new Error('分类名单分页未返回，请刷新名单')
      const lastPage = Math.max(1, Math.ceil(part.total / (part.pageSize || section.pageSize)))
      if (page > lastPage && attempt === 0) { page = lastPage; continue }
      section.items = pagedItems(part); section.page = page; section.total = part.total
      section.pageSize = part.pageSize || section.pageSize; section.failedPage = null
      return
    }
  } catch (e) { if (current()) section.error = friendlyErr(e) }
  finally { if (current()) section.busy = false }
}
function changeRosterPage(slot, type, page) {
  if (slot.value?.mode === 'sections') return loadRosterSection(slot, type, page)
  if (slot.value) slot.value.pages[type] = page
}
function retryRoster(slot) {
  const state = slot.value
  if (state?.mode === 'sections') {
    const section = state.sections[state.tab]
    return loadRosterSection(slot, state.tab, section.failedPage || section.page)
  }
  return loadRosterRemainder(slot)
}
async function loadRosterRemainder(slot) {
  const state = slot.value
  if (!state || state.busy || state.complete) return
  const c = membershipContext(state.activityId)
  const current = () => slot.value === state && currentMembershipContext(c)
  state.busy = true; state.error = ''
  try {
    while (!state.complete && current()) {
      const page = state.page + 1
      const fresh = await api('/activities/' + state.activityId + '?rosterPage=' + page + '&rosterPageSize=' + API_PAGE_SIZE)
      if (!current()) return
      if (!fresh.roster) {
        slot.value = null
        if (slot === detailRosterState) detail.value = fresh
        else { rosterActivity.value = null; rosterError.value = '当前无权查看名单，请返回活动详情。' }
        return
      }
      const items = rosterItems(fresh), merged = mergePage(state.items, items)
      const more = pagedHasMore(fresh.roster, merged.length)
      if (pageOf(fresh.roster, page) !== page || (more && merged.length === state.items.length)) throw new Error('名单分页未推进，请重新读取')
      state.items = merged; state.page = page; state.complete = !more
      if (slot === detailRosterState && detail.value) detail.value.pending_invitations = fresh.pending_invitations || []
      if (slot === rosterState && rosterActivity.value) rosterActivity.value.pending_invitations = fresh.pending_invitations || []
    }
  } catch (e) { if (current()) state.error = friendlyErr(e) }
  finally { if (slot.value === state) state.busy = false }
}
function changeDetailRosterPage(type, page) { return changeRosterPage(detailRosterState, type, page) }
function changeStandaloneRosterPage(type, page) { return changeRosterPage(rosterState, type, page) }
function loadDetailRoster() { return retryRoster(detailRosterState) }
function loadStandaloneRoster() { return retryRoster(rosterState) }
async function refreshDetailRoster() {
  const id = detail.value?.activity_id || detail.value?.id
  await refreshCurrentDetail(id)
}
function refreshStandaloneRoster() { return openRoster(rosterTargetId.value) }
// 任务 16 返工（2026-11-07）：入组时按 created_at（再按 id）取最大者更新
// g.latest（见上文新版 groupedNotifs；旧实现已由任务 3 返工替换，
// 30 分钟窗口以组内最新一条（g.latest）为锚点，逻辑不变）。
// 任务 13：fetch 失败等英文错误转中文提示。
function friendlyErr(e) {
  if (isConflict(e) && Array.isArray(e.data?.conflicts) && e.data.conflicts.length) return conflictText(e)
  const m = String((e && e.message) || e || '')
  if (/Failed to fetch|NetworkError|Load failed/i.test(m)) return '网络好像断了，请检查网络后重试'
  return m
}
// 任务 12：日期时间文本框解析。接受「2026-11-09 21:00」与
// 「2026-11-09T21:00」（移动端测试填 T 格式）两种写法，统一显示为空格格式
// （年-月-日 24 小时制，与下方「已选」行一致）；非法返回 null。
// 任务 1（2026-11-10）：同时接受后端 ISO 格式（如 2026-11-12T12:00:00.000+08:00，
// 带秒/毫秒/时区后缀），否则改时间预填全部落空。
// 后端 LocalDateTime.parse 只认 T 格式，提交时用 toApiDT 转回。
function parseDTInput(s) {
  if (!s) return ''
  const m = String(s).trim().match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})[ T](\d{1,2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?(?:Z|[+-]\d{2}:?\d{2})?$/)
  if (!m) return null
  const d = new Date(+m[1], +m[2] - 1, +m[3], +m[4], +m[5])
  if (d.getFullYear() !== +m[1] || d.getMonth() !== +m[2] - 1 || d.getDate() !== +m[3]
    || d.getHours() !== +m[4] || d.getMinutes() !== +m[5]) return null
  const p = n => String(n).padStart(2, '0')
  return `${m[1]}-${p(+m[2])}-${p(+m[3])} ${p(+m[4])}:${p(+m[5])}`
}
function toApiDT(s) {
  const n = parseDTInput(s)
  return n ? n.replace(' ', 'T') : null
}
// 任务 12：失焦时把输入归一化为「年-月-日 时:分」显示格式；非法的不动，
// 提交时再报格式错误（不打断用户输入）。
function normalizeDT(target, key) {
  const obj = target === 'form' ? form.value : rescheduleForm.value
  if (!obj[key]) return
  const n = parseDTInput(obj[key])
  if (n) obj[key] = n
}
// 任务 16（2026-11-19）：发布表单时间栏失焦时就地校验格式。空值不即时报错
//（提交时仍由 publish() 报「不能为空」）；非法清空/填写 dtErrors，合法时清空。
function validateDT(key) {
  const raw = String(form.value[key] ?? '')
  if (!raw.trim()) { dtErrors.value[key] = ''; return }
  if (parseDTInput(raw) === null) {
    dtErrors.value[key] = '格式不对，请按「年-月-日 时:分」填写，例如 ' + todayStr.value + ' 21:00'
  } else {
    dtErrors.value[key] = ''
  }
}
function onDTBlur(key) {
  normalizeDT('form', key)
  validateDT(key)
}
function onDTInput(key) {
  // v-model 的赋值与这里的事件监听在同一次事件中执行，延后一拍复检，确保读到最新值；
  // 仅在已有报错时复检（输入过程中不闪报错，改对了自动消）。
  if (dtErrors.value[key]) nextTick(() => validateDT(key))
}
// 任务 22：标题含星期词但开始时间星期不符时的非阻塞提示（发布时再 confirm 一次）。
const WEEKDAY_WORDS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六',
  '星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六']
function weekdayOfTitle(title) {
  for (let i = 0; i < WEEKDAY_WORDS.length; i++) {
    if ((title || '').includes(WEEKDAY_WORDS[i])) return i % 7
  }
  return null
}
const titleWeekdayHint = computed(() => {
  const w = weekdayOfTitle(form.value.title)
  if (w === null) return ''
  const n = parseDTInput(form.value.start_time)
  if (!n) return ''
  const d = new Date(n.replace(' ', 'T'))
  if (d.getDay() === w) return ''
  return `标题写${WEEK[w]}，但开始时间是${WEEK[d.getDay()]}，确认无误吗？`
})
// 任务 12：自定义日期时间选择器（中文习惯，年-月-日 24 小时制）。
// 不用浏览器原生 datetime-local：其显示格式跟浏览器 locale 走，
// en-US 环境下是 mm/dd/yyyy + 12 小时制，与中文「已选」行永远对不上。
const pickerTitle = computed(() => {
  if (!picker.value) return ''
  return { deadline: '选择报名截止', start_time: '选择开始时间', end_time: '选择结束时间' }[picker.value.key] || '选择日期时间'
})
const pickerDays = computed(() => new Date(pickerYear.value, pickerMonth.value, 0).getDate())
const pickerBlanks = computed(() => new Date(pickerYear.value, pickerMonth.value - 1, 1).getDay())
const pickerDisplay = computed(() => {
  const p = n => String(n).padStart(2, '0')
  return `${pickerYear.value}-${p(pickerMonth.value)}-${p(pickerDay.value)} ${WEEK[new Date(pickerYear.value, pickerMonth.value - 1, pickerDay.value).getDay()]} ${periodWord(pickerHour.value)} ${p(pickerHour.value)}:${p(pickerMinute.value)}`
})
function openPicker(target, key) {
  const obj = target === 'form' ? form.value : rescheduleForm.value
  const cur = parseDTInput(obj[key])
  const base = cur ? new Date(cur.replace(' ', 'T')) : new Date()
  // 任务 9（2026-11-13）：无现值时默认取当前时间 +1 小时（不再跳到明天 18:00）。
  if (!cur) base.setTime(base.getTime() + 60 * 60 * 1000)
  pickerYear.value = base.getFullYear(); pickerMonth.value = base.getMonth() + 1
  pickerDay.value = base.getDate(); pickerHour.value = base.getHours(); pickerMinute.value = base.getMinutes()
  picker.value = { target, key }
}
function pickerPrevMonth() {
  if (pickerMonth.value === 1) { pickerMonth.value = 12; pickerYear.value-- }
  else pickerMonth.value--
  if (pickerDay.value > pickerDays.value) pickerDay.value = pickerDays.value
}
function pickerNextMonth() {
  if (pickerMonth.value === 12) { pickerMonth.value = 1; pickerYear.value++ }
  else pickerMonth.value++
  if (pickerDay.value > pickerDays.value) pickerDay.value = pickerDays.value
}
function confirmPicker() {
  if (!picker.value) return
  const p = n => String(n).padStart(2, '0')
  const v = `${pickerYear.value}-${p(pickerMonth.value)}-${p(pickerDay.value)} ${p(pickerHour.value)}:${p(pickerMinute.value)}`
  const obj = picker.value.target === 'form' ? form.value : rescheduleForm.value
  obj[picker.value.key] = v
  // 任务 16（2026-11-19）：日历选出的值一定合法，顺手清掉该栏旧报错。
  if (picker.value.target === 'form') dtErrors.value[picker.value.key] = ''
  else if (picker.value.target === 'reschedule') rescheduleErrors.value[picker.value.key] = ''
  picker.value = null
}
// 任务 18：弱密码提示（非阻塞，仅提示；注册逻辑不改）。
const isWeakPassword = computed(() => {
  const p = password.value
  return !!p && (p.length < passwordPolicy.value.minLength || p.length > passwordPolicy.value.maxLength || !/\p{L}/u.test(p) || !/\p{Nd}/u.test(p))
})
// 2026-11-17：注册页密码规则清单（与 isWeakPassword 同源拆分；仅提示，不拦截提交）。
const pwdRuleLen = computed(() => { const p = password.value; return p.length >= passwordPolicy.value.minLength && p.length <= passwordPolicy.value.maxLength })
const pwdRuleLetter = computed(() => /\p{L}/u.test(password.value))
const pwdRuleDigit = computed(() => /\p{Nd}/u.test(password.value))
// ===== 2026-11-17：注册独立页（字段呈现与校验，均为前端呈现层） =====
function focusAuthField(id) {
  const el = document.getElementById(id)
  if (!el) return
  el.focus()
  if (el.scrollIntoView) el.scrollIntoView({ block: 'center' })
}
function validateRegField(name) {
  if (name === 'account') {
    const v = account.value
    if (!v) regErrors.value.account = '请输入账号'
    else if (v.length < 4) regErrors.value.account = '账号至少 4 个字符'
    else if (v.length > 32) regErrors.value.account = '账号最多 32 个字符'
    else regErrors.value.account = ''
    return !regErrors.value.account
  }
  if (name === 'nickname') {
    const v = nickname.value
    if (v && [...v].length > 30) regErrors.value.nickname = '昵称最多 30 字'
    else regErrors.value.nickname = ''
    return !regErrors.value.nickname
  }
  return true
}
function onRegBlur(name) { validateRegField(name) }
function onRegInput(name) {
  // v-model 的赋值与这里的事件监听在同一次事件中执行，延后一拍复检，确保读到最新值。
  if (regFormError.value) regFormError.value = ''
  if (name === 'account' && regErrors.value.account) nextTick(() => validateRegField('account'))
  if (name === 'nickname' && regErrors.value.nickname) nextTick(() => validateRegField('nickname'))
}
function onConfirmInput() {
  // 同 onRegInput：延后一拍读最新值；仅当已报错且两次已一致时清错。
  if (regFormError.value) regFormError.value = ''
  if (regPwdError.value && password.value) regPwdError.value = ''
  if (regConfirmError.value && passwordConfirm.value === password.value) nextTick(() => { if (passwordConfirm.value === password.value) regConfirmError.value = '' })
}
function onPwConfirmInput() {
  if (pwConfirmError.value && pwForm.value.confirmPw === pwForm.value.newPw) nextTick(() => { if (pwForm.value.confirmPw === pwForm.value.newPw) pwConfirmError.value = '' })
}
function onResetConfirmInput() {
  if (resetConfirmError.value && resetForm.value.confirm_password === resetForm.value.new_password) nextTick(() => { if (resetForm.value.confirm_password === resetForm.value.new_password) resetConfirmError.value = '' })
}
function submitRegister() {
  // 任务 1（2026-11-21）：按页面字段顺序逐项校验，汇总成页顶横幅；首个错误字段获得焦点。
  regErrors.value = { account: '', nickname: '' }
  regPwdError.value = ''
  regPwdServerError.value = ''
  regConfirmError.value = ''
  regFormError.value = ''
  const issues = []
  const acc = account.value
  if (!acc) { regErrors.value.account = '请输入账号'; issues.push({ field: 'reg-account', text: '请填写账号' }) }
  else if (acc.length < 4) { regErrors.value.account = '账号至少 4 个字符'; issues.push({ field: 'reg-account', text: '账号至少 4 个字符' }) }
  else if (acc.length > 32) { regErrors.value.account = '账号最多 32 个字符'; issues.push({ field: 'reg-account', text: '账号最多 32 个字符' }) }
  if (!password.value) { regPwdError.value = '请输入密码'; issues.push({ field: 'reg-password', text: '请填写密码' }) }
  else if (!pwdRuleLen.value || !pwdRuleLetter.value || !pwdRuleDigit.value) {
    regPwdError.value = '密码须为 ' + passwordPolicyText.value
    issues.push({ field: 'reg-password', text: regPwdError.value })
  }
  if (!passwordConfirm.value) { regConfirmError.value = '请再次输入密码'; issues.push({ field: 'reg-password-confirm', text: '请再次输入密码' }) }
  else if (passwordConfirm.value !== password.value) { regConfirmError.value = '两次输入的密码不一致，请重新输入'; issues.push({ field: 'reg-password-confirm', text: '两次输入的密码不一致，请重新输入' }) }
  if (nickname.value && [...nickname.value].length > 30) { regErrors.value.nickname = '昵称最多 30 字'; issues.push({ field: 'reg-nickname', text: '昵称最多 30 字' }) }
  if (issues.length) {
    regFormError.value = '注册未完成：' + issues.map(x => x.text).join('；')
    focusAuthField(issues[0].field)
    // 任务 1：聚焦错误字段后仍把页顶横幅滚到可视区（避开吸顶栏），
    // 避免 150% 缩放下横幅被顶栏遮住；焦点仍留在首个错误字段。
    nextTick(() => {
      const banner = document.querySelector('.reg-form-error')
      if (banner && banner.scrollIntoView) banner.scrollIntoView({ block: 'start' })
    })
    return
  }
  register()
}
function mapRegServerError(e) {
  const m = String((e && e.message) || '')
  if (m.includes('账号已存在')) {
    regErrors.value.account = '账号已存在，换一个试试；已有账号可点页底「去登录」'
    focusAuthField('reg-account')
    return true
  }
  if (m.includes('账号需为 4-32 字符') || m.includes('账号需为4-32')) {
    regErrors.value.account = m
    focusAuthField('reg-account')
    return true
  }
  if (m.includes('昵称需为 1-30 字') || m.includes('昵称需为1-30')) {
    regErrors.value.nickname = m
    focusAuthField('reg-nickname')
    return true
  }
  if (m.includes('密码')) {
    regPwdServerError.value = m
    focusAuthField('reg-password')
    return true
  }
  return false
}
function goAuth(target) {
  sessionExpiredNotice.value = ''
  password.value = ''
  regErrors.value = { account: '', nickname: '' }
  loginErrors.value = { account: '', password: '' }
  regPwdServerError.value = ''
  regPwdError.value = ''
  regConfirmError.value = ''
  regFormError.value = ''
  loginHint.value = false
  if (authModal.value.visible) closeAuthModal()
  if (target === 'register') {
    go('register')
    // 桌面端进入注册页后聚焦账号框；移动端不自动聚焦，避免键盘弹起遮挡。
    if (window.matchMedia && window.matchMedia('(pointer:fine)').matches) {
      nextTick(() => focusAuthField('reg-account'))
    }
  } else {
    go('hall')
  }
}
// ===== 登录/注册失败反馈与业务确认模态 =====
function isAuthViewNow() { return !user.value && view.value !== 'recovery' }
function showAuthModal(title, text, focusAfter = null, { confirmLabel = '' } = {}) {
  if (!text) return
  if (sessionExpiredNotice.value && !token.value) { msg.value = sessionExpiredNotice.value; return }
  const trigger = authModal.value.visible ? authModalTrigger : document.activeElement
  if (authModal.value.visible) closeAuthModal()
  authModalTrigger = trigger instanceof HTMLElement ? trigger : null
  authModal.value = { visible: true, title: title || '提示', text: String(text), focusAfter, confirmLabel, cancelLabel: '', onConfirm: null, onClose: null, confirmed: false }
  document.body.style.overflow = 'hidden'
  nextTick(() => { if (authModalBtn.value) authModalBtn.value.focus() })
}
// 2026-11-17：确认框变体（双按钮；焦点默认落在「取消」上，Esc / 遮罩关闭均视为取消）。
// 2026-11-20 任务 1：showConfirmModal 增加可选 onClose——关闭（含 Esc / 遮罩 / 取消）
// 时回调，用于清除报名按钮的即时加载态；其余调用点不传，行为不变。
function showConfirmModal(title, text, { confirmLabel = '确认', cancelLabel = '取消', onConfirm = null, onClose = null, input = null, returnFocus = null, focusInput = false } = {}) {
  if (!text) return
  const trigger = authModal.value.visible ? authModalTrigger : document.activeElement
  if (authModal.value.visible) closeAuthModal()
  authModalTrigger = returnFocus instanceof HTMLElement ? returnFocus : (trigger instanceof HTMLElement ? trigger : null)
  authModal.value = { visible: true, title: title || '请确认', text: String(text), focusAfter: null, confirmLabel, cancelLabel, onConfirm, onClose, input, confirmed: false }
  document.body.style.overflow = 'hidden'
  nextTick(() => {
    if (!authModal.value.visible || authModal.value.onConfirm !== onConfirm) return
    const first = focusInput ? authModalInput.value : authModalCancelBtn.value
    if (first) first.focus()
  })
}
// 等关闭后的回焦完成再继续顺序流程；取消、Esc 与遮罩均保留各自的取消返回值。
function modalConfirm(text, opts = {}) {
  if (!text) return Promise.resolve(false)
  return new Promise(resolve => {
    showConfirmModal(opts.title || '确认操作', text, {
      ...opts,
      onConfirm: () => nextTick(() => resolve(true)),
      onClose: confirmed => { if (!confirmed) nextTick(() => resolve(false)) },
    })
  })
}
function modalPrompt(text, { kind = 'textarea', defaultValue = '', label = '输入内容', ...opts } = {}) {
  if (!text) return Promise.resolve(null)
  return new Promise(resolve => {
    showConfirmModal(opts.title || '请输入', text, {
      ...opts,
      input: { kind, label, value: String(defaultValue ?? '') },
      focusInput: true,
      onConfirm: value => nextTick(() => resolve(value)),
      onClose: confirmed => { if (!confirmed) nextTick(() => resolve(null)) },
    })
  })
}
const authModalInputError = computed(() => {
  const input = authModal.value.input
  if (!input) return ''
  const value = String(input.value || '').trim()
  if (input.required && !value) return '请填写取消原因'
  if ([...value].length > input.maxLength) return '取消原因不能超过 ' + input.maxLength + ' 字'
  return ''
})
// 点确认先校验并关框再执行回调；关闭（含 Esc / 遮罩）不触发 onConfirm。
// 任务 5（2026-11-21）：关闭前标记 confirmed，onClose 因而能区分「确认关闭」与取消；
// 既有 onClose 调用点忽略该参数，行为不变。
function confirmAuthModal() {
  if (!authModal.value.visible || authModalInputError.value) return
  const fn = authModal.value.onConfirm
  const inputValue = authModal.value.input ? authModal.value.input.value : undefined
  authModal.value.confirmed = true
  closeAuthModal()
  if (typeof fn === 'function') fn(inputValue)
}
function closeAuthModal() {
  if (!authModal.value.visible) return
  const f = authModal.value.focusAfter
  const onClose = authModal.value.onClose
  const confirmed = !!authModal.value.confirmed
  const trigger = authModalTrigger
  authModalTrigger = null
  authModal.value = { visible: false, title: '提示', text: '', focusAfter: null, confirmLabel: '', cancelLabel: '', onConfirm: null, onClose: null, confirmed: false }
  syncBodyScrollLock()
  if (hallFiltersOpen.value) nextTick(focusHallFilters)
  else if (f) nextTick(() => { if (!authModal.value.visible) focusAuthField(f) })
  else if (trigger && document.contains(trigger)) nextTick(() => { if (!authModal.value.visible) trigger.focus() })
  if (typeof onClose === 'function') onClose(confirmed)
}
// ===== 2026-11-17：移动端覆盖式侧边抽屉（仅 ≤640px；桌面顶栏行为不变） =====
function isMobileDrawer() { return typeof window !== 'undefined' && window.innerWidth <= 640 }
// 每个覆盖层关闭时重新核对全部锁持有者，沿用原来关闭后恢复空值的口径。
function syncBodyScrollLock() {
  document.body.style.overflow = authModal.value.visible || hallFiltersOpen.value
    || (menuOpen.value && isMobileDrawer()) || picker.value ? 'hidden' : ''
}
function openHallFilters() {
  if (!isMobileDrawer() || authModal.value.visible) return
  hallFiltersOpen.value = true
}
function focusHallFilters() {
  if (!hallFiltersOpen.value || authModal.value.visible) return
  const panel = hallFiltersPanel.value
  const first = panel && Array.prototype.find.call(panel.querySelectorAll('button, input, select, [tabindex]'),
    el => !el.disabled && el.getAttribute('tabindex') !== '-1' && el.getClientRects().length)
  const target = first || panel
  target?.focus({ preventScroll: true })
}
function closeHallFilters(refocus = true) {
  if (!hallFiltersOpen.value) return
  hallFiltersOpen.value = false
  if (refocus) nextTick(() => {
    if (!authModal.value.visible && hallFiltersBtn.value?.getClientRects().length) hallFiltersBtn.value.focus({ preventScroll: true })
  })
}
function restoreHallFiltersBackground() {
  hallFiltersObserver?.disconnect()
  hallFiltersObserver = null
  hallFiltersInertNodes.forEach(el => { el.inert = false })
  hallFiltersInertNodes = []
}
function isolateHallFiltersBackground() {
  const panel = hallFiltersPanel.value
  const main = panel?.closest('main')
  if (!main) return
  const background = new Set([
    document.querySelector('header'), document.querySelector('.tabbar'), document.querySelector('.app-footer'),
    ...main.children, ...panel.parentElement.children,
  ])
  background.forEach(el => {
    if (!el || el.contains(panel) || el.inert || el.matches('.hall-filters-backdrop, .auth-modal-backdrop, .picker-backdrop')) return
    el.inert = true
    hallFiltersInertNodes.push(el)
  })
}
let drawerTouchX = null
function onDrawerTouchStart(e) { drawerTouchX = e.touches && e.touches[0] ? e.touches[0].clientX : null }
function onDrawerTouchEnd(e) {
  if (drawerTouchX == null) return
  const x = e.changedTouches && e.changedTouches[0] ? e.changedTouches[0].clientX : null
  if (x != null && x - drawerTouchX > 60) closeDrawer()
  drawerTouchX = null
}
function focusDrawerItem(target) {
  const nav = mobileNav.value
  if (!nav || !target) return
  target.focus({ preventScroll: true })
  // preventScroll 也禁止抽屉内部的自动滚动，只在这里补回自身的可见性滚动。
  const frame = nav.getBoundingClientRect(), item = target.getBoundingClientRect()
  const top = frame.top + nav.clientTop
  if (item.top < top) nav.scrollTop += item.top - top
  else if (item.bottom > top + nav.clientHeight) nav.scrollTop += item.bottom - top - nav.clientHeight
}
function closeDrawer(refocus = true) {
  menuOpen.value = false
  if (refocus) nextTick(() => { if (menuBtn.value) menuBtn.value.focus({ preventScroll: true }) })
}
function onDrawerBreakpointChange(e) {
  if (!e.matches) return
  if (menuOpen.value) closeDrawer(false)
  if (hallFiltersOpen.value) closeHallFilters(false)
}
function onDocKeydown(e) {
  if (e.key === 'Escape') {
    if (picker.value) { picker.value = null; return }
    if (authModal.value.visible) { closeAuthModal(); return }
    if (notifTypeMenuOpen.value) { closeNotifTypeMenu(); return }
    if (hallFiltersOpen.value) { closeHallFilters(); return }
    if (menuOpen.value && isMobileDrawer()) { closeDrawer(); return }
  }
  // 浮层打开时把 Tab 焦点圈定在浮层面板内（确认框与信息框通用）。
  if (e.key === 'Tab' && authModal.value.visible) {
    const card = authModalCard.value
    if (!card) { e.preventDefault(); return }
    const items = Array.prototype.slice.call(card.querySelectorAll('button, a[href], input, select, textarea, [tabindex]'))
      .filter(el => !el.disabled && el.getAttribute('tabindex') !== '-1')
    if (!items.length) { e.preventDefault(); return }
    const first = items[0], last = items[items.length - 1]
    const active = document.activeElement
    if (e.shiftKey && (active === first || !card.contains(active))) { e.preventDefault(); last.focus() }
    else if (!e.shiftKey && (active === last || !card.contains(active))) { e.preventDefault(); first.focus() }
    return
  }
  if (e.key === 'Tab' && hallFiltersOpen.value) {
    const panel = hallFiltersPanel.value
    if (!panel) { e.preventDefault(); return }
    const items = Array.prototype.slice.call(panel.querySelectorAll('button, a[href], input, select, textarea, [tabindex]'))
      .filter(el => !el.disabled && el.getAttribute('tabindex') !== '-1' && el.getClientRects().length)
    if (!items.length) { e.preventDefault(); panel.focus(); return }
    const first = items[0], last = items[items.length - 1]
    const active = document.activeElement
    if (e.shiftKey && (active === first || !panel.contains(active))) { e.preventDefault(); last.focus() }
    else if (!e.shiftKey && (active === last || !panel.contains(active))) { e.preventDefault(); first.focus() }
    return
  }
  if (e.key === 'Tab' && menuOpen.value && isMobileDrawer()) {
    const nav = mobileNav.value
    if (!nav) return
    const items = Array.prototype.slice.call(nav.querySelectorAll('button')).filter(el => !el.disabled)
    if (!items.length) return
    // 入场期间原生 Tab 聚焦中间项也会横滚 body，整个抽屉 Tab 路径统一处理。
    e.preventDefault()
    const index = items.indexOf(document.activeElement)
    const next = e.shiftKey ? (index <= 0 ? items.length - 1 : index - 1) : (index + 1) % items.length
    if (next === 0) nav.scrollTop = 0
    else if (next === items.length - 1) nav.scrollTop = nav.scrollHeight
    focusDrawerItem(items[next])
  }
}
function firstHallGuideSeenKey(accountName) {
  return 'cb_new_account_hall_guide_seen:' + encodeURIComponent(String(accountName || '').trim())
}
function showPendingFirstHallGuide(sessionUser) {
  let pending
  try { pending = JSON.parse(sessionStorage.getItem(NEW_ACCOUNT_HALL_GUIDE_PENDING_KEY) || 'null') } catch (_) { pending = null }
  const accountName = String(sessionUser?.account || '').trim()
  if (!pending || !accountName || pending.account !== accountName) return
  sessionStorage.removeItem(NEW_ACCOUNT_HALL_GUIDE_PENDING_KEY); localStorage.removeItem(NEW_ACCOUNT_HALL_GUIDE_PENDING_KEY)
  if (!localStorage.getItem(firstHallGuideSeenKey(accountName))) firstHallGuideVisible.value = true
}
function dismissFirstHallGuide() {
  const accountName = String(user.value?.account || '').trim()
  if (accountName) localStorage.setItem(firstHallGuideSeenKey(accountName), '1')
  firstHallGuideVisible.value = false
}
async function login() {
  if (loginBusy.value) return
  sessionExpiredNotice.value = ''
  // 2026-11-17：登录只判空（不泄露账号是否存在），空则聚焦对应字段、不发请求。
  loginErrors.value = { account: account.value ? '' : '请输入账号', password: password.value ? '' : '请输入密码' }
  if (loginErrors.value.account || loginErrors.value.password) {
    focusAuthField(loginErrors.value.account ? 'login-account' : 'login-password')
    return
  }
  loginBusy.value = true
  loginHint.value = false
  try {
    const j = await api('/login', 'POST', { account: account.value, password: password.value })
    firstHallGuideVisible.value = false
    token.value = j.token; sessionStorage.setItem('token', j.token); localStorage.removeItem('token'); user.value = j.user; showMsg('登录成功')
    sessionSynced.value = true; sessionSyncFailed.value = false
    saveIdentity(apiBase.value, j.user)
    loginHint.value = false
    // 任务 9：登录成功后清空密码框，避免明文口令留在页面上。
    password.value = ''
    // 任务 3（换号串号）：先清掉上一个账号的缓存状态，再拉当前账号的；
    // 只拉大厅不够——顶栏未读数常驻显示，通知必须登录时就重拉，否则
    // 停在通知页换号会直接亮出上一个人的列表。
    clearAccountState()
    if (user.value.restricted) {
      authReturn.value = null
      view.value = 'restricted'
      return
    }
    // 登录页是单独一页：默认进大厅（2026-11-10 游客不看内容）。
    // 2026-11-17：有来源（authReturn）时回来源；详情先刷新再展示。
    const ret = authReturn.value
    authReturn.value = null
    const deepLinkId = activityIdFromUrl()
    if (ret && ret.view === 'detail' && ret.id != null) {
      await openDetail(ret.id)
    } else if (deepLinkId != null) {
      await openDetail(deepLinkId)
    } else if (ret && ret.view) {
      view.value = ret.view
    } else {
      view.value = 'hall'
    }
    // 任务 15（2026-11-13）：切到大厅并渲染完成后回到页顶，注册成功横幅才在视口内。
    await nextTick()
    window.scrollTo(0, 0)
    if (view.value === 'hall') showPendingFirstHallGuide(j.user)
    // 登录与注册成功反馈由 showMsg 呈现为自动消失的非阻塞提示；读取与跳转流程不变。
    loadHall(); loadNotif()
    if (view.value === 'my') { loadMy(); loadOrganized(); loadCredit(); loadMyGovernance() }
  } catch (e) {
    // 批次 C / 任务 17：仅登录失败改非锁屏横幅，沿用 5 秒自动消失和 × 关闭。
    // 注册失败/登录已失效等其他 showAuthModal 调用不变。
    showMsg('登录失败：' + friendlyErr(e))
    loginHint.value = true
    await nextTick()
    window.scrollTo(0, 0)
  } finally { loginBusy.value = false }
}
async function quick(a) {
  // 任务 19：演示账号默认不选；未选时给出提示，不发起登录。
  if (!a) { msg.value = '请先选择一个演示账号'; return }
  account.value = a
  // 2026-12-15 用户令：答辩/录制演示账号一键进入（一次性演示账号）。
  password.value = '' /* 演示账号密码不入仓 */
  await login()
}
// G01：个人资料完整入口。进入页面时重新读取 /me，避免资料页展示旧的联系方式。






async function register() {
  if (registerBusy.value) return
  sessionExpiredNotice.value = ''
  registerBusy.value = true
  // 任务 3（2026-11-15）：注册失败不应留下「还没有账号？」的登录引导。
  loginHint.value = false
  try {
    // 昵称留空时取账号前 30 个 Unicode 字符（按字符计，非字节计）。
    await api('/register', 'POST', { account: account.value, password: password.value, nickname: nickname.value || [...account.value].slice(0, 30).join('') })
    sessionStorage.setItem(NEW_ACCOUNT_HALL_GUIDE_PENDING_KEY, JSON.stringify({ account: String(account.value).trim() }))
    await login()
    // 任务 5：login() 会把提示写成「登录成功」；注册路径须保留「注册成功」。
    // 任务 18：注册成功横幅同样 5 秒后自动消失。
    if (user.value) showMsg('注册成功，已自动登录')
  } catch (e) {
    // 2026-11-17：可映射到字段的失败同时回填字段槽位；结果型反馈统一走居中浮层。
    const text = friendlyErr(e)
    const mapped = mapRegServerError(e)
    const fieldText = regErrors.value.account || regErrors.value.nickname || regPwdServerError.value
    const focusId = mapped
      ? (regErrors.value.account ? 'reg-account' : (regErrors.value.nickname ? 'reg-nickname' : 'reg-password'))
      : null
    showAuthModal('注册失败', mapped ? (fieldText || text) : text, focusId)
  } finally { registerBusy.value = false }
}
async function resignup(aid) {
  if (signupLocked.value) return
  const returnFocus = document.activeElement
  const c = membershipContext(aid)
  let handedOff = false
  resignupBusy.value = true
  try {
    const fresh = await api('/activities/' + aid)
    if (!currentMembershipContext(c)) return
    resignupBusy.value = false
    handedOff = true
    confirmSignupConditions(fresh, submitResignup, returnFocus)
  } catch (e) { await recoverMembershipFailure(e, c) }
  finally { if (!handedOff && c.token === token.value) resignupBusy.value = false }
}
async function submitResignup(aid, body, activity) {
  // 2026-11-20 任务 1：重新报名也加 busy 守卫，慢网下重复点只提交一次；
  // 提示条与「我的活动」按钮在 resignupBusy 期间置灰并显示「正在报名…」。
  if (resignupBusy.value) return
  resignupBusy.value = true
  const scope = 'resignup:' + aid + (body ? ':conditions-confirmed' : ''), c = membershipContext(aid)
  try {
    const j = await postConfirmable('/activities/' + aid + '/signup', body, idemKeyFor(scope), undefined, '已取消，可稍后再报')
    if (!currentMembershipContext(c)) return
    clearIdemKey(scope)
    if (j === CONFLICT_CANCELLED) return
    acknowledgedConditions.delete(String(aid))
    refreshMembershipNotifications(c)
    // 任务 19 返工：重新报名后刷新当前详情（与 signup() 一致）——
    // 否则详情仍显示已退出（名额 0/6、「报名」按钮），与横幅/接口不一致。
    // openDetail 会清空 msg，须在它之后设置提示；只刷新当前正打开的同一活动。
    await refreshCurrentDetail(aid)
    // 任务 1（2026-11-19）：冲突提醒用最新的「我的报名」；仅在详情仍是同一活动时计算。
    await loadMy()
    if (!currentMembershipContext(c)) return
    membershipNotice.value = null
    // 任务 14：重新报名也用用户语言，按重新拉到的详情实际状态写（与 signup() 一致）。
    const st = detail.value?.my_status || j?.my_status
    const rank = detail.value?.my_rank || j?.my_rank
    const conflictTitles = (detail.value && (detail.value.id === aid || detail.value.activity_id === aid))
      ? await conflictingFormalTitles(detail.value) : []
    showMsg(st === 'WAITING'
      ? waitlistMsg(rank) + (conflictTitles.length ? '。提醒：该时段你已报名「' + conflictTitles.join('」「') + '」，如递补成功需二选一' : '')
      : st === 'INVITED' ? '你收到递补邀请，请及时确认' : formalSignupSuccessText(activity))
    // 任务 14：报名提示 5 秒自动消失（与登录横幅一致）；切页时 go() 也会清除。
    withdrawNotice.value = null
    loadMy()
    loadHall()
  } catch (e) {
    if (c.token === token.value && !isUncertainErr(e)) clearIdemKey(scope)
    await recoverMembershipFailure(e, c)
  } finally { if (c.token === token.value) resignupBusy.value = false }
}
// 任务 19：从退出提示条点「重新报名」。
async function resignupFromNotice() {
  if (withdrawNotice.value?.activityId) await resignup(withdrawNotice.value.activityId)
}
// 任务 3（换号串号）：按账号缓存的前端状态集中清理——通知列表、
// 未读数、我的活动（我报名的 + 我组织的）、详情页（含 my_status /
// 组织者名单，均属当前账号视角）。登录成功后、退出时、token 失效时都走这里。
function clearAccountState() { picker.value = null; hallReadSeq++; hallSweepSeq = null; hallMoreBusy.value = false; hallLoading.value = false; hallMoreError.value = ''; cancelDrafts.clear(); rosterSeq++; rosterState.value = null; detailRosterState.value = null; rosterTargetId.value = null; rosterLoading.value = false; activityEditId.value = null; rescheduleOpen.value = false; navigationSeq++; detailSeq++; acknowledgedConditions.clear(); signupPending.value = false; signupBusy.value = false; resignupBusy.value = false; detailRefreshing.value = false; detailReadError.value = ''; membershipNotice.value = null; expiredRefreshed.value = new Set(); idemKeyCache.clear(); pendingConfirmations.clear(); actionBusy.value = new Set(); invalidateProfile(); myReadSeq++; orgReadSeq++; myPage.value = 0; orgPage.value = 0; myHasMore.value = false; orgHasMore.value = false; myMoreBusy.value = false; orgMoreBusy.value = false; activityStatusMap.value = {}; waitingRanks.value = {}; mine.value = []; organized.value = []; notifs.value = []; unread.value = 0; detail.value = null; acceptSuccess.value = null; highlightPartId.value = null; notifInviteMissing.value = null; myMessages.value = []; withdrawNotice.value = null; rosterActivity.value = null; rosterError.value = ''; credit.value = null; creditEntries.value = []; myAppeals.value = []; myComplaints.value = []; adminData.value = emptyAdminData(); adminResetCred.value = null; adminBanTarget.value = null; adminBanImpact.value = null; adminUserQuery.value = ''; userMenuOpen.value = false; notifFilter.value = 'all'; notifType.value = ''; menuOpen.value = false; myError.value = ''; orgError.value = ''; profileForm.value = { nickname: '', contact: '' }; profileErrors.value = { nickname: '', contact: '' }; profileError.value = '' }
// 顶栏披露：只有 nav 的四个主工作区进入「当前页」语义；详情沿用来源分区。
const navCurrent = computed(() => ({
  hall: 'hall', my: 'my', notif: 'notif', publish: 'publish',
  detail: detailFrom.value
})[view.value] || null)
// 用户菜单：Esc 关闭并把焦点交还昵称按钮；菜单项执行完（含异步）后关闭。
function closeUserMenu(refocus) {
  userMenuOpen.value = false
  if (refocus) nextTick(() => { if (userMenuBtn.value) userMenuBtn.value.focus() })
}
// 披露组件：焦点离开整个账户区（Tab 走完菜单项）时收起，不抢焦点。
function onUserMenuFocusOut(e) {
  if (!userMenuOpen.value) return
  if (e.relatedTarget && userMenu.value && userMenu.value.contains(e.relatedTarget)) return
  closeUserMenu(false)
}
async function userMenuRun(fn) {
  try { await fn() } finally { userMenuOpen.value = false }
}
async function logout() {
  clearCapRingCache()
  sessionExpiredNotice.value = ''
  const previousToken = token.value
  if (isAuthSuccessMsg(msg.value)) msg.value = ''
  token.value = ''; sessionStorage.removeItem('token'); localStorage.removeItem('token'); user.value = null; clearAccountState(); view.value = 'hall'
  syncActivityUrl(null)
  clearIdentity(apiBase.value); sessionSynced.value = false; sessionSyncFailed.value = false; hallCached.value = false
  // 任务 9：退出时清空密码框。
  password.value = ''
  // 任务 2：回到登录页时刷新底部的大厅摘要。
  loadLoginHall()
  if (previousToken) {
    const root = (apiBase.value.trim().replace(/\/$/, '') || '') + '/api/v1'
    try { await fetch(root + '/auth/logout', { method: 'POST', headers: { Authorization: 'Bearer ' + previousToken } }) } catch (_) { }
  }
}
// 场景图库共用 canonical 路径保存；主题与宽幅变体只在显示时解析。
const COVER_GALLERY = [
  { n: 1, label: 'G01 校园相遇' },
  { n: 2, label: 'G02 草地结伴' },
  { n: 3, label: 'G03 围桌共创' },
  { n: 4, label: 'G04 羽毛球·双人练习' },
  { n: 5, label: 'G05 羽毛球·四人双打' },
  { n: 6, label: 'G06 羽毛球·新手热身' },
  { n: 7, label: 'G07 桌游·合作探图' },
  { n: 8, label: 'G08 桌游·策略棋盘' },
  { n: 9, label: 'G09 桌游·轻松卡牌' },
  { n: 10, label: 'G10 学习组·并肩自习' },
  { n: 11, label: 'G11 学习组·项目讨论' },
  { n: 12, label: 'G12 兴趣结伴·音乐交流' },
]
const COVER_CANONICAL_RE = /^\/img\/cover-(1[0-2]|[1-9])\.webp$/
function displayCover(url, { wide = false } = {}) {
  if (typeof url !== 'string' || !COVER_CANONICAL_RE.test(url)) return url
  const suffix = (wide ? '-wide' : '') + (darkMode.value ? '-dark' : '')
  return url.replace(/\.webp$/, suffix + '.webp')
}
function isSystemImage(url) {
  return typeof url === 'string' && (
    /^\/img\/cover-(1[0-2]|[1-9])(?:-dark|-wide(?:-dark)?)?\.webp$/.test(url)
    || /^\/img\/hero(?:-dark)?\.webp(?:\?.*)?$/.test(url)
  )
}
// 无手选封面时仍按活动 id 轮换三张通用图，不按类别分配。
function coverImg(activity, { wide = false } = {}) {
  const a = activity || {}
  if (a.cover_url) return displayCover(a.cover_url, { wide })
  const n = ((Number(a.id ?? a.activity_id) || 0) % 3) + 1
  return displayCover('/img/cover-' + n + '.webp', { wide })
}
// 2026-11-17：封面选择与上传。上传走 multipart，不能复用只发 JSON 的 api()，
// 但仍用同一个 envelope 解包与错误文案；Authorization 头与 headers() 口径一致。
function chooseGalleryCover() {
  coverChoice.value = 'gallery'
  if (!coverGallery.value) coverGallery.value = '/img/cover-1.webp'
}
function chooseEditGalleryCover() {
  editCoverChoice.value = 'gallery'
  if (!editCoverGallery.value) editCoverGallery.value = '/img/cover-1.webp'
}
async function uploadCover(file) {
  if (!requireLiveConnection()) throw new Error('当前离线或同步未完成，上传暂不可用')
  if (!file) throw apiFail('请选择图片', 'VALIDATION', null, 400)
  const requestToken = token.value
  if (!await ensureFreshSession(requestToken)) throw apiFail('登录状态暂无法核验，请联网后重试', 'SESSION_CHECK_FAILED', null, 503)
  if (requestToken !== token.value) throw apiFail('登录已失效，请重新登录后重试', 'UNAUTHORIZED', null, 401)
  const root = (apiBase.value.trim().replace(/\/$/, '') || '') + '/api/v1'
  const fd = new FormData()
  fd.append('file', file)
  // 不手动设 Content-Type，交给浏览器带 multipart boundary。
  const h = requestToken ? { 'Authorization': 'Bearer ' + requestToken } : {}
  const r = await fetch(root + '/uploads/image', { method: 'POST', headers: h, body: fd })
  const j = await r.json().catch(() => null)
  if (r.status === 401) expireSession(requestToken, j?.message || j?.error?.message)
  const data = unwrapEnvelope(j, r)
  if (!data || !data.url) throw apiFail('上传失败，请重试', 'UPLOAD_FAILED', null, r.status)
  return data.url
}
async function onPublishCoverFile(e) {
  const file = e.target.files && e.target.files[0]
  if (!file) return
  coverUploading.value = true
  coverUploadError.value = ''
  try {
    coverUploaded.value = await uploadCover(file)
    coverChoice.value = 'upload'
    coverUploadError.value = ''
  } catch (err) {
    coverUploadError.value = friendlyErr(err)
  } finally {
    coverUploading.value = false
    // 允许再次选择同一文件时仍触发 change。
    e.target.value = ''
  }
}
async function onEditCoverFile(e) {
  const file = e.target.files && e.target.files[0]
  if (!file) return
  editCoverUploading.value = true
  editCoverError.value = ''
  try {
    editCoverUploaded.value = await uploadCover(file)
    editCoverChoice.value = 'upload'
    editCoverError.value = ''
  } catch (err) {
    editCoverError.value = friendlyErr(err)
  } finally {
    editCoverUploading.value = false
    e.target.value = ''
  }
}
// 组织者视角打开详情时按当前 cover_url 回显来源：图库第 N 张 / 上传图 / 默认轮换。
function initEditCover(d) {
  editCoverError.value = ''
  editCoverGallery.value = ''
  editCoverUploaded.value = ''
  const url = d && d.cover_url ? String(d.cover_url) : ''
  const m = url.match(COVER_CANONICAL_RE)
  if (m) {
    editCoverChoice.value = 'gallery'
    editCoverGallery.value = url
  } else if (url.startsWith('/uploads/')) {
    editCoverChoice.value = 'upload'
    editCoverUploaded.value = url
  } else {
    editCoverChoice.value = 'default'
  }
}
async function saveEditCover(id) {
  if (editCoverBusy.value || !detail.value) return
  editCoverBusy.value = true
  editCoverError.value = ''
  try {
    // 空串表示清除回默认（后端把 cover_url 置 NULL）。
    const j = await api('/activities/' + id + '/cover', 'PUT', { cover_url: editSelectedCover.value || '' })
    detail.value.cover_url = j && j.cover_url ? j.cover_url : null
    showMsg('封面已更新')
  } catch (e) {
    editCoverError.value = friendlyErr(e)
  } finally {
    editCoverBusy.value = false
  }
}
// Canvas 名额环：正式/容量画成圆环，环心数字改由同尺寸 DOM 文本呈现。
// 画布属性 112（CSS 3.5rem，2x 清晰度），按 data-formal / data-cap 画。
// 2026-11-17：详情页大环（144，CSS 4.5rem）带 data-remaining 时，环心改写剩余名额；
// 大厅环不带该属性，仍写「正式/容量」，两处环弧口径一致。
// 任务 12（2026-11-21）：实测文字-only 缩放时 canvas 固定 px 数字不变，故数字移出画布，
// 由 .cap-ring-number（rem）叠加；画布不再 fillText，避免重影，role=img/aria-label 移到包裹层。
// v2：弧线为类别色 → 主题色渐变，首次出现时按 easeOutBack 弹性转到当前比例（列表依次错开）；
// 切换深浅色 / 配色时传 false 直接重画终态。减少动态效果时一律直接画终态。
const capRingState = new Map()
function clearCapRingCache() {
  capRingState.forEach(({ raf }) => { if (raf) cancelAnimationFrame(raf) })
  capRingState.clear()
}
function drawCapRings(animate = true) {
  const dark = darkMode.value
  const brand = getComputedStyle(document.body).getPropertyValue('--brand').trim() || '#6c4ef2'
  const still = !animate || reduceMotion()
  const ease = t => { const c = 1.6; return 1 + (c + 1) * (t - 1) ** 3 + c * (t - 1) ** 2 }
  // 保留跨分页的数值记录，只释放已离开 DOM 的画布与动画引用。
  capRingState.forEach(state => {
    if (state.element && !state.element.isConnected) {
      if (state.raf) cancelAnimationFrame(state.raf)
      state.element = null; state.raf = 0
    }
  })
  let animationIndex = 0
  document.querySelectorAll('canvas.cap-ring').forEach(cv => {
    const key = cv.dataset.ringKey
    const formal = Number(cv.dataset.formal), cap = Number(cv.dataset.cap)
    if (!key || !cap || Number.isNaN(formal)) return
    const valueKey = `${formal}/${cap}`
    const previous = capRingState.get(key)
    const sameValue = previous?.valueKey === valueKey
    // 同值同画布保留在播动画；强制重画必须绕过此守卫。
    if (!still && sameValue && previous.element === cv) return
    if (previous?.raf) cancelAnimationFrame(previous.raf)
    const immediate = still || sameValue
    const state = { valueKey, element: cv, raf: 0 }
    capRingState.set(key, state)
    const ctx = cv.getContext('2d')
    const s = cv.width
    const cx = s / 2, cy = s / 2, r = s / 2 - 9
    const target = Math.min(1, formal / cap), color = CAT_COLORS[cv.dataset.cat] || brand
    // 只给本次实际起播的环分配错峰位置。
    const t0 = immediate ? 0 : performance.now() + Math.min(animationIndex++, 12) * 60, dur = 900
    function paint(now) {
      const t = immediate ? 1 : Math.min(1, Math.max(0, (now - t0) / dur))
      const frac = target * ease(t)
      ctx.clearRect(0, 0, s, s)
      ctx.lineWidth = 10
      // 任务 13：深色模式空环轨道提亮，避免空名额环看不见。
      ctx.strokeStyle = dark ? 'rgba(238,240,255,0.32)' : 'rgba(23,25,59,0.10)'
      ctx.beginPath(); ctx.arc(cx, cy, r, 0, Math.PI * 2); ctx.stroke()
      if (frac > 0.001) {
        const g = ctx.createLinearGradient(0, 0, s, s)
        g.addColorStop(0, color); g.addColorStop(1, brand)
        ctx.strokeStyle = g
        ctx.lineCap = 'round'
        ctx.beginPath(); ctx.arc(cx, cy, r, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * frac); ctx.stroke()
      }
      state.raf = t < 1 ? requestAnimationFrame(paint) : 0
    }
    paint(performance.now())
  })
}
// DEF-002 / ST-02-01：大厅保持服务端全局开始时间顺序（start_time ASC, id ASC），
// 不再按状态二次分档；同刻按 ID 升序由服务端保证。过滤（已取消、过期已结束）不变。
const hallOrder = list => [...(list || [])]
function currentHallRead(seq, cat, session) {
  return seq === hallReadSeq && cat === category.value && session === token.value
}
function restoreCachedHall(cat = category.value) {
  const cached = readHall(apiBase.value, cat)
  hall.value = hallOrder(cached?.items || [])
  hallPage.value = cached?.page || 0
  hallHasMore.value = false
  hallCached.value = !!cached
}
function requireLiveConnection() {
  if (!writesUnavailable.value) return true
  showMsg('当前离线或同步未完成，报名、退出等操作暂不可用，请联网并同步后再试', 8000)
  return false
}
// 401 只清理发出请求的当前会话；旧请求不能注销后登录的账号。
function expireSession(requestToken, reason = '') {
  if (!requestToken || requestToken !== token.value) return false
  const ret = view.value === 'detail' && detail.value
    ? { view: 'detail', id: detail.value.activity_id || detail.value.id }
    : { view: ['my', 'publish'].includes(view.value) ? view.value : 'hall' }
  sessionExpiredNotice.value = /账号已停用/.test(reason)
    ? '账号已停用，请重新登录后重试' : '登录已失效，请重新登录后重试'
  // 先使旧提示的计时器失效，再关确认框；onClose 不得覆盖失效提示。
  ++msgSeq
  closeAuthModal()
  token.value = ''; sessionStorage.removeItem('token'); localStorage.removeItem('token'); user.value = null
  clearAccountState(); clearIdentity(apiBase.value)
  sessionSynced.value = false; sessionSyncFailed.value = false; hallCached.value = false
  password.value = ''; loginHint.value = false; authReturn.value = ret; view.value = 'hall'
  msg.value = sessionExpiredNotice.value
  void loadLoginHall()
  nextTick(() => window.scrollTo(0, 0))
  return true
}
let sessionCheck = null, sessionVerifiedToken = '', sessionVerifiedAt = 0
async function readSessionIdentity(session) {
  if (sessionCheck?.token === session) return sessionCheck.promise
  const entry = { token: session, promise: api('/me') }
  sessionCheck = entry
  try { return await entry.promise }
  finally { if (sessionCheck === entry) sessionCheck = null }
}
async function syncSession({ background = false } = {}) {
  const session = token.value
  if (!session) return false
  try {
    const response = await readSessionIdentity(session)
    if (session !== token.value) return false
    if (!response?.user) throw new Error('登录状态暂无法核验，请稍后重试')
    user.value = response.user
    sessionVerifiedToken = session; sessionVerifiedAt = Date.now()
    sessionSynced.value = true; sessionSyncFailed.value = false
    saveIdentity(apiBase.value, response.user)
    if (user.value.restricted) view.value = 'restricted'
    else if (!background) { await loadHall(); void loadNotif() }
    return true
  } catch (error) {
    if (session !== token.value) return false
    if (error.status === 401) { expireSession(session); return false }
    if (!background) {
      sessionSynced.value = false; sessionSyncFailed.value = true
      await loadHall()
    }
    return false
  }
}
async function ensureFreshSession(session) {
  if (!session || session !== token.value) return false
  if (sessionVerifiedToken === session && Date.now() - sessionVerifiedAt < 15000) return true
  return await syncSession({ background: true }) && session === token.value
}
// 有效未参与用户也可能缺 my_status：用保护接口查证，不能把公开200当身份凭据。
async function verifyDetailIdentity(fresh, session) {
  if (!session || session !== token.value) return false
  if (Object.prototype.hasOwnProperty.call(fresh || {}, 'my_status')) return true
  const valid = await syncSession({ background: true })
  if (!valid && session === token.value) throw new Error('登录状态暂无法核验，请联网后重试')
  return valid && session === token.value
}
let sessionTimer = null, lastSessionActivity = Date.now()
function onSessionActivity() {
  const resumed = Date.now() - lastSessionActivity >= 30000
  lastSessionActivity = Date.now()
  if (resumed) checkVisibleSession()
}
function checkVisibleSession() {
  if (token.value && !document.hidden && networkOnline.value) void syncSession({ background: true })
}
function pollActiveSession() {
  // /me 会 touch 会话；空闲页面不持续心跳，保留后端空闲到期语义。
  if (Date.now() - lastSessionActivity < 30000) checkVisibleSession()
}
function onNetworkOffline() {
  networkOnline.value = false
  hallReadSeq++; hallLoading.value = false; hallMoreBusy.value = false
  restoreCachedHall()
}
function onNetworkOnline() {
  networkOnline.value = true
  if (token.value) void syncSession()
  else void loadLoginHall()
}
async function loadHall() {
  listEpoch.value.hall++
  const seq = ++hallReadSeq, cat = category.value, session = token.value
  hallLoading.value = true; loadError.value = ''; hallMoreError.value = ''
  hallPage.value = 0; hallHasMore.value = false; hallMoreBusy.value = false
  try {
    const params = pageQuery()
    // 2026-12-15 大厅空白修复：未结束优先（order=preview），否则旧已结束活动
    // 按开始时间升序填满第一页、前端折叠/隐藏后卡片区整片空白。
    params.set('order', 'preview')
    // 保留标题/介绍/条件的本地搜索；服务端 q 仅查标题，不能先裁掉其他命中。
    if (cat) params.set('category', cat)
    const j = await api('/activities?' + params.toString())
    if (!currentHallRead(seq, cat, session)) return
    hall.value = hallOrder(rememberListPage('hall', j, API_PAGE_SIZE))
    hallPage.value = pageOf(j, 1)
    hallHasMore.value = pagedHasMore(j, hall.value.length)
    hallCached.value = false
    saveHall(apiBase.value, cat, hall.value, hallPage.value, hallHasMore.value)
  } catch (e) {
    if (!currentHallRead(seq, cat, session)) return
    loadError.value = friendlyErr(e)
    restoreCachedHall(cat)
    hallHasMore.value = false
  } finally {
    if (currentHallRead(seq, cat, session)) {
      hallLoading.value = false
      await nextTick(); drawCapRings()
      if (q.value.trim()) void ensureHallFullyLoaded()
    }
  }
}
async function retryHall() { await loadHall() }
// 同一类别/会话/刷新世代追加，页码只在有效成功后推进；失败保留原页与已有结果。
async function loadMoreHall() {
  if (hallLoading.value || hallMoreBusy.value || !hallHasMore.value) return false
  const seq = hallReadSeq, cat = category.value, session = token.value
  hallMoreBusy.value = true; hallMoreError.value = ''
  try {
    const next = hallPage.value + 1, params = pageQuery(next)
    params.set('order', 'preview')
    if (cat) params.set('category', cat)
    const j = await api('/activities?' + params.toString())
    if (!currentHallRead(seq, cat, session)) return false
    if (pageOf(j, next) !== next) throw new Error('分页响应未前进，请重试')
    const items = rememberListPage('hall', j, API_PAGE_SIZE)
    const seen = new Set(hall.value.map(a => String(a.id)))
    const added = items.filter(a => { const id = String(a.id); if (seen.has(id)) return false; seen.add(id); return true })
    const more = pagedHasMore(j, hall.value.length + added.length)
    if (!added.length && (items.length || more)) throw new Error('分页响应没有新增活动，请重试')
    hall.value = hallOrder(hall.value.concat(added))
    hallPage.value = next; hallHasMore.value = more
    saveHall(apiBase.value, cat, hall.value, hallPage.value, hallHasMore.value)
    await nextTick(); drawCapRings()
    return true
  } catch (e) {
    if (currentHallRead(seq, cat, session)) hallMoreError.value = friendlyErr(e)
    return false
  } finally { if (currentHallRead(seq, cat, session)) hallMoreBusy.value = false }
}
async function retryMoreHall() {
  if (await loadMoreHall()) void ensureHallFullyLoaded()
}
// 无固定轮数截断；用页码与新增ID检测无进展，异常时明确未搜完且可重试原页。
async function ensureHallFullyLoaded() {
  const seq = hallReadSeq
  if (hallSweepSeq === seq || hallLoading.value || hallMoreBusy.value || loadError.value || hallMoreError.value) return
  hallSweepSeq = seq
  try {
    while (seq === hallReadSeq && view.value === 'hall' && q.value.trim() && hallHasMore.value) {
      if (!await loadMoreHall()) break
    }
  } finally { if (hallSweepSeq === seq) hallSweepSeq = null }
}
let hallSearchTimer = null
watch([q, view], () => {
  if (hallSearchTimer) { clearTimeout(hallSearchTimer); hallSearchTimer = null }
  if (!q.value.trim() || view.value !== 'hall') return
  hallSearchTimer = setTimeout(() => {
    hallSearchTimer = null
    void ensureHallFullyLoaded()
  }, 300)
})
watch([loginPreviewQuery, loginPreviewCategory], () => {
  ++loginHallReadSeq
  loginPreviewLoading.value = true
  if (loginPreviewSearchTimer) clearTimeout(loginPreviewSearchTimer)
  loginPreviewSearchTimer = setTimeout(() => {
    loginPreviewSearchTimer = null
    void loadLoginHall()
  }, 300)
}, { flush: 'sync' })
// 任务 2（2026-11-11）：登录页的大厅摘要。走公开 GET /activities（无需 token），
// 过滤规则与大厅视图一致（默认不列已取消活动），只存列表供登录页显示数量与名称。
async function loadLoginHall() {
  const seq = ++loginHallReadSeq, path = loginPreviewPath.value
  listEpoch.value.login++
  loginHallError.value = false
  try {
    // 修复项 5（2026-11-22）：侧栏空间有限，首批请求页大小与侧栏每页 10 条对齐；
    // 沿用站内分类名单口径，不改接口契约与服务端分页。
    const j = await api(path)
    if (seq !== loginHallReadSeq || path !== loginPreviewPath.value) return
    loginHall.value = hallOrder(rememberListPage('login-preview', j, 10).filter(a => a.status !== 'CANCELLED' && !hallStaleEnded(a)))
  } catch (_) {
    if (seq !== loginHallReadSeq || path !== loginPreviewPath.value) return
    loginHall.value = []; loginHallError.value = true
  } finally {
    if (seq === loginHallReadSeq && path === loginPreviewPath.value) loginPreviewLoading.value = false
  }
}
async function openDetail(id) {
  // 受限账号直达/站内打开详情一律带回受限页（保留 ?activity= 参数作尝试证据）。
  if (user.value?.restricted) { syncActivityUrl(id); view.value = 'restricted'; return }
  navigationSeq++
  queueRefreshAt = calibratedNow()
  detailReadError.value = ''; membershipNotice.value = null
  // G24：本次请求的序号；返回后若已有更新的请求（切了活动或又刷新了详情），本条响应作废。
  const seq = ++detailSeq, session = token.value
  if (acceptSuccess.value && String(acceptSuccess.value.activityId) !== String(id)) acceptSuccess.value = null
  if (activityEditId.value && String(activityEditId.value) !== String(id)) activityEditId.value = null
  // G24：从 A 切到 B 时关闭改时间面板并清空草稿（同活动刷新不清，见 openReschedule 绑定 id）。
  if (rescheduleForm.value.activityId && String(rescheduleForm.value.activityId) !== String(id)) {
    rescheduleOpen.value = false
    rescheduleForm.value = { deadline: '', start_time: '', end_time: '', activityId: null }
  }
  // 阶段二 CEM-08：切换/刷新活动先清空签到码与出勤核对数据，避免串活动。
  checkinCode.value = null; checkinFetchedAt.value = 0; checkinAutoLoadAt.value = 0; attendanceList.value = []
  // 阶段四 CEM-09：切换活动时清空举报/申诉草稿与对象，避免串活动。
  complaintTarget.value = 'activity'; complaintForm.value = { category: '', reason: '' }
  reportOpen.value = false
  appealForm.value = { reason: '' }
  // 任务 4（2026-11-18）：切换活动时清空上次的报名 / 留言失败提示。
  signupError.value = ''; myMessagesError.value = ''
  try {
    // 记录从哪来（大厅 / 我的活动），详情页返回时回到原地。
    if (view.value !== 'detail') detailFrom.value = view.value === 'my' ? 'my' : 'hall'
    const fresh = await api('/activities/' + id)
    // G24：迟到的旧响应直接丢弃——不覆盖 detail、不动 msg（seq 已被更新的请求顶替）。
    if (seq !== detailSeq || session !== token.value) return
    if (!await verifyDetailIdentity(fresh, session) || seq !== detailSeq || session !== token.value) return
    detail.value = fresh; msg.value = ''
    // 阶段二 CEM-08：按组织者/已结束状态拉签到码或出勤核对；评价表单按 my_evaluation 预填。
    const d = detail.value
    evalForm.value = d.my_evaluation
      ? { rating: Number(d.my_evaluation.rating) || 5, content: d.my_evaluation.content || '' }
      : { rating: 5, content: '' }
    // 2026-11-17：组织者视角按当前 cover_url 回显封面编辑区。
    if (d.roster) { initEditCover(d); seedRoster(detailRosterState, d) }
    else detailRosterState.value = null
    if (d.roster && checkinWindowOpenFor(d)) loadCheckinCode(id)
    if (d.roster && d.status === 'ENDED') loadAttendance(id)
    // 任务 17（2026-11-10）：非组织者视角拉取本人发过的留言及组织者回复；
    // 组织者走名单视图的全部留言，不拉此接口。
    if (user.value && !detail.value.roster) loadMyMessages(id); else myMessages.value = []
    // 详情是独立页（2026-11-10）：切过去并回到页顶，不再在列表里原地展开、
    // 不再跳到列表最上方——之前 scrollIntoView 就是用户说的“跳到第一个”。
    view.value = 'detail'
    syncActivityUrl(id)
    await nextTick()
    if (d.my_status === 'EXPIRED' && d.participation_id && !d.result_note) void loadPartHistory()
    window.scrollTo(0, 0)
    drawCapRings()
  } catch (e) {
    // G24：迟到的失败响应同样丢弃，避免旧活动的错误提示串到当前活动。
    if (seq !== detailSeq) return
    msg.value = '活动详情加载失败：' + friendlyErr(e)
  }
}
// OBS-5：只展示本人历史，不公开他人的事件，不把旧事件当成当前状态或顺延承诺。
function resetPartHistory() {
  partHistorySeq++
  partHistory.value = { pid: null, open: false, loading: false, error: '', loaded: false, items: [] }
}
watch([() => detail.value, view, token], resetPartHistory, { flush: 'sync' })
function togglePartHistory(e) {
  partHistory.value.open = e.target.open
  if (e.target.open && !partHistory.value.loaded && !partHistory.value.loading) void loadPartHistory()
}
async function loadPartHistory() {
  const pid = detail.value?.participation_id, aid = detail.value?.activity_id || detail.value?.id
  if (!user.value || view.value !== 'detail' || !pid || partHistory.value.loading) return
  const seq = ++partHistorySeq, c = membershipContext(aid)
  const state = partHistory.value
  state.pid = pid; state.loading = true; state.error = ''
  const current = () => seq === partHistorySeq && currentMembershipContext(c)
    && view.value === 'detail' && String(detail.value?.participation_id) === String(pid)
  try {
    const rows = await api('/participations/' + pid + '/events')
    if (!current()) return
    if (!Array.isArray(rows) || rows.some(e => !e ||
      (e.participation_id != null && String(e.participation_id) !== String(pid)) ||
      (e.activity_id != null && String(e.activity_id) !== String(aid)) ||
      (e.user_id != null && String(e.user_id) !== String(c.owner)))) throw new Error('参与记录与当前对象不一致，请重试')
    state.items = rows; state.loaded = true
  } catch (e) {
    if (current()) state.error = '参与记录读取失败：' + friendlyErr(e)
  } finally { if (current()) state.loading = false }
}
function partEventOutcomeText(e) {
  if (e.event_type === 'SIGNUP_CLOSED') return e.from_status === 'INVITED' ? '报名截止，原邀请作废' : (e.detail || '报名截止，未获得名额')
  if (e.event_type === 'INVITE_EXPIRED') return '邀请过期，未获得名额'
  return ''
}
function expiredStatusText(obj) {
  if (obj?.result_note) return obj.result_note
  const event = [...partHistory.value.items].reverse().find(item =>
    item.to_status === 'EXPIRED' && ['SIGNUP_CLOSED', 'INVITE_EXPIRED'].includes(item.event_type))
  if (event) return partEventOutcomeText(event)
  return partHistory.value.error ? '报名结果暂时无法确认' : '正在核对报名结果…'
}
function partEventTitle(e) {
  const outcome = partEventOutcomeText(e)
  if (outcome) return outcome
  return ({ SIGNUP_FORMAL: '报名成功', SIGNUP_WAITING: '加入候补', INVITE_ISSUED: '收到递补邀请',
    INVITE_ACCEPTED: '已接受递补', INVITE_REJECTED: '已拒绝递补',
    WITHDRAW: '已退出活动', ABANDON: '已放弃候补', ACTIVITY_CANCELLED: '活动已取消',
    MEMBER_REMOVED: '已被移出活动', RESCHEDULED: '活动信息已变更', CONDITIONS_CONFIRMED: '已确认参与条件',
  })[e.event_type] || '参与记录更新'
}
function legacyExpiryEvent(e) { return e.event_type === 'INVITE_EXPIRED' && e.to_status === 'WAITING' }
function partEventTransition(e) {
  // 旧服务端曾记录 INVITED→WAITING；不渲染成「重回候补」，也不改写原事件数据。
  if (legacyExpiryEvent(e)) return ''
  const labels = { FORMAL: '已报名', WAITING: '候补中', INVITED: '待确认', WITHDRAWN: '已退出', EXPIRED: '已过期', CANCELLED: '已取消' }
  if (e.event_type === 'SIGNUP_CLOSED') return `${labels[e.from_status] || '参与中'} → 已截止`
  if (e.event_type === 'INVITE_EXPIRED') return `${labels[e.from_status] || '待确认'} → 邀请过期`
  const after = e.event_type === 'ABANDON' && e.to_status === 'WITHDRAWN' ? '已放弃候补' : labels[e.to_status]
  if (!after) return ''
  if (e.event_type === 'CONDITIONS_CONFIRMED') return `已确认参与条件（报名状态仍为${after}）`
  const before = labels[e.from_status]
    || (['SIGNUP_FORMAL', 'SIGNUP_WAITING'].includes(e.event_type) ? '尚未报名' : '')
  return before ? before + ' → ' + after : after
}
function partEventDetail(e) {
  if (legacyExpiryEvent(e) || ['SIGNUP_CLOSED', 'CONDITIONS_CONFIRMED'].includes(e.event_type)) return ''
  return e.detail || ''
}
function myHistoryStamp(p) {
  return JSON.stringify([p.user_id, p.updated_at, p.status, p.result_note, p.activity_status])
}
function myHistoryMatches(state, p) {
  return !!state && state.session === token.value && state.owner === String(user.value?.id)
    && state.base === apiBase.value && state.aid === String(p.activity_id)
    && state.stamp === myHistoryStamp(p)
}
function myHistoryFor(p) {
  const state = myPartHistories.value[p.id]
  return myHistoryMatches(state, p) ? state : emptyMyHistory
}
function ensureMyHistory(p) {
  if (!myHistoryMatches(myPartHistories.value[p.id], p)) {
    myPartHistories.value[p.id] = { aid: String(p.activity_id), owner: String(user.value?.id),
      session: token.value, base: apiBase.value, stamp: myHistoryStamp(p), seq: 0,
      open: false, loading: false, error: '', loaded: false, items: [] }
  }
  return myPartHistories.value[p.id]
}
function toggleMyHistory(p, event) {
  const state = ensureMyHistory(p)
  state.open = event.target.open
  if (state.open && !state.loaded && !state.loading) void loadMyHistory(p)
}
async function loadMyHistory(p) {
  if (view.value !== 'my' || myTab.value !== 'history' || !token.value || user.value?.id == null) return
  const pid = String(p.id), aid = String(p.activity_id), owner = String(user.value.id)
  const state = ensureMyHistory(p)
  if (state.loading) return
  if (!/^\d+$/.test(pid) || !/^\d+$/.test(aid)
    || (p.user_id != null && String(p.user_id) !== owner)) {
    state.error = '参与记录与当前账号不一致，请重新查询我的活动'
    return
  }
  const c = membershipContext(p.activity_id), seq = ++state.seq
  state.loading = true; state.error = ''
  const current = () => {
    const row = mine.value.find(item => String(item.id) === pid)
    return state === myPartHistories.value[pid] && seq === state.seq
      && currentMembershipContext(c) && view.value === 'my' && myTab.value === 'history'
      && row && myHistoryMatches(state, row)
      && (row.user_id == null || String(row.user_id) === owner)
  }
  try {
    const rows = await api('/participations/' + pid + '/events')
    if (!current()) return
    // 现有接口逐条带出三个归属 ID；缺失或串记录一律不展示。
    if (!Array.isArray(rows) || rows.some(event => !event
      || String(event.participation_id) !== pid || String(event.activity_id) !== aid
      || String(event.user_id) !== owner)) throw new Error('参与记录与当前对象不一致，请重试')
    state.items = rows; state.loaded = true
  } catch (e) {
    if (current()) state.error = '参与记录读取失败：' + friendlyErr(e)
  } finally {
    if (state === myPartHistories.value[pid] && seq === state.seq) state.loading = false
  }
}
watch([token, () => user.value?.id, apiBase], () => { myPartHistories.value = {} }, { flush: 'sync' })
watch([view, myTab], () => {
  if (view.value === 'my' && myTab.value === 'history') return
  for (const state of Object.values(myPartHistories.value)) {
    if (state.loading) { state.seq++; state.loading = false }
  }
}, { flush: 'sync' })
watch(mine, rows => {
  const currentRows = new Map(rows.map(p => [String(p.id), p]))
  for (const [pid, state] of Object.entries(myPartHistories.value)) {
    const row = currentRows.get(pid)
    if (!row || !myHistoryMatches(state, row)) delete myPartHistories.value[pid]
  }
}, { flush: 'sync' })
// 任务 17（2026-11-10）：GET /activities/{id}/messages，本人只返回自己的留言。
async function loadMyMessages(id) {
  if (!token.value) { myMessages.value = []; myMessagesError.value = ''; return }
  try { myMessages.value = pagedItems(await api('/activities/' + id + '/messages')); myMessagesError.value = '' } catch (e) { myMessagesError.value = friendlyErr(e); myMessages.value = [] }
}
// 阶段二 CEM-08：组织者签到码（窗内可用；窗口外后端 400，静默不打扰）。
// ST-11-08：签到窗为半开区间 [start-15m, min(start+30m, end))，OPEN/READY/RUNNING 均可；
// 用校准后的服务端时间判断，不只依赖 RUNNING。
function checkinWindowOpenFor(d, now = calibratedNow()) {
  if (!d || !d.start_time || !d.end_time) return false
  if (!['OPEN', 'READY', 'RUNNING'].includes(d.status)) return false
  const start = parseShanghai(d.start_time), end = parseShanghai(d.end_time)
  if (!Number.isFinite(start) || !Number.isFinite(end)) return false
  return now >= start - 15 * 60000 && now < Math.min(start + 30 * 60000, end)
}
async function loadCheckinCode(id) {
  if (checkinFetching.value === id) return
  checkinFetching.value = id
  try {
    const j = await api('/activities/' + id + '/checkin-code')
    if (!detail.value || (detail.value.activity_id || detail.value.id) !== id) return
    checkinFetchedAt.value = Date.now()
    checkinCode.value = { code: j.code, seconds_left: j.seconds_left, window_start: j.window_start, window_end: j.window_end }
  } catch (_) {
    if (detail.value && (detail.value.activity_id || detail.value.id) === id) checkinCode.value = null
  } finally { if (checkinFetching.value === id) checkinFetching.value = null }
}
// 阶段二 CEM-08：成员签到（输入组织者公布的签到码；429 限流文案由后端透传）。
async function doCheckin(d) {
  if (!d) return
  const id = d.activity_id || d.id
  const input = await modalPrompt('请输入组织者公布的 6 位签到码', { kind: 'text', label: '签到码', defaultValue: '' })
  if (input === null) return
  const code = String(input).trim()
  if (!code) return
  try {
    await api('/activities/' + id + '/checkins', 'POST', { code })
    try { await openDetail(id) } catch (_) {}
    showMsg('签到成功')
  } catch (e) { showMsg(friendlyErr(e)) }
}
// 阶段二 CEM-08：组织者出勤核对列表（每行补可编辑的 _result / _evidence）。
async function loadAttendance(id) {
  try {
    const j = await api('/activities/' + id + '/attendance')
    if (!detail.value || (detail.value.activity_id || detail.value.id) !== id) return
    attendanceList.value = pagedItems(j).map(a => ({ ...a, _result: a.result || 'UNVERIFIED', _evidence: '' }))
  } catch (e) { showMsg(friendlyErr(e)) }
}
// 阶段二 CEM-08：保存单行出勤结论（带 version 做乐观锁；409 等错误直接提示）。
async function saveAttendance(aid, a) {
  if (!a || !aid || savingAttendanceId.value === a.user_id) return
  savingAttendanceId.value = a.user_id
  try {
    await api('/activities/' + aid + '/attendance/' + a.user_id, 'PUT', {
      result: a._result, evidence: (a._evidence || '').trim(), version: a.version,
    })
    showMsg('出勤已保存')
    await loadAttendance(aid)
  } catch (e) { showMsg(friendlyErr(e)) } finally { savingAttendanceId.value = null }
}
// 阶段二 CEM-08：提交/修改本人评价（仅到场成员可评价）。
async function submitEvaluation(d) {
  if (!d || evalBusy.value) return
  const id = d.activity_id || d.id
  evalBusy.value = true
  try {
    await api('/activities/' + id + '/evaluations', 'POST', {
      rating: Number(evalForm.value.rating) || 5, content: evalForm.value.content || '',
    })
    try { await openDetail(id) } catch (_) {}
    showMsg('评价已提交')
  } catch (e) { showMsg(friendlyErr(e)) } finally { evalBusy.value = false }
}
function membershipContext(aid) {
  return { aid, token: token.value, owner: user.value?.id, navigation: navigationSeq }
}
function currentMembershipContext(c) {
  return c.token === token.value && c.owner === user.value?.id && c.navigation === navigationSeq
}
// 原地重查，不导航、不清草稿/横幅；迟到读响应不能覆盖新活动或新会话。
async function refreshCurrentDetail(id) {
  if (view.value !== 'detail' || String(detail.value?.activity_id || detail.value?.id) !== String(id)) return false
  const seq = ++detailSeq, c = membershipContext(id)
  detailRefreshing.value = true
  try {
    const fresh = await api('/activities/' + id)
    if (seq !== detailSeq || !currentMembershipContext(c)) return false
    if (!await verifyDetailIdentity(fresh, c.token) || seq !== detailSeq || !currentMembershipContext(c)) return false
    detail.value = fresh
    if (fresh.roster) seedRoster(detailRosterState, fresh)
    else detailRosterState.value = null
    detailReadError.value = ''
    return true
  } catch (e) {
    if (seq === detailSeq && currentMembershipContext(c)) detailReadError.value = '状态读取失败：' + friendlyErr(e)
    return false
  } finally {
    if (seq === detailSeq && currentMembershipContext(c)) detailRefreshing.value = false
  }
}
// 大厅原地更新同一张卡片，不重置分页、筛选或滚动；详情/大厅计数字段在此归一。
async function refreshHallCard(id) {
  if (view.value !== 'hall') return false
  const c = membershipContext(id), seq = hallReadSeq, cat = category.value
  const current = () => view.value === 'hall' && currentMembershipContext(c) && currentHallRead(seq, cat, c.token)
  try {
    const fresh = await api('/activities/' + id)
    if (!current()) return false
    if (!await verifyDetailIdentity(fresh, c.token) || !current()) return false
    const card = hall.value.find(a => String(a.id) === String(id))
    if (!card || !fresh || (fresh.id != null && String(fresh.id) !== String(id))) return false
    Object.assign(card, fresh, {
      id: card.id,
      my_status: fresh.my_status ?? null,
      my_rank: fresh.my_rank,
      status: fresh.status ?? card.status,
      formal_count: fresh.formal_count ?? fresh.formal ?? card.formal_count ?? card.formal ?? 0,
      waiting_count: fresh.waiting_count ?? fresh.waiting ?? card.waiting_count ?? card.waiting ?? 0,
      reserved_count: fresh.reserved_count ?? fresh.reserved ?? card.reserved_count ?? card.reserved ?? 0,
      capacity: fresh.capacity ?? card.capacity,
    })
    await nextTick()
    if (current()) drawCapRings()
    return current()
  } catch (_) { return false }
}
async function refreshMembership(id) {
  if (view.value === 'hall') return refreshHallCard(id)
  if (view.value === 'detail') return refreshCurrentDetail(id)
  if (view.value === 'my') return loadMy()
  return false
}
async function recoverMembershipFailure(e, c, { signup: isSignup = false } = {}) {
  if (!currentMembershipContext(c)) return
  if (e.status === 401) { expireSession(c.token); return }
  const queried = await refreshMembership(c.aid)
  if (!currentMembershipContext(c)) return
  const text = (isUncertainErr(e) ? '提交结果暂不确定：' : '操作未完成：') + friendlyErr(e)
    + (queried ? '；已重新查询最新状态，请以当前状态为准。' : '；状态重查失败，请先重新查询，不要反复提交。')
  membershipNotice.value = { activityId: c.aid, text }
  if (isSignup) signupError.value = text
  else msg.value = text
}
// G16：首次/重报共用一步明确同意；确认仅保留在当前会话与相同条件文本下。
async function confirmSignupConditions(a, send, returnFocus = document.activeElement) {
  if (!requireLiveConnection()) return
  if (!a || signupLocked.value) return
  const id = a.activity_id || a.id, c = membershipContext(id)
  signupPending.value = true
  const verified = await ensureFreshSession(c.token)
  if (!currentMembershipContext(c)) return
  signupPending.value = false
  if (!verified) { showMsg('登录状态暂无法核验，请联网后重试'); return }
  if (!canSignup(a) || deadlinePassed(a, calibratedNow())) { showMsg('当前已不可报名，请刷新活动状态'); return }
  const conditions = String(a.conditions || '').trim()
  signupError.value = ''
  signupPending.value = true
  const submit = (confirmed = false) => {
    signupPending.value = false
    if (!currentMembershipContext(c)) return
    if (deadlinePassed(a, calibratedNow())) { showMsg('报名已截止，请刷新活动状态'); return }
    if (confirmed) acknowledgedConditions.set(String(id), conditions)
    void send(id, confirmed ? { conditions_confirmed: true } : undefined, a)
  }
  if (!conditions) { submit(); return }
  if (acknowledgedConditions.get(String(id)) === conditions) { submit(true); return }
  const openConfirm = () => {
    if (!currentMembershipContext(c)) { signupPending.value = false; return }
    // 任务 9（2026-11-21）：候补只是排队，标题与按钮不说「报上/报名」；正式报名口径不变。
    const queue = joinsQueue(a)
    showConfirmModal(queue ? '最后确认一下就能加入候补队列' : '最后确认一下就能报上',
      '活动时间：' + fmtWeek(a.start_time) + ' – ' + fmtWeek(a.end_time)
        + '\n活动地点：' + String(a.location || '') + '\n参与条件：' + conditions
        + '\n活动开始前退出不扣信用分；确认缺席扣 10 分。'
        + '\n点继续' + (queue ? '排队' : '报名') + '即表示已阅读并同意以上条件。', {
        returnFocus, confirmLabel: queue ? '我已阅读，继续排队' : '我已阅读，继续报名',
        onConfirm: () => submit(true),
        onClose: confirmed => {
          if (c.token !== token.value) return
          signupPending.value = false
          if (!confirmed && currentMembershipContext(c)) showMsg('已取消，未报名', 4000)
        },
      })
  }
  if (typeof requestAnimationFrame === 'function') requestAnimationFrame(openConfirm)
  else openConfirm()
}
function requestSignup(a) { confirmSignupConditions(a, signup) }
function formalSignupSuccessText(activity) {
  const organizerId = activity?.organizer_id ?? activity?.organizerId
  const isOrganizer = !!activity?.roster || (organizerId != null && user.value?.id != null
    && String(organizerId) === String(user.value.id))
  return '你报上了，你是正式成员' + (isOrganizer ? ''
    : '。不用提前联系组织者，到时直接到活动地点集合；找不到人可查看活动详情页的组织者昵称。')
}
async function signup(id, body, activity) {
  if (signupBusy.value) return
  signupBusy.value = true
  // 任务 4（2026-11-18）：失败提示就地呈现，每次提交先清上次的报名失败提示。
  signupError.value = ''
  const scope = 'signup:' + id + (body ? ':conditions-confirmed' : ''), c = membershipContext(id)
  try {
    // CONFLICT 确认后仍由 postConfirmable 保留原 body、带 confirmConflict 换键提交。
    const j = await postConfirmable('/activities/' + id + '/signup', body, idemKeyFor(scope), undefined, '已取消，可稍后再报')
    if (!currentMembershipContext(c)) return
    clearIdemKey(scope)
    if (j === CONFLICT_CANCELLED) return
    acknowledgedConditions.delete(String(id))
    refreshMembershipNotifications(c)
    if (view.value === 'hall') {
      const refreshed = await refreshHallCard(id)
      if (!currentMembershipContext(c)) return
      if (!refreshed) await loadHall()
      if (!currentMembershipContext(c)) return
      await loadMy()
      if (!currentMembershipContext(c)) return
      const card = hall.value.find(a => String(a.id) === String(id))
      signupError.value = ''; membershipNotice.value = null
      // 局部刷新失败时优先采用本次提交响应，避免沿用旧卡片的参与状态。
      const st = refreshed ? (card?.my_status || j?.my_status) : (j?.my_status || card?.my_status)
      const rank = refreshed ? (card?.my_rank ?? j?.my_rank) : (j?.my_rank ?? card?.my_rank)
      const conflictTitles = await conflictingFormalTitles(card || activity)
      if (!currentMembershipContext(c)) return
      showMsg(st === 'WAITING'
        ? waitlistMsg(rank) + (conflictTitles.length ? '。提醒：该时段你已报名「' + conflictTitles.join('」「') + '」，如递补成功需二选一' : '')
        : st === 'INVITED' ? '你收到递补邀请，请及时确认' : formalSignupSuccessText(card || activity))
      withdrawNotice.value = null
      return
    }
    // 任务 1 + P1-6：报名返回只含 detail() 的字段（无时间/地点/组织者），
    // 直接用它覆盖详情会让 P1-6 那行变空白；改走重新拉详情（全字段），
    // 再置提示（openDetail 会清空 msg，须在它之后设置）。
    await refreshCurrentDetail(id)
    // 任务 1（2026-11-19）：冲突提醒用最新的「我的报名」。
    await loadMy()
    if (!currentMembershipContext(c)) return
    signupError.value = ''; membershipNotice.value = null
    // 任务 14：报名成功提示改用户语言，按重新拉到的详情实际状态写。
    const st = detail.value?.my_status || j?.my_status
    const rank = detail.value?.my_rank || j?.my_rank
    const conflictTitles = await conflictingFormalTitles(detail.value)
    showMsg(st === 'WAITING'
      ? waitlistMsg(rank) + (conflictTitles.length ? '。提醒：该时段你已报名「' + conflictTitles.join('」「') + '」，如递补成功需二选一' : '')
      : st === 'INVITED' ? '你收到递补邀请，请及时确认' : formalSignupSuccessText(activity))
    // 任务 14：报名提示 5 秒自动消失（与登录横幅一致）；切页时 go() 也会清除。
    // 任务 8（2026-11-14）：报名成功后清除退出提示横幅。
    withdrawNotice.value = null
    loadHall()
  } catch (e) {
    if (c.token === token.value && !isUncertainErr(e)) clearIdemKey(scope)
    await recoverMembershipFailure(e, c, { signup: true })
  } finally { if (c.token === token.value) signupBusy.value = false }
}
// 任务 4（2026-11-18）：报名失败后就地重试（直接调 signup，不重弹参与条件确认框）。
async function retrySignup() {
  if (!detail.value || signupBusy.value) return
  requestSignup(detail.value)
}
// 2026-11-17：判断本次退出是正式退出还是放弃候补（详情页确认框与 withdraw 共用）。
function withdrawIsQueued(pid, aid) {
  const queuedStatus = s => ['WAITING', 'INVITED'].includes(s)
  return (detail.value && (detail.value.activity_id || detail.value.id) === aid)
    ? queuedStatus(detail.value.my_status)
    : queuedStatus(mine.value.find(p => p.id === pid)?.status)
}
// 2026-11-17：详情页退出 / 放弃候补的二次确认（§6.3、§6.4.1）。
function formalWithdrawalStarted(pid, aid) {
  if (withdrawIsQueued(pid, aid)) return false
  const a = view.value === 'detail' && detail.value && String(detail.value.activity_id || detail.value.id) === String(aid)
    ? detail.value : mine.value.find(p => String(p.id) === String(pid))
  return activityStarted(a, calibratedNow())
}
function requestWithdraw(pid, aid, title) {
  if (!requireLiveConnection()) return
  if (participationLocked(pid, aid)) return
  if (formalWithdrawalStarted(pid, aid)) { showMsg('活动已开始，无法退出'); return }
  showConfirmModal('确认操作', withdrawIsQueued(pid, aid)
    ? '确认放弃候补排队吗？放弃后将退出队列，如需再排队请重新报名。'
    : '确认退出本次活动吗？退出后名额将按顺序递补给候补的同学。\n活动开始前退出不扣信用分。', {
    onConfirm: () => withdraw(pid, aid, title),
  })
}
async function withdraw(pid, aid, title) {
  const c = membershipContext(aid)
  const record = view.value === 'detail' && String(detail.value?.activity_id || detail.value?.id) === String(aid)
    ? { ...detail.value, status: detail.value.my_status, activity_status: detail.value.status } : mine.value.find(p => String(p.id) === String(pid))
  if (record && ['WAITING', 'INVITED'].includes(record.status) && !canLeaveParticipation(record)) { showMsg('候补已失效，请刷新当前状态'); return }
  // 确认浮层可能跨过开始边界，不能仅靠页面隐藏按钮。
  if (formalWithdrawalStarted(pid, aid)) { showMsg('活动已开始，无法退出'); return }
  const unlock = lockActionKeys(['part-' + pid, 'member-' + aid])
  if (!unlock) return
  // 任务 5：调用 API 前先记下原状态（成功后状态已变，取不到是不是候补）。
  // 2026-11-15 规格：WAITING / INVITED 一律「放弃候补」，走 abandon 接口。
  // G10：详情页与「我的活动」列表都经 requestWithdraw 确认后再提交。
  try {
    const wasQueued = withdrawIsQueued(pid, aid)
    await postRetryable('/participations/' + pid + (wasQueued ? '/abandon' : '/withdraw'))
    // 任务 3-1：详情刷新会清空提示（openDetail 置空 msg），先等刷新完成再置提示；
    // 刷新失败也不吞掉「已退出」。
    if (!currentMembershipContext(c)) return
    refreshMembershipNotifications(c)
    await refreshCurrentDetail(aid)
    if (!currentMembershipContext(c)) return
    // 任务 19：退出提示带重新报名入口，5 秒后自动消失。
    // 任务 5：提示文案区分「放弃候补」与「正式成员退出」。
    const t = title || ''
    withdrawNotice.value = {
      activityId: aid,
      title: t,
      text: wasQueued
        ? (t ? `已放弃活动「${t}」的候补排队。` : '已放弃该活动的候补排队。')
        : (t ? `已退出活动「${t}」。` : '已退出活动。'),
    }
    msg.value = ''
    const snap = withdrawNotice.value
    setTimeout(() => { if (withdrawNotice.value === snap) withdrawNotice.value = null }, 5000)
    if (view.value === 'my') { loadMy(); loadOrganized(); loadCredit(); loadMyGovernance() } else { loadHall() }
  } catch (e) { await recoverMembershipFailure(e, c) } finally { unlock() }
}
// 任务 7：组织者名单视图。复用详情接口（组织者才返回 roster 字段，
// 非组织者无 roster 字段，后端行为不变；此处只做展示层分支）。
async function openRoster(id) {
  if (id == null) return
  go('roster', { load: false })
  const seq = ++rosterSeq, c = membershipContext(id)
  if (String(rosterTargetId.value) !== String(id)) { rosterActivity.value = null; rosterState.value = null }
  rosterTargetId.value = id
  rosterError.value = ''; rosterLoading.value = true
  try {
    const d = await api('/activities/' + id)
    if (seq !== rosterSeq || !currentMembershipContext(c)) return
    if (!d.roster) { rosterActivity.value = null; rosterState.value = null; rosterError.value = '仅组织者可查看名单。'; return }
    rosterActivity.value = d
    seedRoster(rosterState, d)
  } catch (e) {
    if (seq === rosterSeq && currentMembershipContext(c)) rosterError.value = '名单读取失败：' + friendlyErr(e)
  } finally { if (seq === rosterSeq && currentMembershipContext(c)) rosterLoading.value = false }
}
// 2026-11-15 规格：组织者移出成员，先弹框填原因，再提交。
async function removeMember(r, activityId) {
  if (!r) return
  const aid = activityId || rosterActivity.value?.activity_id || rosterActivity.value?.id || detail.value?.activity_id || detail.value?.id
  if (!aid) return
  const unlock = lockActionKeys(['member-' + aid])
  if (!unlock) return
  try {
    const reason = await modalPrompt(`移出成员「${r.nickname}」的原因：`, { label: '移出原因', defaultValue: '' })
    if (reason === null) return
    const text = reason.trim()
    if (!text) { showMsg('请填写移出原因'); return }
    const impact = r.status === 'WAITING'
      ? '该成员将退出候补队列。'
      : r.status === 'INVITED'
        ? '该成员的待确认邀请将作废并释放预留名额，符合条件的下一位候补将收到递补邀请。'
        : '该成员将退出活动并释放正式名额，符合条件的下一位候补将收到递补邀请。'
    if (!await modalConfirm(`确认移出成员「${r.nickname}」？\n原因：${text}\n${impact}\n系统将通知该成员并保留处理记录；撤销移出不会自动恢复名额。`)) return
    await postRetryable('/activities/' + aid + '/members/' + r.user_id + '/remove', { reason: text })
    showMsg('已移出该成员')
    if (view.value === 'roster') await openRoster(aid)
    else if (detail.value) { try { await openDetail(aid) } catch (_) {} }
    loadMy(); loadOrganized()
  } catch (e) { showMsg(friendlyErr(e)) } finally { unlock() }
}
async function accept(id, ctx) {
  const aid = ctx?.activityId ?? invitationActivityId(id)
  const unlock = lockActionKeys(['inv-' + id, ...(aid != null ? ['member-' + aid] : [])])
  if (!unlock) return
  const scope = 'accept:' + id, c = membershipContext(aid)
  try {
    // CONFLICT 确认后仍由 postConfirmable 带 confirmConflict 换键提交。
    const j = await postConfirmable('/invitations/' + id + '/accept', undefined, idemKeyFor(scope), '名额状态可能已变化。')
    if (!currentMembershipContext(c)) return
    clearIdemKey(scope)
    if (j === CONFLICT_CANCELLED) return
    // 2026-11-19 靶子 B：先 await openDetail 刷新（它内部会清 msg），再设成功横幅与入口，
    // 否则详情页路径上横幅会被 openDetail 的 msg.value = '' 立刻清掉、入口永不出现。
    // 候补列表路径 detail.value 为 null，不走 openDetail，行为不变。
    await refreshCurrentDetail(aid)
    if (!currentMembershipContext(c)) return
    msg.value = '已接受递补'
    msgAction.value = { text: '已接受递补', label: '查看我报名的活动', run: () => { myTab.value = 'signed'; go('my') } }
    acceptSuccess.value = ctx || (detail.value ? { activityId: detail.value.id || detail.value.activity_id, title: detail.value.title } : null)
    loadMy(); loadNotif()
  } catch (e) {
    if (c.token === token.value && !isUncertainErr(e)) clearIdemKey(scope)
    await recoverMembershipFailure(e, c)
  } finally { unlock() }
}
// 2026-11-17：详情页拒绝递补的二次确认（§6.3）；「我的活动」列表仍一键直达。
function requestReject(id) {
  if (invitationLocked(id)) return
  showConfirmModal('确认操作', '确认拒绝本次递补邀请吗？拒绝后将退出候补队列，如需再排队请重新报名。', {
    onConfirm: () => reject(id),
  })
}
async function reject(id) {
  const aid = invitationActivityId(id), c = membershipContext(aid)
  const unlock = lockActionKeys(['inv-' + id, ...(aid != null ? ['member-' + aid] : [])])
  if (!unlock) return
  try {
    await postRetryable('/invitations/' + id + '/reject')
    // 先刷新详情再设横幅：openDetail 成功会把 msg 清空，反序设置横幅会被覆盖掉。
    if (!currentMembershipContext(c)) return
    await refreshCurrentDetail(aid)
    if (!currentMembershipContext(c)) return
    msg.value = '已拒绝递补'
    acceptSuccess.value = null
    msgAction.value = null
    loadMy(); loadNotif()
  } catch (e) { await recoverMembershipFailure(e, c) } finally { unlock() }
}
// 任务 7（2026-11-20）：/my 与 /my/organized 的记录不含 end_time，
// 按活动 id 拉一次详情补齐，供卡片显示「开始 …–HH:MM」；失败逐条跳过，不挡列表。
async function fillEndTimes(list, key) {
  const pending = list.filter(x => x && !x.end_time && x[key] != null)
  await Promise.all(pending.map(async x => {
    try {
      const d = await api('/activities/' + x[key])
      if (d && d.end_time) x.end_time = d.end_time
      if (d && d.start_time && !x.start_time) x.start_time = d.start_time
    } catch (_) { /* 详情拉取失败：该条不显示结束时间，不影响其他卡片 */ }
  }))
}
// G05：每一页都补齐相同的结束时间/活动阶段/候补名次，不能只丰富第一页。
async function hydrateMyItems(items) {
  await Promise.all(items.map(async p => {
    if (!p || p.activity_id == null) return
    try {
      const d = await api('/activities/' + p.activity_id)
      if (d?.end_time) p.end_time = d.end_time
      if (d?.start_time) p.start_time = d.start_time
      if (d?.status) p.activity_status = d.status
      if (d?.deadline) p.deadline = d.deadline
      if (d?.my_status != null) {
        p.status = d.my_status
        p.invitation_id = d.invitation_id ?? null
        p.invitation_expires_at = d.invitation_expires_at ?? null
      }
      if (d?.my_rank != null) p.my_rank = d.my_rank
      else if (p.status !== 'WAITING' || queueClosed(p)) { delete p.my_rank; delete p.rank }
    } catch (_) { /* 单条补读失败保留原记录，不吞掉列表；服务端仍是最终裁定。 */ }
  }))
}
async function refreshLoadedMy() {
  const seq = myReadSeq, sessionToken = token.value
  const items = mine.value.map(p => ({ ...p }))
  await hydrateMyItems(items)
  if (seq !== myReadSeq || sessionToken !== token.value || view.value !== 'my') return
  mine.value = items
  activityStatusMap.value = { ...activityStatusMap.value, ...Object.fromEntries(
    items.filter(p => p.activity_status).map(p => [p.activity_id, p.activity_status])) }
}
function mergePage(current, items) {
  return [...new Map(current.concat(items).map(item => [String(item.id), item])).values()]
}
async function loadMy(append = false) {
  if (!append) listEpoch.value.my++
  if (append && (myMoreBusy.value || !myHasMore.value)) return false
  const seq = ++myReadSeq, sessionToken = token.value
  myMoreBusy.value = true
  try {
    const p = pageQuerySize(50)
    if (append) p.set('page', String(myPage.value + 1))
    const res = await api('/my?' + p.toString())
    const items = rememberListPage('my', res)
    await hydrateMyItems(items)
    if (seq !== myReadSeq || token.value !== sessionToken) return false
    mine.value = mergePage(append ? mine.value : [], items)
    myPage.value = pageOf(res, append ? myPage.value + 1 : 1)
    myHasMore.value = items.length > 0 && pagedHasMore(res, mine.value.length, 50)
    activityStatusMap.value = { ...activityStatusMap.value, ...Object.fromEntries(
      items.filter(p => p.activity_status).map(p => [p.activity_id, p.activity_status])) }
    myError.value = ''
    return true
  } catch (e) {
    if (seq === myReadSeq && token.value === sessionToken) { myError.value = friendlyErr(e); myRetryAppend.value = append }
    return false
  } finally {
    if (seq === myReadSeq && token.value === sessionToken) myMoreBusy.value = false
  }
}
function loadMoreMy() { return loadMy(true) }
async function loadOrganized(append = false) {
  if (!append) listEpoch.value.org++
  if (append && (orgMoreBusy.value || !orgHasMore.value)) return false
  const seq = ++orgReadSeq, sessionToken = token.value
  orgMoreBusy.value = true
  try {
    const p = pageQuerySize(50)
    if (append) p.set('page', String(orgPage.value + 1))
    const res = await api('/my/organized?' + p.toString())
    const items = rememberListPage('org', res)
    await fillEndTimes(items, 'id')
    if (seq !== orgReadSeq || token.value !== sessionToken) return false
    organized.value = mergePage(append ? organized.value : [], items)
    orgPage.value = pageOf(res, append ? orgPage.value + 1 : 1)
    orgHasMore.value = items.length > 0 && pagedHasMore(res, organized.value.length, 50)
    orgError.value = ''
    return true
  } catch (e) {
    if (seq === orgReadSeq && token.value === sessionToken) { orgError.value = friendlyErr(e); orgRetryAppend.value = append }
    return false
  } finally {
    if (seq === orgReadSeq && token.value === sessionToken) orgMoreBusy.value = false
  }
}
function loadMoreOrganized() { return loadOrganized(true) }
// 阶段三 CEM-10（2026-11-15）：我的信用。后端分页参数名是 pageSize，直接拼在 path 里。
// 旧后端无此接口时静默兜底：不报错、不挡「我的活动」页。
async function loadCredit() {
  try {
    const j = await api('/me/credit?page=1&pageSize=50')
    credit.value = { score: j?.score ?? 100, pendingCount: typeof j?.pendingCount === 'number' ? j.pendingCount : null }
    creditEntries.value = rememberListPage('credit', j?.entries)
  } catch (_) {
    credit.value = { score: 100, pendingCount: null }
    creditEntries.value = []
  }
}
// ===== 阶段四 CEM-09（2026-11-15）：我的申诉 / 举报 =====
async function loadMyGovernance() {
  try { myAppeals.value = rememberListPage('my-appeals', await api('/appeals/mine?page=1&pageSize=50')) } catch (_) { myAppeals.value = [] }
  try { myComplaints.value = rememberListPage('my-complaints', await api('/complaints/mine?page=1&pageSize=50')) } catch (_) { myComplaints.value = [] }
}
// 详情页举报：活动版传 activity_id，组织者版传 subject_user_id。
async function submitComplaint() {
  if (complaintBusy.value || !detail.value) return
  const category = complaintForm.value.category
  const reason = complaintForm.value.reason.trim()
  if (!category) { showMsg('请选择举报类别'); return }
  if (!reason) { showMsg('请填写举报理由'); return }
  const body = { category, reason }
  if (complaintTarget.value === 'organizer') {
    if (!detail.value.organizer_id) { showMsg('找不到组织者信息，请刷新后重试'); return }
    body.subject_user_id = detail.value.organizer_id
  } else {
    body.activity_id = detail.value.activity_id || detail.value.id
  }
  complaintBusy.value = true
  try {
    await api('/complaints', 'POST', body)
    complaintForm.value = { category: '', reason: '' }
    showMsg('举报已提交，管理员会尽快处理')
  } catch (e) { showMsg(friendlyErr(e)) } finally { complaintBusy.value = false }
}
// 出勤申诉：仅出勤结果已定版（finalized_at 存在）时可提交。
async function submitAttendanceAppeal(d) {
  if (appealBusy.value || !d || !d.my_attendance) return
  if (d.my_attendance.id === undefined || d.my_attendance.id === null) { showMsg('暂无法提交申诉，请刷新后重试'); return }
  const reason = appealForm.value.reason.trim()
  if (!reason) { showMsg('请填写申诉理由'); return }
  appealBusy.value = true
  try {
    const j = await api('/appeals', 'POST', { attendance_id: d.my_attendance.id, reason })
    appealForm.value = { reason: '' }
    showMsg(j && j.duplicate ? '你已提交过该出勤结果的申诉，管理员复核后会通知你' : '申诉已提交，管理员复核后会通知你')
  } catch (e) { showMsg(friendlyErr(e)) } finally { appealBusy.value = false }
}
// ===== 阶段四 CEM-09：账号恢复（未登录可用，查询凭据持久化到 localStorage 'cb_recovery'） =====
function loadRecoveryMine() {
  try {
    let raw = sessionStorage.getItem('cb_recovery')
    if (!raw) { raw = localStorage.getItem('cb_recovery'); if (raw) { sessionStorage.setItem('cb_recovery', raw); localStorage.removeItem('cb_recovery') } }
    const o = raw ? JSON.parse(raw) : null
    if (!o || typeof o !== 'object' || o.id === undefined || o.id === null) return null
    return { id: o.id, query_token: o.query_token || '' }
  } catch (_) { return null }
}
function saveRecoveryMine(v) {
  try {
    if (v && v.id !== undefined && v.id !== null) sessionStorage.setItem('cb_recovery', JSON.stringify({ id: v.id, query_token: v.query_token || '' }))
    else { sessionStorage.removeItem('cb_recovery'); localStorage.removeItem('cb_recovery') }
  } catch (_) { /* localStorage 不可用时仅保留内存状态 */ }
}
function syncRecoveryQuery() {
  const saved = loadRecoveryMine()
  recoveryMine.value = saved
  if (saved) recoveryQueryForm.value = { id: String(saved.id), query_token: saved.query_token || '' }
}
async function submitRecovery() {
  if (recoveryBusy.value) return
  const f = recoveryForm.value
  const accountText = (f.account || '').trim()
  const reasonText = (f.reason || '').trim()
  if (!accountText) { showMsg('请填写账号'); return }
  if (!reasonText) { showMsg('请填写申请理由'); return }
  recoveryBusy.value = true
  try {
    const j = await api('/recovery', 'POST', {
      account: accountText,
      request_type: Number(f.request_type) === 2 ? 2 : 1,
      reason: reasonText,
      contact: (f.contact || '').trim(),
    })
    if (j && j.id !== undefined && j.id !== null) {
      // duplicate 时后端不重发查询凭据：本机同号旧凭据仍在时保留，避免被空值覆盖。
      const keepToken = j.duplicate && recoveryMine.value && String(recoveryMine.value.id) === String(j.id)
        ? recoveryMine.value.query_token : ''
      const saved = { id: j.id, query_token: j.query_token || keepToken || '' }
      recoveryMine.value = saved
      saveRecoveryMine(saved)
      recoveryQueryForm.value = { id: String(j.id), query_token: saved.query_token || '' }
      recoveryStatusData.value = null
      showMsg(j.duplicate ? '已有待处理的申请，已返回原申请编号；查询凭据不会重复发放' : '申请已提交，请保存申请编号与查询凭据')
    } else { showMsg('申请已提交') }
  } catch (e) { showMsg(friendlyErr(e)) } finally { recoveryBusy.value = false }
}
async function queryRecovery() {
  if (recoveryQueryBusy.value) return
  const id = String(recoveryQueryForm.value.id || '').trim()
  const tk = String(recoveryQueryForm.value.query_token || '').trim()
  if (!id) { showMsg('请填写申请编号'); return }
  if (!tk) { showMsg('请填写查询凭据'); return }
  recoveryQueryBusy.value = true
  try {
    recoveryStatusData.value = await api('/recovery/' + encodeURIComponent(id) + '?query_token=' + encodeURIComponent(tk))
    const saved = { id, query_token: tk }
    recoveryMine.value = saved
    saveRecoveryMine(saved)
  } catch (e) { recoveryStatusData.value = null; showMsg(friendlyErr(e)) } finally { recoveryQueryBusy.value = false }
}
async function useResetCredential() {
  if (resetBusy.value) return
  const credential = (resetForm.value.credential || '').trim()
  const newPassword = resetForm.value.new_password || ''
  const confirmPassword = resetForm.value.confirm_password || ''
  if (!credential) { showMsg('请填写重置凭据'); return }
  if (!newPassword) { showMsg('请填写新密码'); return }
  if (!confirmPassword) { resetConfirmError.value = '请再次输入密码'; return }
  if (confirmPassword !== newPassword) { resetConfirmError.value = '两次输入的密码不一致，请重新输入'; return }
  resetConfirmError.value = ''
  resetBusy.value = true
  try {
    await api('/recovery/reset', 'POST', { credential, new_password: newPassword })
    resetForm.value = { credential: '', new_password: '', confirm_password: '' }
    recoveryStatusData.value = null
    recoveryMine.value = null
    saveRecoveryMine(null)
    account.value = (recoveryForm.value.account || '').trim()
    password.value = ''
    token.value = ''; sessionStorage.removeItem('token'); localStorage.removeItem('token'); user.value = null; clearAccountState()
    view.value = 'hall'
    showMsg('密码已重置，请用新密码登录')
  } catch (e) { showMsg(friendlyErr(e)) } finally { resetBusy.value = false }
}
function backToLogin() { recoveryStatusData.value = null; view.value = user.value?.restricted ? 'restricted' : 'hall' }
// ===== 阶段四 CEM-09：治理工作台 =====



// 总览 + 各队列一起拉；单项失败兜底空，不挡其它分区。
















// DG-ADM-01（2026-11-20）：出勤名单只读展示与组织者本人核对（SDD §6.9）。
// 组织者字段以 organizer_id 为准，兼容 organizerId；名单行的 user_id 可能是数字或字符串。



// 出勤名单加载只被 toggleAdminAttendance 与提交成功后的刷新调用；
// seq 与当前展开的活动同时校验，快速切换/收起时的迟到响应一律丢弃。





// 会员状态变更的通知可能晚于 POST 发布；同一账号共用短时刷新窗口。
// 导航不终止共享未读数同步；切号、切 API 或下一次成功变更立即作废旧窗口。
let membershipNotifRefreshSeq = 0, membershipNotifTimers = [], notifRequestedPage = 1
function notificationContext() {
  return { token: token.value, owner: user.value?.id, base: apiBase.value }
}
function currentNotificationContext(c) {
  return !!c.token && c.owner != null && c.token === token.value
    && c.owner === user.value?.id && c.base === apiBase.value
}
function cancelMembershipNotifications() {
  membershipNotifRefreshSeq++
  membershipNotifTimers.forEach(clearTimeout)
  membershipNotifTimers = []
}
function refreshMembershipNotifications(c) {
  if (!currentMembershipContext(c)) return
  cancelMembershipNotifications()
  const refresh = { ...notificationContext(), id: membershipNotifRefreshSeq, deadline: Date.now() + 2400 }
  const read = () => {
    if (!currentNotificationContext(refresh) || refresh.id !== membershipNotifRefreshSeq
      || Date.now() > refresh.deadline) return
    void loadNotif(view.value === 'notif' ? notifRequestedPage : 1, refresh)
  }
  // 第一次立即读，随后有限追读覆盖已观测到的约 0.4–1.13 秒发布窗口。
  read()
  membershipNotifTimers = [300, 650, 1000, 1400, 1850].map(delay => setTimeout(read, delay))
}
watch([token, () => user.value?.id, apiBase], () => {
  cancelMembershipNotifications()
  ++notifReadSeq
  notifMoreBusy.value = false
  notifRequestedPage = 1
}, { flush: 'sync' })
async function loadNotif(targetPage = 1, refresh = null) {
  const requestedPage = Number(targetPage)
  if (!Number.isInteger(requestedPage) || requestedPage < 1) return
  const c = notificationContext()
  if (!currentNotificationContext(c)) return
  notifRequestedPage = requestedPage
  const seq = ++notifReadSeq
  const current = () => seq === notifReadSeq && currentNotificationContext(c)
    && (!refresh || refresh.id === membershipNotifRefreshSeq)
  const previousPage = notifPage.value
  notifMoreBusy.value = true
  notifFailedPage.value = null
  listEpoch.value.notif++
  try {
    const p = pageQuery(requestedPage)
    if (notifTypeParam()) p.set('type', notifTypeParam())
    const j = await api('/notifications?' + p.toString())
    if (!current()) return
    const items = rememberListPage('notifications', j, API_PAGE_SIZE).map(normalizeNotif)
    const size = j?.pageSize || j?.page_size || j?.size || API_PAGE_SIZE
    const total = (j && typeof j.total === 'number') ? j.total : items.length
    notifs.value = items
    notifTotal.value = total
    if (!notifType.value) notifAllTotal.value = total
    notifPage.value = pageOf(j, requestedPage)
    notifPageSize.value = size
    const u = j && (j.unread ?? j.unread_count)
    unread.value = typeof u === 'number' ? u : items.filter(n => !n.read_at).length
    notifHasMore.value = pagedHasMore(j, (notifPage.value - 1) * size + items.length)
    notifError.value = ''
    if (notifPage.value !== previousPage) {
      await nextTick()
      notifListRoot.value?.scrollIntoView({ block: 'start', behavior: reduceMotion() ? 'auto' : 'smooth' })
    }
  } catch (e) {
    if (current()) { notifError.value = friendlyErr(e); notifFailedPage.value = requestedPage }
  } finally {
    if (seq === notifReadSeq && currentNotificationContext(c)) notifMoreBusy.value = false
  }
}
async function readAll() {
  try { await api('/notifications/read-all', 'POST'); unread.value = 0; await loadNotif() } catch (e) { showMsg(friendlyErr(e)) }
}
// 通知可删除（2026-12-12）：单条/整组逐条 DELETE，批量只清已读；删除后重拉当前页
// 同步列表 total 与未读徽标，删空末页时回退一页。留言通知删除不影响活动留言本体。
async function reloadNotifAfterDelete() {
  const page = notifPage.value || 1
  await loadNotif(page)
  if (!notifs.value.length && notifTotal.value > 0 && page > 1) await loadNotif(page - 1)
}
async function deleteOneNotif(n) {
  if (!n || notifDeleteBusy.value) return
  notifDeleteBusy.value = true
  try {
    await api('/notifications/' + n.id, 'DELETE')
    await reloadNotifAfterDelete()
    showMsg('通知已删除')
  } catch (e) { showMsg(friendlyErr(e)) } finally { notifDeleteBusy.value = false }
}
function deleteNotifGroup(g) {
  if (!g || notifDeleteBusy.value) return
  const doDelete = async () => {
    notifDeleteBusy.value = true
    try {
      for (const n of g.items) await api('/notifications/' + n.id, 'DELETE')
      await reloadNotifAfterDelete()
      showMsg(g.count > 1 ? `已删除这组 ${g.count} 条通知` : '通知已删除')
    } catch (e) { showMsg(friendlyErr(e)); await reloadNotifAfterDelete() } finally { notifDeleteBusy.value = false }
  }
  if (g.count > 1) {
    const unreadInGroup = g.items.filter(n => !n.read_at).length
    showConfirmModal('删除这组通知',
      `这组共 ${g.count} 条通知${unreadInGroup ? `（含 ${unreadInGroup} 条未读）` : ''}，删除后不可恢复。留言通知删除不影响活动里的留言。`,
      { confirmLabel: '删除', cancelLabel: '取消', onConfirm: doDelete })
  } else {
    void doDelete()
  }
}
function clearReadNotifs() {
  if (notifDeleteBusy.value) return
  showConfirmModal('清空已读通知', '只清空已读通知，未读通知会保留。删除后不可恢复。', {
    confirmLabel: '清空已读', cancelLabel: '取消',
    onConfirm: async () => {
      notifDeleteBusy.value = true
      try {
        const j = await api('/notifications', 'DELETE')
        await loadNotif(1)
        showMsg(j && j.deleted ? `已清空 ${j.deleted} 条已读通知` : '没有已读通知可清空')
      } catch (e) { showMsg(friendlyErr(e)) } finally { notifDeleteBusy.value = false }
    },
  })
}
// 2026-11-15 规格：点击单条通知即标为已读（本地先行更新，失败回滚）。
// 通知页导流：成功切到「我的活动 · 候补」并定位后再标已读（不做接受/拒绝）。
// G19（2026-11-20）：补齐通知目标跳转链——定位到对应参与记录卡片并高亮；找不到时给出失效说明。
function notifInvitationActive(n) {
  return n.type === '邀请' && (n.invitation_status == null || n.invitation_status === 'PENDING')
    && inviteCountdownText(n) !== '已过期'
}
async function viewWaitingFromNotif(n) {
  if (!n || n.activity_id == null) {
    showMsg('暂未找到这条候补记录，可去「我的活动—候补」查看。')
    return
  }
  myTab.value = 'waiting'
  go('my', { load: false })
  const c = membershipContext(n.activity_id)
  const matches = p => String(p.activity_id) === String(n.activity_id) && !queueClosed(p)
    && (n.type === '邀请'
      ? p.status === 'INVITED' && p.invitation_id != null && inviteSecondsLeft(p.invitation_expires_at) !== null
        && (n.invitation_id == null || String(p.invitation_id) === String(n.invitation_id))
      : ['WAITING', 'INVITED'].includes(p.status))
  let ok = await loadMy()
  if (!currentMembershipContext(c)) return
  let target = mine.value.find(matches)
  // 目标可能在第101条以后；只在成功推进页码后继续，不用首批缺失宣告失效。
  while (ok && !target && myHasMore.value) {
    const before = myPage.value
    ok = await loadMoreMy()
    if (!currentMembershipContext(c)) return
    if (myPage.value <= before) { ok = false; break }
    target = mine.value.find(matches)
  }
  if (!currentMembershipContext(c)) return
  if (!ok) {
    notifInviteMissing.value = { activityId: n.activity_id, error: true, notification: n }
  } else if (target && (n.type !== '邀请' || notifInvitationActive(n))) {
    await nextTick()
    await myListPager.value?.reveal(p => String(p.id) === String(target.id))
    if (!currentMembershipContext(c) || view.value !== 'my' || myTab.value !== 'waiting') return
    highlightPartId.value = target.id
    await nextTick()
    if (!currentMembershipContext(c) || view.value !== 'my' || myTab.value !== 'waiting') return
    const el = document.querySelector('[data-part-id="' + target.id + '"]')
    if (!el) {
      highlightPartId.value = null
      notifInviteMissing.value = { activityId: n.activity_id, error: true, notification: n }
      return
    }
    el.focus({ preventScroll: true })
    el.scrollIntoView({ behavior: 'auto', block: 'center' })
    await readOne(n)
  } else {
    notifInviteMissing.value = { activityId: n.activity_id, error: false, notification: n }
  }
}
// G19：通知卡片「查看活动」入口——标读后直接打开对应活动详情。
function viewActivityFromNotif(n) {
  readOne(n)
  if (n && n.activity_id != null) openDetail(n.activity_id)
}
// 2026-11-17：详情页候补状态卡的就近入口（跳到「我的活动 · 候补」页签）。
function viewMyWaiting() { myTab.value = 'waiting'; go('my') }
async function readOne(n) {
  if (!n || n.read_at) return
  const prev = n.read_at, sessionToken = token.value
  n.read_at = new Date().toISOString()
  unread.value = Math.max(0, unread.value - 1)
  try {
    await api('/notifications/' + n.id + '/read', 'POST')
  } catch (e) {
    if (token.value !== sessionToken) return
    n.read_at = prev
    unread.value++
    showMsg(friendlyErr(e))
  }
}
// G04：取消仅限未结束/未取消，原因必填、最多 495 码点（服务端 detail 留「取消原因：」5 字）。
const cancelDrafts = new Map()
function canCancelActivity(d, at = nowTick.value) {
  if (!user.value || !d || !d.roster) return false
  const stage = d.activity_status || d.status
  return !['CANCELLED', 'ENDED'].includes(stage) && !(d.end_time && parseShanghai(d.end_time) <= at)
}
function cancelActivity(id) {
  if (actLocked('act-' + id) || cardActionLocked(id)) return
  const c = membershipContext(id)
  const d = detail.value && (detail.value.id === id || detail.value.activity_id === id) ? detail.value : null
  if (!canCancelActivity(d)) { showMsg('活动已结束或已取消，不能再取消'); return }
  const pending = (d.pending_invitations || []).length
  let text = `取消后将通知 ${d.formal ?? 0} 名正式成员与 ${d.waiting ?? 0} 名候补成员，参与记录转为已取消。`
  if (pending > 0) text += `另有 ${pending} 名成员的待确认邀请将随活动取消而作废，他们也会收到通知。`
  const input = { label: '取消原因（必填）', value: cancelDrafts.get(String(id)) || '', maxLength: 495, required: true }
  showConfirmModal('取消活动', text, {
    input, confirmLabel: '确认取消活动', cancelLabel: '返回',
    onClose: () => { if (c.token === token.value && c.owner === user.value?.id) cancelDrafts.set(String(id), input.value.trim()) },
    onConfirm: (reason) => doCancelActivity(id, reason, c),
  })
}
async function doCancelActivity(id, reason, c) {
  reason = String(reason || '').trim()
  if (!currentMembershipContext(c) || view.value !== 'detail'
      || String(detail.value?.activity_id || detail.value?.id) !== String(id)
      || !canCancelActivity(detail.value, calibratedNow()) || !reason || [...reason].length > 495) return
  const unlock = lockActionKeys(['act-' + id, 'member-' + id])
  if (!unlock) return
  cancelDrafts.set(String(id), reason)
  try {
    const j = await postRetryable('/activities/' + id + '/cancel', { reason, confirmed: true })
    if (!currentMembershipContext(c)) return
    cancelDrafts.delete(String(id))
    // 原地更新状态及名单，不用会导航的 openDetail，亦不让旧响应抢回页面。
    await refreshCurrentDetail(id)
    if (!currentMembershipContext(c)) return
    if (j?.alreadyCancelled) showMsg('活动已取消')
    else if (typeof j?.notified === 'number') showMsg(`活动已取消，已通知 ${j.notified} 人`)
    else showMsg('活动已取消，请以重新查询的状态为准')
    void loadHall()
  } catch (e) {
    if (!currentMembershipContext(c)) return
    await refreshCurrentDetail(id)
    if (!currentMembershipContext(c)) return
    // 保留原草稿和不确定请求键；只有用户再次明确确认才重试写入。
    showMsg((isUncertainErr(e) ? '结果暂不确定：' : '取消未完成：') + friendlyErr(e) + '；已重新查询状态并保留原因')
  } finally { unlock() }
}
async function focusPublishError() {
  await nextTick()
  document.querySelector('.publish-form [aria-invalid="true"]')?.focus()
}
// 任务 5（2026-11-21）：同名重发（以及同一处的标题星期提醒）改用站内确认框。
// onClose 在确认关闭时收到 true，取消/Esc/遮罩收到 false；Promise 只结算一次。
function askPublishWarnings(text, duplicate) {
  return new Promise(resolve => {
    showConfirmModal('发布确认', text, {
      confirmLabel: duplicate ? '确认再发一个' : '继续发布',
      cancelLabel: '取消',
      onConfirm: () => resolve(true),
      onClose: (confirmed) => resolve(confirmed === true),
    })
  })
}
async function publish() {
  if (publishBusy.value || view.value !== 'publish') return
  const c = membershipContext(null)
  publishBusy.value = true
  try {
    // 2026-11-20：发布前一次性按字段校验，错误写进字段槽（模板已绑定），全部通过才发请求。
    publishErrors.value = { title: '', category: '', location: '', capacity: '', description: '', conditions: '' }
    dtErrors.value = { deadline: '', start_time: '', end_time: '' }
    const title = String(form.value.title ?? '').trim()
    if (!title) publishErrors.value.title = '标题不能为空'
    if ([...title].length > 50) publishErrors.value.title = '标题不能超过 50 字'
    // 任务 10（2026-11-14）：类别必须显式选择（默认「请选择」），未选不发请求。
    if (!form.value.category) publishErrors.value.category = '请选择类别'
    const location = String(form.value.location ?? '').trim()
    if (!location) publishErrors.value.location = '地点不能为空'
    if ([...location].length > 100) publishErrors.value.location = '地点不能超过 100 字'
    const cap = form.value.capacity
    const capNum = typeof cap === 'number' ? cap : Number(cap)
    if (cap === '' || cap === null || cap === undefined || !Number.isInteger(capNum) || capNum < 1 || capNum > 100) {
      publishErrors.value.capacity = '人数上限需为 1-100 的整数'
    }
    if ([...String(form.value.description ?? '')].length > 2000) publishErrors.value.description = '介绍不能超过 2000 字'
    if ([...String(form.value.conditions ?? '')].length > 500) publishErrors.value.conditions = '参与条件不能超过 500 字'
    // 任务 12/2026-11-18 任务 11：三处时间逐栏校验，空值与格式错分开报，写进 dtErrors。
    const dtLabels = { deadline: '报名截止', start_time: '开始时间', end_time: '结束时间' }
    for (const k of ['deadline', 'start_time', 'end_time']) {
      const raw = String(form.value[k] ?? '').trim()
      if (!raw) { dtErrors.value[k] = `${dtLabels[k]}不能为空`; continue }
      if (!toApiDT(raw)) dtErrors.value[k] = `${dtLabels[k]}格式不对，请用「年-月-日 时:分」填写`
    }
    const deadline = toApiDT(form.value.deadline)
    const start = toApiDT(form.value.start_time)
    const end = toApiDT(form.value.end_time)
    // 三栏格式都合法时才校验先后顺序：现在 < 报名截止 ≤ 开始 < 结束
    //（parseShanghai 返回 UTC 毫秒，与 Date.now() 同口径，可直接比较）。
    if (!dtErrors.value.deadline && !dtErrors.value.start_time && !dtErrors.value.end_time) {
      const tDeadline = parseShanghai(deadline)
      const tStart = parseShanghai(start)
      const tEnd = parseShanghai(end)
      if (!(tDeadline > calibratedNow() && tDeadline <= tStart && tStart < tEnd)) {
        dtErrors.value.start_time = '时间需满足：现在 < 报名截止 ≤ 开始 < 结束'
      }
    }
    if (Object.values(publishErrors.value).some(Boolean) || Object.values(dtErrors.value).some(Boolean)) {
      msg.value = '请按字段旁的提示修改后再发布'
      await focusPublishError()
      return
    }
    // 任务 22：标题星期与开始星期不符，非阻塞确认（点取消可回去改）。
    // 任务 23：同名标题非阻塞提醒（不拦截入库，点取消可回去改）。
    // 任务 5（2026-11-21）：同一处 warns 改走站内确认框，不再调用原生 confirm。
    const warns = []
    if (titleWeekdayHint.value) warns.push(titleWeekdayHint.value)
    const duplicateTitle = !!(form.value.title.trim() && hall.value.some(a => a.title === form.value.title.trim()))
    if (duplicateTitle) warns.push(`已有同名活动「${form.value.title.trim()}」，确认要再发一个吗？第二场请在标题注明场次`)
    if (warns.length && !(await askPublishWarnings(warns.join('\n'), duplicateTitle))) return
    // 2026-11-17：封面只在明确选了图库/上传时带 cover_url；默认轮换不带该键。
    const j = await api('/activities', 'POST', {
      ...form.value, deadline, start_time: start, end_time: end,
      cover_url: selectedCover.value || undefined,
    })
    if (!currentMembershipContext(c)) return
    showMsg('发布成功' + (j?.id ? '，活动编号 ' + j.id : '') + '，记得给自己报名占一个名额（组织者报名计入正式名额）。想报名的同学可通过详情页留言联系你（仅你可见）')
    // 任务 23：发完清空表单（恢复空态，类别回默认值「请选择」）。
    form.value = { title: '', category: '', location: '', capacity: 4, deadline: '', start_time: '', end_time: '', description: '', conditions: '' }
    // 任务 16（2026-11-19）：时间栏就地报错一并清空。
    dtErrors.value = { deadline: '', start_time: '', end_time: '' }
    publishErrors.value = { title: '', category: '', location: '', capacity: '', description: '', conditions: '' }
    // 封面状态一并回默认，避免下一次发布沿用上一张图。
    coverChoice.value = 'default'; coverGallery.value = ''; coverUploaded.value = ''; coverUploadError.value = ''
    view.value = 'hall'; loadHall()
    // 任务 8（2026-11-13）：从页面底部提交后切回大厅，渲染完成后回到页顶，发布成功横幅才可见。
    await nextTick()
    window.scrollTo(0, 0)
  } catch (e) {
    if (!currentMembershipContext(c)) return
    const errors = e.data?.fieldErrors
    if (errors && typeof errors === 'object') {
      for (const key of Object.keys(publishErrors.value)) if (typeof errors[key] === 'string') publishErrors.value[key] = errors[key]
      for (const key of Object.keys(dtErrors.value)) if (typeof errors[key] === 'string') dtErrors.value[key] = errors[key]
    }
    msg.value = friendlyErr(e)
    await focusPublishError()
  } finally { publishBusy.value = false }
}
// 任务 2：改时间入口（组织者视角，仅报名截止前）。预填当前时间（显示格式）。
function openReschedule(d) {
  if (d.status !== 'OPEN' || deadlinePassed(d, calibratedNow())) return
  activityEditId.value = null
  rescheduleForm.value = {
    deadline: parseDTInput(d.deadline) || '',
    start_time: parseDTInput(d.start_time) || '',
    end_time: parseDTInput(d.end_time) || '',
    // G24：草稿归属当前活动（列表项可能是参与记录，优先取 activity_id）。
    activityId: d.activity_id || d.id,
  }
  rescheduleErrors.value = { deadline: '', start_time: '', end_time: '' }
  rescheduleOpen.value = true
}
function openActivityEditor(d) {
  if (d.status !== 'OPEN' || deadlinePassed(d, calibratedNow())) return
  rescheduleOpen.value = false
  activityEditId.value = d.activity_id || d.id
}
async function saveActivityEdit(id, payload) {
  if (view.value !== 'detail' || String(detail.value?.activity_id || detail.value?.id) !== String(id)
    || String(activityEditId.value || rescheduleForm.value.activityId) !== String(id)) throw new Error('编辑草稿已失效，请重新打开')
  if (detail.value.status !== 'OPEN' || deadlinePassed(detail.value, calibratedNow())) throw new Error('已过可编辑阶段，请刷新活动状态')
  return postRetryable('/activities/' + id + '/edit', payload)
}
async function onActivityEdited(result) {
  const id = result.activity_id || result.id, c = membershipContext(id)
  activityEditId.value = null; rescheduleOpen.value = false
  await refreshCurrentDetail(id)
  if (!currentMembershipContext(c)) return
  // G02：按 edit 回执给结果提示（扩容/受影响人数），无回执字段时用通用文案。
  if (result && result.capacity_increased) showMsg(`活动已修改，容量已扩大，已通知 ${result.affected_count ?? 0} 人，请以重新查询的详情为准`)
  else if (result && typeof result.affected_count === 'number' && result.affected_count > 0) showMsg(`活动已修改，已通知 ${result.affected_count} 人，请以重新查询的详情为准`)
  else showMsg('活动已修改，请以重新查询的详情为准')
  loadHall()
}
// 任务 9：站内留言——详情页给组织者留言（报名前后均可，仅组织者可见）。
async function sendMessage(id) {
  const content = messageDraft.value.trim()
  if (!content) { msg.value = '留言内容不能为空'; return }
  try {
    await api('/activities/' + id + '/messages', 'POST', { content })
    messageDraft.value = ''
    // 任务 17（2026-11-10）：发完刷新详情（新留言进「我发过的留言」区），
    // 再置提示（openDetail 会清空 msg，须在它之后设置）。
    try { await openDetail(id) } catch (_) {}
    showMsg('留言已发送，组织者会看到')
  } catch (e) { msg.value = friendlyErr(e) }
}
// 任务 9：组织者在名单视图回一条留言（每条留言只能回一条，后端校验）。
async function replyMessage(activityId, mid) {
  const content = (replyDrafts.value[mid] || '').trim()
  if (!content) { msg.value = '回复内容不能为空'; return }
  try {
    await api(`/activities/${activityId}/messages/${mid}/reply`, 'POST', { content })
    showMsg('回复已发送，留言人会收到通知')
    if (view.value === 'roster') {
      await openRoster(activityId)
    } else if (view.value === 'detail' && detail.value) {
      try { await openDetail(activityId) } catch (_) {}
    }
  } catch (e) { msg.value = friendlyErr(e) }
}
// 任务 10：改密码（POST /api/me/password；成功后当前 token 即刻失效，须重新登录）。
async function changePassword() {
  if (pwBusy.value) return
  if (!pwForm.value.confirmPw) { pwConfirmError.value = '请再次输入密码'; return }
  if (pwForm.value.confirmPw !== pwForm.value.newPw) { pwConfirmError.value = '两次输入的密码不一致，请重新输入'; return }
  pwConfirmError.value = ''
  pwBusy.value = true
  try {
    await api('/me/password', 'POST', { old_password: pwForm.value.oldPw, new_password: pwForm.value.newPw })
    pwForm.value = { oldPw: '', newPw: '', confirmPw: '' }
    msg.value = '密码已修改，请重新登录'
    // 任务 9：改密成功后清空密码框，再清 token。
    password.value = ''
    token.value = ''; sessionStorage.removeItem('token'); localStorage.removeItem('token'); user.value = null
    clearAccountState(); view.value = 'hall'
  } catch (e) { msg.value = friendlyErr(e) } finally { pwBusy.value = false }
}
async function resetDemo() { if (!await modalConfirm('确认恢复演示数据吗？当前业务数据会被清空。')) return; await api('/demo/reset', 'POST'); msg.value = '演示数据已恢复'; loadHall() }
function restoreOrdinarySession(identity) {
  clearAccountState()
  user.value = identity
  view.value = 'hall'
  loadHall(); loadNotif()
}
function go(v, { load = true } = {}) {
  picker.value = null
  closeHallFilters(false)
  if (user.value?.restricted && !['restricted', 'recovery'].includes(v)) v = 'restricted'
  // 离开详情清直达参数；受限/恢复页保留参数，显示尝试打开的活动链接。
  if (!['detail', 'restricted', 'recovery'].includes(v)) syncActivityUrl(null)
  if (v === 'recovery') recoveryStep.value = 'nav'
  navigationSeq++
  queueRefreshAt = calibratedNow()
  membershipNotice.value = null
  // G24：导航离开（含详情尚在加载时）立即废弃在途详情响应。
  detailSeq++
  // 2026-11-21：抽屉内点导航后收起并把焦点交还菜单按钮，避免焦点留在不可见抽屉里。
  if (menuOpen.value) closeDrawer(); else menuOpen.value = false
  // 任务 14：切页清除提示条（报名提示 5 秒自动消失，退出提示 5 秒；换页即清，行为与登录横幅一致）。
  msgSeq++; msg.value = ''; withdrawNotice.value = null
  acceptSuccess.value = null
  highlightPartId.value = null
  notifInviteMissing.value = null
  // G24：离开详情（切页）时无条件关闭编辑面板并清空草稿（含绑定活动 id）。
  activityEditId.value = null
  detailRefreshing.value = false
  rescheduleOpen.value = false
  rescheduleForm.value = { deadline: '', start_time: '', end_time: '', activityId: null }
  view.value = v
  // 任务 8（2026-11-13）：切页回到页顶，与 openDetail 已有行为一致。
  nextTick(() => window.scrollTo(0, 0))
  if (!load) return
  if (v === 'my') { loadMy(); loadOrganized() }
  if (v === 'credit') { loadCredit(); loadMyGovernance() }
  if (v === 'notif') loadNotif()
  if (v === 'admin') loadAdmin()
  if (v === 'recovery') syncRecoveryQuery()
  if (v === 'hall') {
    // 任务 13（2026-11-14）：返回大厅时重置筛选项，避免从详情页回来仍停在旧筛选上。
    q.value = ''; category.value = ''; timeSlot.value = ''; dateFilter.value = ''; datePick.value = ''; campus.value = ''
    loadHall()
  }
}
// G01：离页与账号/会话切换同步废弃读写世代，包含不经 go() 的详情/登录导航。
watch(view, (next, previous) => {
  if (previous === 'profile' && next !== 'profile') invalidateProfile()
  if (next !== 'hall') closeHallFilters(false)
}, { flush: 'sync' })
watch([() => user.value?.id, token], () => { invalidateProfile(); closeHallFilters(false) }, { flush: 'sync' })
watch(token, () => { clearIdentity(apiBase.value); sessionSynced.value = false; sessionSyncFailed.value = false }, { flush: 'sync' })
watch(hallFiltersOpen, (open) => {
  syncBodyScrollLock()
  if (!open) { restoreHallFiltersBackground(); return }
  nextTick(() => {
    if (!hallFiltersOpen.value) return
    isolateHallFiltersBackground()
    // 实时筛选可能新挂载空状态/加载提示，打开期间也隔离这些背景节点。
    hallFiltersObserver = new MutationObserver(() => {
      if (hallFiltersOpen.value) isolateHallFiltersBackground()
    })
    hallFiltersObserver.observe(hallFiltersPanel.value.parentElement, { childList: true })
    hallFiltersObserver.observe(hallFiltersPanel.value.closest('main'), { childList: true })
    focusHallFilters()
  })
})
// 2026-11-17：移动抽屉打开时锁定 body 滚动、挂 dialog 语义并把焦点移入首项；关闭时还原。
watch(menuOpen, (open) => {
  syncBodyScrollLock()
  if (open && isMobileDrawer()) {
    const nav = mobileNav.value
    if (nav) { nav.setAttribute('role', 'dialog'); nav.setAttribute('aria-modal', 'true') }
    nextTick(() => {
      const el = mobileNav.value
      const first = el && el.querySelector('button')
      // 面板此时仍在视口外；默认 focus 会横滚 overflow:hidden 的 body，
      // 随滑入逐帧回弹。首项可见性由抽屉自身负责，不滚动背景。
      if (first) { el.scrollTop = 0; focusDrawerItem(first) }
    })
  } else {
    const nav = mobileNav.value
    if (nav) { nav.removeAttribute('role'); nav.removeAttribute('aria-modal') }
  }
})
watch(picker, syncBodyScrollLock)
// 2026-11-17：登录/注册页原本走顶部提示条的结果型反馈，统一改走居中浮层。
// 成功消息已有专用呈现，不能因退出时 user 变空而被转为过期失败浮层。
watch([msg, view, user], () => {
  if (sessionExpiredNotice.value && !token.value) {
    if (msg.value) msg.value = sessionExpiredNotice.value
    return
  }
  if (!msg.value) return
  if (isAuthSuccessMsg(msg.value)) return
  if (!isAuthViewNow()) return
  // 批次 C / 任务 17：继续放行登录失败横幅，其余认证结果仍走原浮层。
  if (view.value !== 'register' && loginHint.value && msg.value.startsWith('登录失败：')) return
  if (authModal.value.visible) return
  const text = msg.value
  const title = view.value === 'register'
    ? '注册失败'
    : (/密码已修改|密码已重置/.test(text) ? '提示'
      : (/账号或密码错误/.test(text) ? '登录失败' : '提示'))
  msg.value = ''
  showAuthModal(title, text, null)
})
// 任务 18：每秒检查一次递补邀请是否过期；过期后自动刷新为已过期/已顺延态，
// 不再显示可点的接受/拒绝按钮（每活动只触发一次，避免每秒重复拉取）。
watch(nowTick, () => {
  if (user.value?.restricted) return
  // G14：仅在相关页可见且无写入时原地刷新候补快照，不把本地时钟当终态写回。
  if (user.value && !document.hidden && nowTick.value - queueRefreshAt >= 15000
    && !signupLocked.value && !actionBusy.value.size && !authModal.value.visible) {
    queueRefreshAt = nowTick.value
    if (view.value === 'detail' && ['WAITING', 'INVITED'].includes(detail.value?.my_status) && !detailRefreshing.value) {
      void refreshCurrentDetail(detail.value.activity_id || detail.value.id)
    } else if (view.value === 'my' && myTab.value === 'waiting' && !myMoreBusy.value) {
      void refreshLoadedMy()
    }
  }
  const expired = mine.value.filter(p => p.status === 'INVITED' && p.invitation_expires_at
    && parseShanghai(p.invitation_expires_at) <= nowTick.value
    && !expiredRefreshed.value.has(p.activity_id))
  if (expired.length) {
    expired.forEach(p => expiredRefreshed.value.add(p.activity_id))
    loadMy()
    // sweep 每 10 秒跑一次，12 秒后再拉一次，把已顺延的 EXPIRED 状态也刷回来。
    setTimeout(() => loadMy(), 12000)
  }
  // 详情页的邀请过期才刷新详情（2026-11-10：openDetail 会切到详情页，不在详情页时别把用户拽过去）。
  if (view.value === 'detail' && detail.value && detail.value.invitation_id && detail.value.invitation_expires_at
    && parseShanghai(detail.value.invitation_expires_at) <= nowTick.value
    && !expiredRefreshed.value.has('detail-' + (detail.value.activity_id || detail.value.id))) {
    expiredRefreshed.value.add('detail-' + (detail.value.activity_id || detail.value.id))
    openDetail(detail.value.activity_id || detail.value.id).catch(() => {})
  }
  // 阶段二 CEM-08 / ST-11-08：组织者视角签到码在窗内自动读取与到期重拉。
  // 详情仍打开、活动处于 OPEN/READY/RUNNING 且当前在窗内时：无码则读码（10 秒节流），
  // 有码且剩余秒数归零则重拉；窗口外不读码。
  if (view.value === 'detail' && detail.value && detail.value.roster && !checkinFetching.value
    && checkinWindowOpenFor(detail.value, nowTick.value)) {
    const detailId = detail.value.activity_id || detail.value.id
    if (checkinCode.value) {
      if ((typeof checkinCode.value.seconds_left === 'number' || checkinCode.value.window_end)
        && checkinSecondsLeft.value <= 0) loadCheckinCode(detailId)
    } else if (nowTick.value - checkinAutoLoadAt.value > 10000) {
      checkinAutoLoadAt.value = nowTick.value
      loadCheckinCode(detailId)
    }
  }
})
onMounted(async () => {
  window.addEventListener('online', onNetworkOnline)
  window.addEventListener('offline', onNetworkOffline)
  window.addEventListener('focus', checkVisibleSession)
  document.addEventListener('visibilitychange', checkVisibleSession)
  document.addEventListener('pointerdown', onSessionActivity, { passive: true })
  document.addEventListener('keydown', onSessionActivity)
  sessionTimer = setInterval(pollActiveSession, 30000)
  if (token.value) restoreCachedHall()
  // 2026-11-17：Esc 关闭浮层/抽屉，抽屉打开时 Tab 焦点圈定在抽屉内。
  document.addEventListener('keydown', onDocKeydown)
  document.addEventListener('click', onNotifTypeOutsideClick, true)
  // 2026-11-21：旋到桌面宽度时收起抽屉，避免 aria-modal 残留在已隐藏的导航上。
  if (window.matchMedia) {
    drawerMq = window.matchMedia('(min-width: 641px)')
    drawerMq.addEventListener('change', onDrawerBreakpointChange)
  }
  // 任务 8/18：每秒刷新时钟，驱动倒计时显示。
  tickTimer = setInterval(() => { nowTick.value = calibratedNow() }, 1000)
  // 任务 9：刷新后保持深色偏好（localStorage 'theme'）。
  applyTheme()
  void api('/auth/policy').then(policy => { passwordPolicy.value = policy }).catch(() => {})
  // 任务 4：地址带 ?demo=1 时开启演示模式（页脚恢复入口出现），写入 localStorage。
  if (new URLSearchParams(location.search).get('demo') === '1') {
    demoMode.value = true; localStorage.setItem('demoMode', '1')
  }
  // 未登录只见登录页，不拉大厅数据；带 token 才恢复登录并拉大厅（2026-11-10）。
  const deepLinkId = activityIdFromUrl()
  if (token.value) {
    // 任务 3：刷新页面带 token 恢复登录时，未读数也要立即是当前账号的，
    // 不能等到手动点「通知」才刷。
    await syncSession()
    // 直达链接：普通账号自动进详情；受限账号 syncSession 已带回受限页，不打开详情。
    if (deepLinkId != null && user.value && !user.value.restricted) await openDetail(deepLinkId)
  } else {
    // 未登录带直达链接：登录后回详情（受限账号登录后进受限页）。
    if (deepLinkId != null) authReturn.value = { view: 'detail', id: deepLinkId }
    // 任务 2：未登录时只拉公开大厅数据，供登录页底部摘要显示。
    loadLoginHall()
  }
})
onUnmounted(() => {
  cancelMembershipNotifications()
  ++notifReadSeq
  ++loginHallReadSeq
  if (loginPreviewSearchTimer) clearTimeout(loginPreviewSearchTimer)
  if (hallFiltersOpen.value) {
    hallFiltersOpen.value = false
    restoreHallFiltersBackground()
    syncBodyScrollLock()
  }
  clearCapRingCache()
  window.removeEventListener('online', onNetworkOnline)
  window.removeEventListener('offline', onNetworkOffline)
  window.removeEventListener('focus', checkVisibleSession)
  document.removeEventListener('visibilitychange', checkVisibleSession)
  document.removeEventListener('pointerdown', onSessionActivity)
  document.removeEventListener('keydown', onSessionActivity)
  if (sessionTimer) clearInterval(sessionTimer)
  if (tickTimer) clearInterval(tickTimer)
  if (drawerMq) drawerMq.removeEventListener('change', onDrawerBreakpointChange)
  document.removeEventListener('keydown', onDocKeydown)
  document.removeEventListener('click', onNotifTypeOutsideClick, true)
})

const {
  NOTIF_TYPE_GROUPS, notifTypeLabel, inviteCountdownText, notifCdClass, notifTypeText, normalizeNotif,
  notifGroupType, notifHasRank, groupedNotifs, groupHasUnread, visibleGroups, notifPageCount,
  notifPageSummary, toggleGroup,
} = useNotificationPresentation({
  nowTick, parseShanghai, notifs, notifFilter, notifType, notifPageSize, notifTotal, notifAllTotal,
  expandedGroups,
})

providePageContext('LoginPage', {
  account, activityCategories, api, apiBase, campusLabel, coverImg, darkMode, deadlinePassed, filterLoginPreview, fmtWeekdayHM,
  go, goAuth, hallOrder, hallStaleEnded, heroCanvas, isCapacitor, isFull, isSystemImage, listEpoch, listPageInfo, login,
  loginBusy, loginErrors, loginHall, loginPreviewQuery, loginPreviewCategory, loginPreviewPath, loginPreviewEmptyText, loginPreviewItems,
  password, quick, quickAccount, resetLoginPreviewScroll, saveApiBase, showPwdLogin, token,
  user, view,
})
providePageContext('RegisterPage', {
  account, goAuth, nickname, onConfirmInput, onRegBlur, onRegInput, password, passwordConfirm,
  passwordPolicy, passwordPolicyText, pwdRuleDigit, pwdRuleLen, pwdRuleLetter, regConfirmError, regErrors,
  regFormError, regPwdError, regPwdServerError, registerBusy, showPwdReg, submitRegister, user, view,
})
providePageContext('RecoveryPage', {
  backToLogin, fmtWeek, onResetConfirmInput, passwordPolicyText, queryRecovery, recoveryBusy, recoveryForm,
  recoveryMine, recoveryQueryBusy, recoveryQueryForm, recoveryStateText, recoveryStatusData, recoveryStep,
  resetBusy, resetConfirmError, resetForm, submitRecovery, useResetCredential, user, view,
})
providePageContext('HallPage', {
  API_PAGE_SIZE, activityCategories, browseAllStudyGroups, browseCategory, campus, campusLabel,
  cardButtonText, catStyle, category, clearSearch, closeHallFilters, coverImg, darkMode, dateFilter,
  datePick, deadlineBadgeText, deadlineCountdown, deadlineGapText, deadlineHumanPoint, deadlineIsToday,
  deadlineIsTomorrow, dismissFirstHallGuide, drawCapRings, emptyHint, endedHallTitleSummary, filteredHall,
  firstHallGuideVisible, fmtHM, fmtWeek, goPublishWithQuery, hallActiveCards, hallCached,
  hallCardSignupState, hallEndedCards, hallFilterActiveCount, hallFiltersBtn, hallFiltersOpen,
  hallFiltersPanel, hallHasMore, hallLoading, hallMoreBusy, hallMoreError, hallPage, hallSearchBusy,
  hallSearchIncomplete, hallSearchPlaceholder, hallSummary, heroCanvas, isFull, isNewToday, isSystemImage,
  listEpoch, listPageInfo, loadError, loadHall, loadMoreHall, membershipNotice, nightHint,
  onDateFilterChange, onlyHasSeats, openDetail, openHallFilters, q, refreshMembership, requestSignup,
  resetHallFilters, retryHall, retryMoreHall, searchNoResult, searchSuggestion, selectHallCategory,
  signupLocked, spot, startsTodayUpcoming, statusLabel, timeSlot, token, user, view,
})
providePageContext('ActivityDetailPage', {
  COVER_GALLERY, accept, acceptSuccess, actLocked, activityEditId, activityStarted, api, appealBusy,
  appealForm, attResultLabel, attendanceList, calibratedNow, canCancelActivity, cancelActivity,
  cardActionLocked, changeDetailRosterPage, checkinCode, checkinSecondsLeft, chooseEditGalleryCover,
  complaintBusy, complaintForm, complaintTarget, coverImg, deadlineCountdown, deadlineGapText,
  deadlineHumanPoint, deadlinePassed, deadlineUrgency, detail, detailActionState, detailEndsLate, detailFrom,
  detailReadError, detailRefreshing, detailRosterState, displayCover, doCheckin, durationText, editCoverBusy,
  editCoverChoice, editCoverError, editCoverGallery, editCoverUploading, editSelectedCover, evalBusy,
  evalForm, expiredStatusText, fmtWeek, go, goSignedFromAccept, hasRealConditions, invitationLocked,
  inviteRemainText, inviteSecondsLeft, isFull, isQueuedWithdrawDetail, isSystemImage, joinsQueue,
  loadDetailRoster, loadMyMessages, loadPartHistory, membershipNotice, messageDraft, myMessages,
  myMessagesError, onActivityEdited, onEditCoverFile, openActivityEditor, openReschedule, partEventDetail,
  partEventTitle, partEventTransition, partHistory, participationLocked, refreshCurrentDetail,
  refreshDetailRoster, remainingSeats, removeMember, replyDrafts, replyMessage, reportOpen, requestReject,
  requestSignup, requestWithdraw, rescheduleForm, rescheduleOpen, resignupBusy, retrySignup,
  saveActivityEdit, saveAttendance, saveEditCover, savingAttendanceId, scarceSeats, sendMessage, signupBusy,
  signupError, signupLocked, signupPending, signupTerminalText, statusLabel, submitAttendanceAppeal,
  submitComplaint, submitEvaluation, togglePartHistory, token, user, view, viewMyWaiting,
})
providePageContext('MyActivitiesPage', {
  accept, acceptSuccess, api, apiBase, appealStateText, canLeaveParticipation, complaintStateText, credit,
  creditEntries, creditResultText, deadlineGapText, fmtHM, fmtWeek, go, goSignedFromAccept, highlightPartId,
  invitationLocked, inviteSecondsLeft, isFull, listEpoch, listPageInfo, loadMoreMy, loadMoreOrganized,
  loadMy, loadMyHistory, loadOrganized, membershipNotice, myAppeals, myComplaints, myEmptyText, myError,
  myFiltered, myHasMore, myHistoryFor, myListPager, myMoreBusy, myPage, myRetryAppend, myStatusText, myTab,
  myWaitingGroups, notifInviteMissing, openDetail, openRoster, orgError, orgHasMore, orgMoreBusy, orgPage,
  orgRetryAppend, organized, partEventDetail, partEventTitle, partEventTransition, participationLocked,
  queueClosed, rankOf, refreshMembership, reject, requestWithdraw, resignup, resignupBusy, showResignup,
  statusLabel, toggleMyHistory, token, user, view, viewWaitingFromNotif,
})
providePageContext('ProfilePage', {
  openProfile, profileBusy, profileError, profileErrors, profileForm, profileLoaded, profileLoading,
  saveProfile, user, view,
})
providePageContext('PasswordPage', {
  changePassword, onPwConfirmInput, passwordPolicyText, pwBusy, pwConfirmError, pwForm, user, view,
})
providePageContext('OrganizerRosterPage', {
  cardActionLocked, changeStandaloneRosterPage, fmtWeek, go, loadStandaloneRoster, refreshStandaloneRoster,
  removeMember, replyDrafts, replyMessage, rosterActivity, rosterError, rosterLoading, rosterState,
  statusLabel, user, view,
})
providePageContext('NotificationsPage', {
  NOTIF_TYPE_GROUPS, clearReadNotifs, closeNotifTypeMenu, deleteNotifGroup, deleteOneNotif, expandedGroups,
  fmtWeek, fmtWeekSeconds, groupHasUnread,
  groupedNotifs, inviteCountdownText, loadNotif, notifCdClass, notifDeleteBusy, notifError, notifFailedPage,
  notifFilter,
  notifGroupType, notifHasMore, notifHasRank, notifInvitationActive, notifListRoot, notifMoreBusy, notifPage,
  notifPageCount, notifPageSummary, notifTotal, notifType, notifTypeBtn, notifTypeLabel, notifTypeMenuOpen,
  notifTypeMenuPlacement, notifTypeMenuRoot, notifTypeText, notifs, onNotifTypeFocusOut, readAll, readOne,
  setNotifType, toggleGroup, toggleNotifTypeMenu, unread, user, view, viewActivityFromNotif,
  viewWaitingFromNotif, visibleGroups,
})
providePageContext('GovernancePage', {
  adminActionText, adminAppointForm, adminAttCheckinAt, adminAttError, adminAttLoading, adminAttOpenId,
  adminAttResultText, adminAttRows, adminAttSeq, adminBanForm, adminBanImpact, adminBanImpactBusy,
  adminBanTarget, adminBusyKey, adminCollapsed, adminData, adminExtForm, adminExtKey, adminLoading,
  adminResetCred, adminSectionSummary, adminSections, adminUserQuery, adminUserStatusFilter,
  adminUserBannedFilter, adminUserIsAdminFilter, adminActivitiesPath, adminActivityStatusFilter,
  adminActivityDelistedFilter, adminUserDetail, adminUserDetailLoading, adminUserDetailError, adminUsersPath,
  api, appointAdmin, banUser, closeAdminUserDetail, delistActivity, fmtWeek, handleComplaint,
  handleCreditReview, impactTitles, isAdminOrganizerRow, jumpToAdminSection, listPageInfo,
  loadAdminActivities, loadAdminAttendance, loadAdminUsers, openAdminUserDetail, openBanImpact,
  recoveryTypeText, relistActivity, retryDecision, reviewAppeal, reviewRecovery, revokeAdmin,
  submitDeadlineExtension, submitOrganizerAttendance, toggleAdminAttendance, toggleAdminSection,
  toggleDeadlineExt, token, unbanUser, user, view,
})
providePageContext('PublishPage', {
  COVER_GALLERY, chooseGalleryCover, coverChoice, coverGallery, coverUploadError, coverUploading,
  displayCover, dtErrors, fmtWeek, form, isSystemImage, onDTBlur, onDTInput, onPublishCoverFile, openPicker,
  publish, publishBusy, publishErrors, selectedCover, titleWeekdayHint, todayStr, tomorrowStr, user, view,
})
</script>
