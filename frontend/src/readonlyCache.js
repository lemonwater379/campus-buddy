// 离线只读缓存：保存最近一次的登录身份与大厅列表，断网或会话同步未完成时仅供浏览。
  // 2026-12-16 多窗口多账号：身份/大厅缓存（含本人报名状态）改 sessionStorage 按窗口隔离，
  // 旧版 localStorage 的 cb-cache:* 残留首次读写时清掉，避免旧身份串到新窗口。
// 按后端地址（apiBase）分区，避免手机 App 切换服务器后串数据；只存展示所需字段，
// 不存令牌、联系方式等敏感信息。写操作仍以服务端为准（App.vue 的 requireLiveConnection）。
const PREFIX = 'cb-cache:'
const IDENTITY_FIELDS = ['id', 'account', 'nickname', 'role', 'status', 'is_admin', 'restricted']
const HALL_MAX_AGE_MS = 24 * 3600 * 1000

function key(kind, apiBase, extra = '') {
  return PREFIX + kind + ':' + String(apiBase || '').trim().replace(/\/$/, '') + (extra ? ':' + extra : '')
}
function read(k) {
  try { return JSON.parse(sessionStorage.getItem(k) || 'null') } catch { return null }
}
function write(k, value) {
  try { sessionStorage.setItem(k, JSON.stringify(value)) } catch { /* 存储满或被禁用时静默跳过 */ }
}

export function readIdentity(apiBase) {
  const v = read(key('identity', apiBase))
  return v && v.account ? v : null
}
export function saveIdentity(apiBase, user) {
  if (!user) return
  const slim = {}
  for (const f of IDENTITY_FIELDS) if (user[f] !== undefined) slim[f] = user[f]
  write(key('identity', apiBase), slim)
}
export function clearIdentity(apiBase) {
  try {
    sessionStorage.removeItem(key('identity', apiBase))
    // 身份变化时，该后端下的大厅缓存（含本人报名状态）一并作废。
    const hallPrefix = key('hall', apiBase)
    for (let i = sessionStorage.length - 1; i >= 0; i--) {
      const k = sessionStorage.key(i)
      if (k && k.startsWith(hallPrefix)) sessionStorage.removeItem(k)
    }
    // 清旧版 localStorage 残留（全部 cb-cache:*），防旧身份串窗。
    for (let i = localStorage.length - 1; i >= 0; i--) {
      const k = localStorage.key(i)
      if (k && k.startsWith(PREFIX)) localStorage.removeItem(k)
    }
  } catch { /* ignore */ }
}

export function readHall(apiBase, category) {
  const v = read(key('hall', apiBase, category || 'all'))
  if (!v || !Array.isArray(v.items) || Date.now() - (v.savedAt || 0) > HALL_MAX_AGE_MS) return null
  return v
}
export function saveHall(apiBase, category, items, page, hasMore) {
  write(key('hall', apiBase, category || 'all'), {
    items: Array.isArray(items) ? items : [], page: page || 0, hasMore: !!hasMore, savedAt: Date.now(),
  })
}
