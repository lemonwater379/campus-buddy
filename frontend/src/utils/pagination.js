// 2026-11-15 规格：大厅与通知改为分页加载更多。
const API_PAGE_SIZE = 20

// 分页响应兼容：主流形状 {items,total,has_more}，也兼容仍返回数组的旧接口。
function pagedItems(res) {
  if (Array.isArray(res)) return res
  if (!res || typeof res !== 'object') return []
  return res.items || res.list || res.records || res.rows || []
}

function pagedHasMore(res, loadedCount, pageSize = API_PAGE_SIZE) {
  if (!res || Array.isArray(res) || typeof res !== 'object') return false
  if (typeof res.has_more === 'boolean') return res.has_more
  if (typeof res.hasMore === 'boolean') return res.hasMore
  if (typeof res.total === 'number') return loadedCount < res.total
  if (typeof res.total_count === 'number') return loadedCount < res.total_count
  return pagedItems(res).length >= pageSize
}

// 首页不传 page，交给后端默认值，避免 0/1 起始页假设出错；后续页按响应里的 page 递增。
function pageQuery(page) {
  const p = new URLSearchParams()
  if (page !== undefined && page !== null) p.set('page', String(page))
  // 后端识别 pageSize；page_size 和 size 为兼容参数，多余参数后端会忽略。
  p.set('page_size', String(API_PAGE_SIZE))
  p.set('size', String(API_PAGE_SIZE))
  p.set('pageSize', String(API_PAGE_SIZE))
  return p
}

function pageQuerySize(size) {
  const p = pageQuery()
  p.set('page_size', String(size))
  p.set('size', String(size))
  p.set('pageSize', String(size))
  return p
}

function pageOf(res, fallback = 1) {
  if (!res || typeof res !== 'object' || Array.isArray(res)) return fallback
  const n = [res.page, res.page_no, res.current_page, res.pageNum].find(v => typeof v === 'number')
  return typeof n === 'number' ? n : fallback
}

export {
  API_PAGE_SIZE, pagedItems, pagedHasMore, pageQuery, pageQuerySize, pageOf,
}
