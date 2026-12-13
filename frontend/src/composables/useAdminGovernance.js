import { ref, computed, watch, nextTick, toRef } from 'vue'

export function useAdminGovernance({ user, token, api, rememberListPage, pagedItems, showMsg, friendlyErr, modalConfirm, modalPrompt }) {
  const adminData = ref(emptyAdminData())
  const adminLoading = ref(false), adminBusyKey = ref('')
  const adminResetCred = ref(null)            // {reqId, account, credential, expires_at}：仅显示一次
  const adminUserQuery = ref('')
  // DEF-023：管理端用户筛选（status/banned/is_admin）与活动筛选（status/delisted），
  // 以及 GET /admin/users/{id} 用户详情（user/organized/participations/restrictions 四段）。
  const adminUserStatusFilter = ref('')
  const adminUserBannedFilter = ref('')
  const adminUserIsAdminFilter = ref('')
  const adminActivitiesPath = ref('/admin/activities')
  const adminActivityStatusFilter = ref('')
  const adminActivityDelistedFilter = ref('')
  const adminUserDetail = ref(null)
  const adminUserDetailLoading = ref(false)
  const adminUserDetailError = ref('')
  const adminBanTarget = ref(null), adminBanImpact = ref(null), adminBanImpactBusy = ref(false)
  const adminBanForm = ref({ days: 7, reason: '', future_formal: 'REMOVE', organized: 'CANCEL' })
  const adminAppointForm = ref({ user_id: '', note: '' })
  // DG-ADM-01（2026-11-20）：活动治理里的出勤名单展开与组织者本人出勤核对。
  const adminAttOpenId = ref(null), adminAttRows = ref([])
  const adminAttLoading = ref(false), adminAttError = ref('')
  let adminAttSeq = 0                    // 快速切换活动时丢弃旧请求的响应
  function emptyAdminData() {
    return { overview: null, complaints: [], appeals: [], recovery: [], creditReviews: [], users: [], bans: [], activities: [], admins: [], actions: [] }
  }
  const adminUsersPath = ref('/admin/users?q=')
  const adminSections = [
    { id: 'admin-overview', label: '总览' },
    { id: 'admin-complaints', label: '举报队列', itemsField: 'complaints', countField: 'complaints_pending', overdueField: 'complaints_overdue' },
    { id: 'admin-appeals', label: '申诉队列', itemsField: 'appeals', countField: 'appeals_pending', overdueField: 'appeals_overdue' },
    { id: 'admin-recovery', label: '恢复申请', itemsField: 'recovery', countField: 'recovery_pending', overdueField: 'recovery_overdue' },
    { id: 'admin-credit-reviews', label: '信用审查', itemsField: 'creditReviews', countField: 'credit_reviews_pending', overdueField: 'credit_reviews_overdue' },
    { id: 'admin-bans-section', label: '封禁管理', itemsField: 'users', countField: 'bans_active', overdueField: 'bans_review_overdue' },
    { id: 'admin-activities-section', label: '活动治理', itemsField: 'activities' },
    { id: 'admin-admins-section', label: '管理员', itemsField: 'admins' },
    { id: 'admin-actions', label: '治理审计', itemsField: 'actions' },
  ]
  const adminSectionSummary = computed(() => Object.fromEntries(adminSections.slice(1).map(section => [section.id, {
    count: section.countField ? (adminData.value.overview?.[section.countField] ?? 0) : adminData.value[section.itemsField].length,
    overdue: adminData.value.overview?.[section.overdueField] ?? 0,
  }])))
  const adminCollapsed = ref(new Map())
  // 首次完整加载后只初始化未手动操作的项；标记阻止后续刷新覆盖折叠状态，切换会话才重置。
  const adminDefaultsInitialized = ref(false)
  watch(token, () => { adminCollapsed.value = new Map(); adminDefaultsInitialized.value = false })
  function initializeAdminSections() {
    if (adminDefaultsInitialized.value) return
    const collapsed = new Map(adminCollapsed.value)
    for (const section of adminSections) {
      if (!section.itemsField || collapsed.has(section.id)) continue
      collapsed.set(section.id, !adminData.value[section.itemsField].length
        && (section.id !== 'admin-bans-section' || !adminData.value.bans.length))
    }
    adminCollapsed.value = collapsed
    adminDefaultsInitialized.value = true
  }
  function toggleAdminSection(id) {
    if (id === 'admin-overview') return
    const collapsed = new Map(adminCollapsed.value)
    collapsed.set(id, !collapsed.get(id))
    adminCollapsed.value = collapsed
  }
  async function jumpToAdminSection(id) {
    if (!adminSections.some(section => section.id === id)) return
    const collapsed = new Map(adminCollapsed.value)
    collapsed.set(id, false)
    adminCollapsed.value = collapsed
    await nextTick()
    const target = document.getElementById(id)
    if (!target) return
    const smooth = !window.matchMedia('(prefers-reduced-motion: reduce)').matches
    target.scrollIntoView({ block: 'start', behavior: smooth ? 'smooth' : 'auto' })
    target.focus({ preventScroll: true })
  }
  // ===== 阶段四 CEM-09：治理工作台 =====
  const ADMIN_ACTION_LABEL = {
    COMPLAINT_FILE: '提交举报', COMPLAINT_HANDLE: '处理举报', APPEAL_FILE: '提交申诉', APPEAL_REVIEW: '复核申诉',
    BAN_USER: '封禁用户', UNBAN_USER: '解封用户', DELIST_ACTIVITY: '下架活动', RELIST_ACTIVITY: '恢复活动',
    ADMIN_APPOINT: '任命管理员', ADMIN_REVOKE: '撤销管理员', RECOVERY_SUBMIT: '提交恢复申请',
    RECOVERY_REVIEW: '审核恢复申请', RECOVERY_RESET: '凭据重置密码', CREDIT_REVIEW_HANDLE: '处理信用审查',
  }
  function adminActionText(a) { return ADMIN_ACTION_LABEL[a] || a || '' }
  function impactTitles(list) { return (list || []).map(x => x.title || ('#' + (x.activity_id ?? ''))).join('、') }
  // 总览 + 各队列一起拉；单项失败兜底空，不挡其它分区。
  async function loadAdmin() {
    if (!user.value || !user.value.is_admin) return
    adminLoading.value = true
    try { adminData.value.overview = await api('/admin/overview') } catch (_) { adminData.value.overview = null }
    try {
      adminData.value.complaints = rememberListPage('admin-complaints', await api('/admin/complaints?state=PENDING&page=1&pageSize=50'))
        .map(c => ({ ...c, _outcome: 'RESOLVED', _result: '' }))
    } catch (_) { adminData.value.complaints = [] }
    try {
      adminData.value.appeals = rememberListPage('admin-appeals', await api('/admin/appeals?state=PENDING&page=1&pageSize=50'))
        .map(a => ({ ...a, _outcome: 'UPHOLD', _new_result: 'PRESENT', _result: '' }))
    } catch (_) { adminData.value.appeals = [] }
    try {
      adminData.value.recovery = rememberListPage('admin-recovery', await api('/admin/recovery?state=PENDING&page=1&pageSize=50'))
        .map(r => ({ ...r, _note: '' }))
    } catch (_) { adminData.value.recovery = [] }
    try {
      adminData.value.creditReviews = rememberListPage('admin-credit-reviews', await api('/admin/credit-reviews?state=PENDING&page=1&pageSize=50'))
    } catch (_) { adminData.value.creditReviews = [] }
    await loadAdminUsers()
    try {
      adminData.value.bans = rememberListPage('admin-bans', await api('/admin/bans?page=1&pageSize=50'))
        .map(b => ({ ...b, _reason: '' }))
    } catch (_) { adminData.value.bans = [] }
    await loadAdminActivities()
    try { adminData.value.admins = pagedItems(await api('/admin/admins')) } catch (_) { adminData.value.admins = [] }
    try { adminData.value.actions = rememberListPage('admin-actions', await api('/admin/actions?page=1&pageSize=50')) } catch (_) { adminData.value.actions = [] }
    initializeAdminSections()
    adminLoading.value = false
  }
  async function loadAdminUsers() {
    try {
      const q = adminUserQuery.value.trim()
      const params = new URLSearchParams()
      if (q) params.set('q', q)
      if (adminUserStatusFilter.value) params.set('status', adminUserStatusFilter.value)
      if (adminUserBannedFilter.value !== '') params.set('banned', adminUserBannedFilter.value)
      if (adminUserIsAdminFilter.value !== '') params.set('is_admin', adminUserIsAdminFilter.value)
      const qs = params.toString()
      adminUsersPath.value = '/admin/users' + (qs ? '?' + qs : '')
      adminData.value.users = rememberListPage('admin-users', await api(adminUsersPath.value + (qs ? '&' : '?') + 'page=1&pageSize=50'))
    } catch (_) { adminData.value.users = [] }
  }
  // DEF-023：管理端活动列表筛选（status/delisted 组合）；路径同步进 PagedList 供翻页复用。
  async function loadAdminActivities() {
    try {
      const params = new URLSearchParams()
      if (adminActivityStatusFilter.value) params.set('status', adminActivityStatusFilter.value)
      if (adminActivityDelistedFilter.value !== '') params.set('delisted', adminActivityDelistedFilter.value)
      const qs = params.toString()
      adminActivitiesPath.value = '/admin/activities' + (qs ? '?' + qs : '')
      adminData.value.activities = rememberListPage('admin-activities', await api(adminActivitiesPath.value + (qs ? '&' : '?') + 'page=1&pageSize=50'))
        .map(a => ({ ...a, _reason: '' }))
    } catch (_) { adminData.value.activities = [] }
  }
  // DEF-023：管理端用户详情（GET /admin/users/{id}）；再点同一用户收起。
  async function openAdminUserDetail(u) {
    if (!u) return
    if (adminUserDetail.value?.user && String(adminUserDetail.value.user.id) === String(u.id)) {
      adminUserDetail.value = null; adminUserDetailError.value = ''; return
    }
    adminUserDetail.value = null
    adminUserDetailError.value = ''
    adminUserDetailLoading.value = true
    try {
      adminUserDetail.value = await api('/admin/users/' + u.id)
    } catch (e) {
      adminUserDetailError.value = (e && e.message) || '读取用户详情失败'
      adminUserDetail.value = null
    } finally { adminUserDetailLoading.value = false }
  }
  function closeAdminUserDetail() { adminUserDetail.value = null; adminUserDetailError.value = '' }
  const adminExtKey = ref(null)
  const adminExtForm = ref({ reason: '', days: 7 })
  function toggleDeadlineExt(kind, id) {
    const key = kind + '-' + id
    adminExtKey.value = adminExtKey.value === key ? null : key
    adminExtForm.value = { reason: '', days: 7 }
  }
  async function submitDeadlineExtension(kind, row) {
    if (!row || adminBusyKey.value) return
    const reason = (adminExtForm.value.reason || '').trim()
    const days = Number(adminExtForm.value.days)
    if (!reason) { showMsg('请填写延期原因'); return }
    if (!Number.isInteger(days) || days < 1 || days > 30) { showMsg('延长工作日数须为 1–30 的整数'); return }
    adminBusyKey.value = 'ext-' + kind + '-' + row.id
    try {
      await api('/admin/deadline-extensions', 'POST', { kind, target_id: row.id, reason, extend_workdays: days })
      adminExtKey.value = null
      showMsg('延期已登记')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function handleComplaint(c) {
    if (!c || adminBusyKey.value) return
    const result = (c._result || '').trim()
    if (!result) { showMsg('请填写处理结论'); return }
    adminBusyKey.value = 'complaint-' + c.id
    try {
      await api('/admin/complaints/' + c.id + '/handle', 'POST', { outcome: c._outcome || 'RESOLVED', result })
      showMsg('举报已处理')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function reviewAppeal(a) {
    if (!a || adminBusyKey.value) return
    const outcome = a._outcome || 'UPHOLD'
    const body = { outcome, result: (a._result || '').trim() }
    if (outcome === 'CORRECT') body.new_result = a._new_result || 'PRESENT'
    adminBusyKey.value = 'appeal-' + a.id
    try {
      await api('/admin/appeals/' + a.id + '/review', 'POST', body)
      showMsg(outcome === 'CORRECT' ? '申诉已复核并更正' : '申诉已复核，维持原决定')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function reviewRecovery(r, outcome) {
    if (!r || adminBusyKey.value) return
    adminBusyKey.value = 'recovery-' + r.id
    try {
      const j = await api('/admin/recovery/' + r.id + '/review', 'POST', { outcome, note: (r._note || '').trim() })
      if (outcome === 'APPROVE' && j && j.reset_credential) {
        adminResetCred.value = { reqId: r.id, account: r.account || '', credential: j.reset_credential, expires_at: j.reset_expires_at || '' }
        showMsg('已批准，重置凭据仅显示一次，请立即线下转交申请人')
      } else {
        showMsg(outcome === 'APPROVE' ? '已批准该申请' : '已驳回该申请')
      }
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function handleCreditReview(cr, outcome) {
    if (!cr || adminBusyKey.value) return
    adminBusyKey.value = 'credit-' + cr.id
    try {
      await api('/admin/credit-reviews/' + cr.id + '/handle', 'POST', {
        outcome, note: outcome === 'REVIEWED' ? '管理员已审查' : '管理员已忽略',
      })
      showMsg('信用审查已处理')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function openBanImpact(u) {
    if (!u) return
    if (adminBanTarget.value === u.id) { adminBanTarget.value = null; adminBanImpact.value = null; return }
    adminBanTarget.value = u.id
    adminBanImpact.value = null
    adminBanImpactBusy.value = true
    adminBanForm.value = { days: 7, reason: '', future_formal: 'REMOVE', organized: 'CANCEL' }
    try {
      adminBanImpact.value = await api('/admin/users/' + u.id + '/ban-impact')
    } catch (e) {
      showMsg(friendlyErr(e))
      adminBanTarget.value = null
    } finally { adminBanImpactBusy.value = false }
  }
  async function banUser(u) {
    if (!u || adminBusyKey.value) return
    const days = Number(adminBanForm.value.days)
    if (!(days >= 1 && days <= 30)) { showMsg('封禁期限须为 1 至 30 日'); return }
    const reason = (adminBanForm.value.reason || '').trim()
    if (!reason) { showMsg('请填写封禁原因'); return }
    if (!await modalConfirm(`确认封禁「${u.nickname || u.account}」${days} 日？`)) return
    adminBusyKey.value = 'ban-' + u.id
    try {
      const result = await api('/admin/users/' + u.id + '/ban', 'POST', {
        days, reason,
        future_formal: adminBanForm.value.future_formal,
        organized: adminBanForm.value.organized,
      })
      showMsg(result.failed_count ? `封禁已生效，仍有 ${result.failed_count} 项处置失败，可在封禁记录中重试` : '已封禁该用户')
      adminBanTarget.value = null
      adminBanImpact.value = null
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function retryDecision(id) {
    if (adminBusyKey.value || !id) return
    adminBusyKey.value = 'retry-' + id
    try {
      const result = await api('/admin/decisions/' + id + '/retry', 'POST', {})
      showMsg(result.complete ? '失败处置已完成' : `仍有 ${result.failed_count} 项处置失败，请稍后重试`)
      await loadAdmin()
    } catch (failure) { showMsg(friendlyErr(failure)) } finally { adminBusyKey.value = '' }
  }
  async function unbanUser(b) {
    if (!b || adminBusyKey.value) return
    const reason = (b._reason || '').trim()
    if (!reason) { showMsg('请填写解封原因'); return }
    if (!await modalConfirm(`确认解封「${b.nickname || b.account}」？`)) return
    adminBusyKey.value = 'unban-' + b.user_id
    try {
      await api('/admin/users/' + b.user_id + '/unban', 'POST', { reason })
      showMsg('已解封该用户')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function delistActivity(a) {
    if (!a || adminBusyKey.value) return
    const reason = (a._reason || '').trim()
    if (!reason) { showMsg('请填写下架原因'); return }
    if (!await modalConfirm(`确认下架活动「${a.title}」？进行中的活动会被取消。`)) return
    adminBusyKey.value = 'act-' + a.id
    try {
      const result = await api('/admin/activities/' + a.id + '/delist', 'POST', { reason })
      showMsg(result.cancel_failed ? '活动已下架，活动取消尚未完成，可重试' : '活动已下架')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  async function relistActivity(a) {
    if (!a || adminBusyKey.value) return
    const reason = (a._reason || '').trim()
    if (!reason) { showMsg('请填写恢复展示原因'); return }
    adminBusyKey.value = 'act-' + a.id
    try {
      await api('/admin/activities/' + a.id + '/relist', 'POST', { reason })
      showMsg('活动已恢复展示')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) } finally { adminBusyKey.value = '' }
  }
  // DG-ADM-01（2026-11-20）：出勤名单只读展示与组织者本人核对（SDD §6.9）。
  // 组织者字段以 organizer_id 为准，兼容 organizerId；名单行的 user_id 可能是数字或字符串。
  function isAdminOrganizerRow(a, r) {
    if (!a || !r) return false
    const organizerId = a.organizer_id ?? a.organizerId
    if (organizerId === null || organizerId === undefined || organizerId === '') return false
    return String(r.user_id) === String(organizerId)
  }
  function adminAttResultText(r) {
    const result = r && r.result
    if (result === 'PRESENT') return '到场'
    if (result === 'ABSENT_VERIFIED') return '核实缺席'
    if (result === 'EXEMPT') return '豁免'
    if (result === 'UNVERIFIED') return '未核实'
    return '未核对'
  }
  function adminAttCheckinAt(r) {
    if (!r) return null
    return r.checked_in_at || r.checkin_at || r.checkin_time || null
  }
  // 出勤名单加载只被 toggleAdminAttendance 与提交成功后的刷新调用；
  // seq 与当前展开的活动同时校验，快速切换/收起时的迟到响应一律丢弃。
  async function loadAdminAttendance(id, seq, page = 1) {
    if (seq !== adminAttSeq || adminAttOpenId.value !== id) return
    adminAttError.value = ''
    adminAttLoading.value = true
    try {
      const res = await api('/admin/activities/' + id + '/attendance?page=' + page + '&pageSize=100')
      if (seq !== adminAttSeq || adminAttOpenId.value !== id) return
      const items = rememberListPage('admin-attendance', res)
      adminAttRows.value = (Array.isArray(items) ? items : [])
        .map(r => ({ ...r, _result: r.result || 'UNVERIFIED', _evidence: '' }))
    } catch (e) {
      if (seq !== adminAttSeq || adminAttOpenId.value !== id) return
      adminAttError.value = (e && e.message) || '加载失败'
    } finally {
      if (seq === adminAttSeq && adminAttOpenId.value === id) adminAttLoading.value = false
    }
  }
  async function toggleAdminAttendance(a) {
    if (!a) return
    const id = a.id
    if (adminAttOpenId.value === id) {
      adminAttOpenId.value = null
      adminAttSeq++
      adminAttRows.value = []
      adminAttError.value = ''
      adminAttLoading.value = false
      return
    }
    const seq = ++adminAttSeq
    adminAttOpenId.value = id
    await loadAdminAttendance(id, seq)
  }
  async function submitOrganizerAttendance(a) {
    if (!a || adminBusyKey.value) return
    const id = a.id
    if (adminAttOpenId.value !== id) return
    const row = adminAttRows.value.find(r => isAdminOrganizerRow(a, r))
    if (!row) { showMsg('名单中未找到组织者本人的出勤记录'); return }
    const seq = adminAttSeq
    adminBusyKey.value = 'admin-att-org-' + id
    try {
      await api('/admin/activities/' + id + '/attendance/organizer', 'POST', {
        result: row._result, evidence: row._evidence,
      })
      // 提交期间切换活动或收起面板：不刷新、不弹提示，避免覆盖当前面板或复活已收起的面板。
      if (seq !== adminAttSeq || adminAttOpenId.value !== id) return
      showMsg('组织者出勤已核对')
      await loadAdminAttendance(id, seq)
    } catch (e) {
      // 后端对已定版等业务错误有明确文案，原样提示（后端是最终权威）。
      if (seq === adminAttSeq && adminAttOpenId.value === id) showMsg((e && e.message) || friendlyErr(e))
    } finally {
      if (adminBusyKey.value === 'admin-att-org-' + id) adminBusyKey.value = ''
    }
  }
  async function appointAdmin() {
    const userId = String(adminAppointForm.value.user_id || '').trim()
    if (!userId) { showMsg('请填写要任命的用户 ID'); return }
    try {
      await api('/admin/admins', 'POST', { user_id: userId, note: (adminAppointForm.value.note || '').trim() })
      showMsg('已任命为管理员')
      adminAppointForm.value = { user_id: '', note: '' }
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) }
  }
  async function revokeAdmin(ad) {
    if (!ad) return
    const reason = await modalPrompt(`撤销「${ad.nickname || ad.account}」管理员权限的原因：`, { label: '撤销原因', defaultValue: '' })
    if (reason === null) return
    const text = reason.trim()
    if (!text) { showMsg('请填写撤销原因'); return }
    try {
      await api('/admin/admins/' + ad.user_id + '/revoke', 'POST', { reason: text })
      showMsg('已撤销该管理员')
      await loadAdmin()
    } catch (e) { showMsg(friendlyErr(e)) }
  }

  return {
    adminData, adminLoading, adminBusyKey, adminResetCred, adminUserQuery, adminUserStatusFilter,
    adminUserBannedFilter, adminUserIsAdminFilter, adminActivitiesPath, adminActivityStatusFilter,
    adminActivityDelistedFilter, adminUserDetail, adminUserDetailLoading, adminUserDetailError,
    adminBanTarget, adminBanImpact,
    adminBanImpactBusy, adminBanForm, adminAppointForm, adminAttOpenId, adminAttRows, adminAttLoading,
    adminAttError, adminAttSeq: toRef(() => adminAttSeq), emptyAdminData, adminUsersPath, adminSections,
    adminSectionSummary, adminCollapsed, toggleAdminSection, jumpToAdminSection, adminActionText, impactTitles,
    loadAdmin, loadAdminUsers, loadAdminActivities, openAdminUserDetail, closeAdminUserDetail, adminExtKey, adminExtForm, toggleDeadlineExt, submitDeadlineExtension,
    handleComplaint, reviewAppeal, reviewRecovery, handleCreditReview, openBanImpact, banUser, retryDecision,
    unbanUser, delistActivity, relistActivity, isAdminOrganizerRow, adminAttResultText, adminAttCheckinAt,
    loadAdminAttendance, toggleAdminAttendance, submitOrganizerAttendance, appointAdmin, revokeAdmin,
  }
}
