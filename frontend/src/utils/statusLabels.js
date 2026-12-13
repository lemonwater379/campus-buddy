const ATT_RESULT_LABEL = { PRESENT: '到场', ABSENT_VERIFIED: '核实缺席', EXEMPT: '豁免', UNVERIFIED: '未核实' }

function attResultLabel(r) { return ATT_RESULT_LABEL[r] || r || '' }

function statusText(s) {
  return { FORMAL: '正式成员', WAITING: '候补中', INVITED: '待确认', WITHDRAWN: '已退出', EXPIRED: '已过期', CANCELLED: '已取消' }[s] || s
}

// 阶段三 CEM-10（2026-11-15）：信用流水的出勤结果文案，未知值原样展示。
function creditResultText(r) {
  return { PRESENT: '到场', ABSENT_VERIFIED: '核实缺席', EXEMPT: '豁免', UNVERIFIED: '未核实' }[r] || r
}

// 阶段四 CEM-09（2026-11-15）：治理状态文案，未知值原样展示。
function complaintStateText(s) {
  return { PENDING: '待处理', RESOLVED: '已处理', DISMISSED: '已驳回' }[s] || s || ''
}

function appealStateText(s) {
  return { PENDING: '待复核', UPHELD: '维持原决定', OVERTURNED: '已撤销原处理', CORRECTED: '已更正' }[s] || s || ''
}

function recoveryStateText(s) {
  return { PENDING: '待审核', APPROVED: '已批准', REJECTED: '已驳回', COMPLETED: '已完成' }[s] || s || ''
}

function recoveryTypeText(t) { return Number(t) === 2 ? '封禁复核' : '密码找回' }

export {
  ATT_RESULT_LABEL, attResultLabel, statusText, creditResultText, complaintStateText, appealStateText,
  recoveryStateText, recoveryTypeText,
}
