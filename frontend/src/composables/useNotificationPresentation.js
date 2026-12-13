import { computed } from 'vue'

export function useNotificationPresentation({
  nowTick,
  parseShanghai,
  notifs,
  notifFilter,
  notifType,
  notifPageSize,
  notifTotal,
  notifAllTotal,
  expandedGroups,
}) {
  const NOTIF_TYPE_GROUPS = [
    { key: '', label: '全部类型', types: [] },
    { key: 'signup', label: '报名', types: ['报名'] },
    { key: 'waitlist', label: '候补与递补', types: ['候补', '邀请'] },
    { key: 'change', label: '活动变更与取消', types: ['变更', '取消'] },
    { key: 'quit', label: '退出', types: ['退出'] },
    { key: 'message', label: '留言', types: ['留言'] },
  ]
  const notifTypeLabel = computed(() => NOTIF_TYPE_GROUPS.find(g => g.key === notifType.value)?.label || '全部类型')
  // 任务 4（2026-11-10）：邀请通知倒计时。优先用后端通知行带的 expires_at
  // （配合任务 4 后端改动，LEFT JOIN invitation 返回）；无该字段时解析通知文案
  // 里的截止时间（后端 fmtFullMinute 固定格式「请在 2026-11-10 周二 上午 09:16 前确认」）；
  // undefined = 非邀请通知或解析不到（不显示倒计时）；'已过期' = 已过截止。
  function inviteCountdownText(n) {
    if (!n || n.type !== '邀请') return undefined
    // 2026-12-09：邀请已接受/已拒绝后倒计时改为显示结果——此前只看截止时间，已接受的通知会继续倒数到 120 秒走完，不好看；EXPIRED 仍显示“已过期”。
    if (n.invitation_status === 'ACCEPTED') return '已接受'
    if (n.invitation_status === 'REJECTED') return '已拒绝'
    let ts = NaN
    if (n.expires_at) ts = parseShanghai(n.expires_at)
    if (Number.isNaN(ts)) {
      const m = String(n.content || '').match(/请在\s*(\d{4}-\d{2}-\d{2})\s+\S+\s+\S+\s+(\d{2}):(\d{2})\s*前确认/)
      if (!m) return undefined
      ts = parseShanghai(m[1] + ' ' + m[2] + ':' + m[3])
    }
    const diff = ts - nowTick.value
    if (diff <= 0) return '已过期'
    const secs = Math.floor(diff / 1000)
    if (secs >= 60) return `还剩 ${Math.floor(secs / 60)} 分 ${secs % 60} 秒`
    return `还剩 ${secs} 秒`
  }
  // 通知倒计时 chip 分级：复刻 inviteCountdownText 的到期时间提取（只用于分级，
  // 不改 inviteCountdownText 本身）。返回剩余毫秒；null = 非邀请或解析不到。
  function notifCdRemainMs(n) {
    if (!n || n.type !== '邀请') return null
    let ts = NaN
    if (n.expires_at) ts = parseShanghai(n.expires_at)
    if (Number.isNaN(ts)) {
      const m = String(n.content || '').match(/请在\s*(\d{4}-\d{2}-\d{2})\s+\S+\s+\S+\s+(\d{2}):(\d{2})\s*前确认/)
      if (!m) return null
      ts = parseShanghai(m[1] + ' ' + m[2] + ':' + m[3])
    }
    return ts - nowTick.value
  }
  function notifCdClass(n) {
    const diff = notifCdRemainMs(n)
    if (diff === null) return 'normal'
    if (diff <= 0) return 'expired'
    return diff <= 600 * 1000 ? 'urgent' : 'normal'
  }
  // 任务 2/6 返工（2026-11-09）：「变更」不再映射为「退出」。
  // 退出通知自 2026-11-08 起 type 直接存「退出」（BuddyService.withdraw，
  // 迁移 001 已把历史 11 行旧「变更」退出通知改写为「退出」）；
  // 2026-11-09 核对：双库快照含 0 行「变更」，B 库现存 3 行「变更」
  // 均为改时间通知（id 27/63/91），无旧退出行残留，兼容映射无保留必要。
  // 完整编辑也复用「变更」类型；展示用通用「活动变更」，不再误称只有时间改变。
  function notifTypeText(t) { return t === '变更' ? '活动变更' : t }
  // 任务 3（2026-11-21）：后端候补通知由 inviteWindowText() + " 内确认" 拼成，
  // 会显示「2 分钟 内确认」。前端展示层统一去掉「分钟」与「内」之间的空白；
  // 不改后端文案与 120 秒配置，接口原文仍按原样返回。
  function normalizeNotifContent(content) {
    return String(content || '').replace(/分钟\s+内/g, '分钟内')
  }
  function normalizeNotif(n) {
    if (!n || typeof n.content !== 'string') return n
    const content = normalizeNotifContent(n.content)
    return content === n.content ? n : { ...n, content }
  }
  // 任务 16：通知折叠（前端展示层做，后端不改，见 changes.md 后端分工）。
  // 折叠规则：同一活动 + 同一操作人、类型属于报名/候补/变更/退出，
  // 与组内最新一条间隔 ≤ 30 分钟的连续通知，只展示最新一条并注明折叠条数。
  // 操作人从内容提取：组织者通知以「昵称」开头，本人通知以「你」开头记为「我」。
  // 邀请类通知不折叠（每条邀请有独立的确认截止时间）。
  function notifActor(n) {
    const m = String(n.content || '').match(/^「([^」]+)」/)
    return m ? m[1] : '我'
  }
  const FOLDABLE_TYPES = ['报名', '候补', '变更', '退出']
  // 任务 7（2026-11-19）：放弃候补与正式退出在库里的 type 值相同，都是 '退出'。
  // 后端核对结论（runs/2026-11-19/changes-backend.md）：双库 schema 的 type CHECK
  // 白名单里没有 '放弃候补'，本轮禁令下不加新 type（须同时改双库结构）；也不复用
  // '候补'——会让放弃候补混进候补组被误折叠，并误触发「查看当前排名」按钮。
  // 因此本函数只做纯前端显示映射，不改库、不改分组键：放弃候补正文是固定模板
  // 「你已放弃活动「X」的候补。」/组织者侧「「昵称」已放弃活动「X」的候补，……」，
  // 真退出正文是「已退出活动……」，两者永不重叠，故以「已放弃」判定即可。
  // 同一用户对同一活动只有一条参与记录，分组键用 n.type 不会把两种语义折到一起，
  // 无需改动；组织者侧通知同样走本映射（组织者侧文案同样含「已放弃」）。
  function notifGroupType(n) {
    if (n.type === '退出' && String(n.content || '').includes('已放弃')) return '放弃候补'
    return n.type
  }
  // 2026-11-19 靶子 A：只有自侧候补通知正文含排名（后端固定模板「已进入候补队列，第 N 名」）；
  // 组织者侧同 type 通知无排名，不命中。只做前端正文判定，不改分组键、不改后端。
  function notifHasRank(n) {
    return n && n.type === '候补' && String(n.content || '').includes('已进入候补队列，第')
  }
  // 任务 3 返工（2026-11-08）：折叠只在同类型之间发生。旧实现分组 key 只有
  // 活动 + 操作人、且只校验两边类型都在可折叠集合里，报名与退出会被折成一行；
  // 新 key 含类型，且入组条件要求 n.type === g.latest.type。邀请类不参与折叠。
  // 后端已把退出通知 type 统一存「退出」（任务 3 后端部分，历史 11 行已迁移）；
  // '变更' 在可折叠集合里：改时间通知同活动 30 分钟内可折叠，与退出不再混淆
  //（2026-11-09 返工核对：双库快照 0 行「变更」，B 库现存 3 行均为改时间通知）。
  function notifIsNewer(a, b) {
    const ta = new Date(a.created_at), tb = new Date(b.created_at)
    return ta > tb || (ta.getTime() === tb.getTime() && (a.id ?? 0) > (b.id ?? 0))
  }
  const groupedNotifs = computed(() => {
    const groups = []
    for (const n of notifs.value) {
      const key = (n.activity_id ?? '') + '|' + notifActor(n) + '|' + n.type
      const g = groups.find(g => g.gkey === key
        && FOLDABLE_TYPES.includes(n.type) && n.type === g.latest.type
        && Math.abs(new Date(n.created_at) - new Date(g.latest.created_at)) <= 30 * 60 * 1000)
      if (g) { g.items.push(n); g.count++; if (notifIsNewer(n, g.latest)) g.latest = n } else { groups.push({ key: key + '|' + n.id, gkey: key, latest: n, items: [n], count: 1 }) }
    }
    return groups
  })
  function groupHasUnread(g) {
    return g.items.some(n => !n.read_at)
  }
  // 通知筛选派生：组内任一未读即纳入未读筛选（未读条数口径见页签，直接用 unread 徽标值）。
  const visibleGroups = computed(() => notifFilter.value === 'unread'
    ? groupedNotifs.value.filter(g => groupHasUnread(g))
    : groupedNotifs.value)
  const notifPageCount = computed(() => Math.max(1, Math.ceil(notifTotal.value / notifPageSize.value)))
  const notifPageSummary = computed(() => {
    const groups = visibleGroups.value.length
    if (notifFilter.value === 'unread') {
      const count = notifs.value.filter(n => !n.read_at).length
      return `本页未读 ${count} 条 · ${groups} 组（全部通知共 ${notifAllTotal.value} 条）`
    }
    const scope = notifType.value
      ? `${NOTIF_TYPE_GROUPS.find(g => g.key === notifType.value)?.label || '所选类型'}共 ${notifTotal.value} 条通知`
      : `共 ${notifTotal.value} 条通知`
    return `本页 ${notifs.value.length} 条 · ${groups} 组，${scope}`
  })
  // 任务 3：折叠行可展开 / 收起（点一下展开被折叠的各条，标题逐条可见）。
  function toggleGroup(key) {
    const s = new Set(expandedGroups.value)
    if (s.has(key)) s.delete(key); else s.add(key)
    expandedGroups.value = s
  }

  return {
    NOTIF_TYPE_GROUPS,
    notifTypeLabel,
    inviteCountdownText,
    notifCdClass,
    notifTypeText,
    normalizeNotif,
    notifGroupType,
    notifHasRank,
    groupedNotifs,
    groupHasUnread,
    visibleGroups,
    notifPageCount,
    notifPageSummary,
    toggleGroup,
  }
}
