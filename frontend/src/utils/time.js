// 仅展示用：把后端 ISO / 空格时间截成“YYYY-MM-DD HH:mm”，不改业务时间值
function fmt(s) {
  if (!s) return ''
  return String(s).replace('T', ' ').slice(0, 16)
}

// 任务 4：时间加星期几与时段标注，如“2026-11-09 周日 上午 10:41”。
// 入参是东八区墙钟字符串，直接按本地时间取星期，不做时区换算。
const WEEK = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

function periodWord(h) {
  if (h < 6) return '凌晨'
  if (h < 12) return '上午'
  if (h < 18) return '下午'
  return '晚上'
}

function fmtWeek(s) {
  if (!s) return ''
  const m = String(s).replace('T', ' ').match(/^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})/)
  if (!m) return fmt(s)
  const d = new Date(+m[1], +m[2] - 1, +m[3], +m[4], +m[5])
  return `${m[1]}-${m[2]}-${m[3]} ${WEEK[d.getDay()]} ${periodWord(+m[4])} ${m[4]}:${m[5]}`
}

function fmtWeekSeconds(s) {
  if (!s) return ''
  const m = String(s).replace('T', ' ').match(/^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})(?::(\d{2}))?/)
  if (!m) return fmt(s)
  const d = new Date(+m[1], +m[2] - 1, +m[3], +m[4], +m[5])
  return `${m[1]}-${m[2]}-${m[3]} ${WEEK[d.getDay()]} ${periodWord(+m[4])} ${m[4]}:${m[5]}:${m[6] || '00'}`
}

// 任务 8（2026-11-19）：大厅卡片补结束时间，只取 HH:mm，取不到返回空串。
function fmtHM(s) {
  if (!s) return ''
  const m = String(s).replace('T', ' ').match(/(\d{2}):(\d{2})/)
  if (!m) return ''
  return `${m[1]}:${m[2]}`
}

// 批次 C / 任务 16：预览时间补月日；沿用 fmtWeek 的墙钟星期/时段，省略年份。
function fmtWeekdayHM(s) {
  if (!s) return ''
  const m = String(s).replace('T', ' ').match(/^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})/)
  if (!m) return fmt(s)
  const d = new Date(+m[1], +m[2] - 1, +m[3], +m[4], +m[5])
  return `${m[2]}-${m[3]} ${WEEK[d.getDay()]}${periodWord(+m[4])} ${m[4]}:${m[5]}`
}

// 任务 8/18：服务端时间是东八区墙钟字符串（无时区后缀），浏览器
// new Date() 会按浏览器本地时区解析——本机 Chromium 是 UTC，会偏 8 小时
// （实测邀请剩余秒数多算 28916 秒）。统一按 +08:00 解析成绝对时间戳，
// 与浏览器时区无关。fmtWeek 只取星期（按墙钟分量算）不受影响，不动它。
function parseShanghai(s) {
  if (!s) return NaN
  const m = String(s).replace('T', ' ').match(/^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})(?::(\d{2}))?/)
  if (!m) return NaN
  return Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4] - 8, +m[5], +(m[6] || 0))
}

// 2026-11-29 / 任务 16：东八区结束时间晚于 21:00 或跨日凌晨结束时提醒。
function detailEndsLate(a) {
  const readWallClock = value => {
    if (typeof value !== 'string') return null
    const text = value.trim()
    const m = text.match(/^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?(?:\+08:00|\+0800)?$/)
    if (!m) return null
    const y = +m[1], month = +m[2], day = +m[3]
    const hour = +m[4], minute = +m[5], second = +(m[6] || 0)
    if (y < 100 || month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59 || second > 59) return null
    // 后缀已限定为东八区；整秒解析后仅计入一次小数秒。
    const at = parseShanghai(text.slice(0, 16) + ':' + (m[6] || '00'))
    if (!Number.isFinite(at)) return null
    const wall = new Date(at + 8 * 60 * 60 * 1000)
    if (wall.getUTCFullYear() !== y || wall.getUTCMonth() !== month - 1 || wall.getUTCDate() !== day
      || wall.getUTCHours() !== hour || wall.getUTCMinutes() !== minute || wall.getUTCSeconds() !== second) return null
    return {
      at: at + (m[7] ? Number('0.' + m[7]) * 1000 : 0),
      lateBoundary: Date.UTC(y, month - 1, day, 21 - 8, 0, 0),
      day: Date.UTC(y, month - 1, day), hour,
    }
  }
  const start = readWallClock(a?.start_time), end = readWallClock(a?.end_time)
  return !!start && !!end && end.at > start.at
    && (end.at > end.lateBoundary || (end.day > start.day && end.hour < 6))
}

// 任务 7：详情持续时长（由起止时间算出，不新增字段）。
function durationText(a) {
  if (!a || !a.start_time || !a.end_time) return ''
  const t0 = new Date(String(a.start_time).replace(' ', 'T'))
  const t1 = new Date(String(a.end_time).replace(' ', 'T'))
  const mins = Math.round((t1 - t0) / 60000)
  if (!(mins > 0)) return ''
  if (mins < 60) return `持续约 ${mins} 分钟`
  const h = Math.floor(mins / 60), r = mins % 60
  return r ? `持续约 ${h} 小时 ${r} 分钟` : `持续约 ${h} 小时`
}

// 任务 6：时段归属（按开始时间，边界：凌晨 0–6 / 上午 6–9 / 上午 9–12 / 下午 12–18 / 晚上 18–24）。
// 任务 10（2026-11-13）：上午档拆细为「上午 6–9 点」「上午 9–12 点」，返回值与下拉选项值一致；
// 展示用的 periodWord 仍统一写「上午」，不受影响。
function slotOf(hour) {
  if (hour < 6) return '凌晨'
  if (hour < 9) return '上午 6–9 点'
  if (hour < 12) return '上午 9–12 点'
  if (hour < 18) return '下午'
  // 任务 15（2026-11-14）：晚上拆细为 18–21 点 / 21–24 点两档。
  if (hour < 21) return '晚上 18–21 点'
  return '晚上 21–24 点'
}

function startHour(a) {
  const m = String(a.start_time || '').match(/[T ](\d{2}):/)
  return m ? +m[1] : null
}

// 任务 11（2026-11-20）：「今天」档用开始日期（东八区墙钟前 10 位）比对。
function startDateStr(a) {
  const m = String(a.start_time || '').match(/^(\d{4}-\d{2}-\d{2})/)
  return m ? m[1] : ''
}

// 任务 14（2026-11-19）：周末筛选——只取 start_time 的墙钟日期（YYYY-MM-DD）
// 算星期（0=周日，6=周六），与 fmtWeek 同口径，不做时区换算；取不到返回 null。
function startWeekday(a) {
  const m = String(a.start_time || '').match(/^(\d{4})-(\d{2})-(\d{2})/)
  if (!m) return null
  return new Date(+m[1], +m[2] - 1, +m[3]).getDay()
}

export {
  fmt, WEEK, periodWord, fmtWeek, fmtWeekSeconds, fmtHM, fmtWeekdayHM, parseShanghai, detailEndsLate,
  durationText, slotOf, startHour, startDateStr, startWeekday,
}
