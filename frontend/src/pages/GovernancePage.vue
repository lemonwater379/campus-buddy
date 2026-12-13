<template>
  <section class="admin-page">
      <div v-if="adminSub" class="subpage-back-row"><button class="ghost" @click="closeAdminSub">← 返回治理工作台</button></div>
      <h2 class="subhead">{{ adminSub ? adminSections.find(x => x.id === adminSub)?.label : '治理工作台' }}</h2>
      <p class="meta">待办总览与各队列；所有处理都会记入治理审计，进入本页或每次操作后自动刷新。</p>
      <p v-if="adminLoading" class="meta">加载中…</p>
      <div class="admin-grid">
        <div v-show="!adminSub" id="admin-overview" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">总览</span>
            </span>
          </h3>
          <div id="admin-overview-content" class="admin-fold-content">
            <p v-if="(adminData.overview?.overdue_total ?? 0) > 0"><span class="badge badge-full">已逾期未处理 {{ adminData.overview.overdue_total }} 项</span></p>
            <nav class="detail-entry-list" aria-label="治理功能">
              <button v-for="section in adminSections.slice(1)" :key="section.id" type="button" class="detail-entry" @click="openAdminSub(section.id)">
                <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z"/></svg></span>
                <span class="detail-entry-main"><span class="detail-entry-title">{{ section.label }}</span><span class="detail-entry-sub">{{ adminSectionSummary[section.id].count }} 项<span v-if="adminSectionSummary[section.id].overdue > 0"> · 已逾期 {{ adminSectionSummary[section.id].overdue }} 项</span><span v-if="section.id === 'admin-bans-section' && (adminData.overview?.bans_expired_pending ?? 0) > 0"> · 到期未解封 {{ adminData.overview.bans_expired_pending }} 项</span></span></span>
                <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
              </button>
            </nav>
            <p v-if="!adminData.overview" class="meta">暂无总览数据。</p>
          </div>
        </div>

        <div v-show="adminSub === 'admin-complaints'" id="admin-complaints" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">举报队列</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-complaints'].count === 0 }">{{ adminSectionSummary['admin-complaints'].count }}</span></span>
          </h3>
          <div id="admin-complaints-content" class="admin-fold-content">
          <p v-if="!adminData.complaints.length" class="meta">暂无待处理举报。</p>
          <PagedList name="admin-complaints" label="举报队列" :items="adminData.complaints" :page-size="50" :page-info="listPageInfo['admin-complaints']" :request="api" path="/admin/complaints?state=PENDING" :session="token" :map-items="rows => rows.map(c => ({ ...c, _outcome: 'RESOLVED', _result: '' }))" v-slot="{ pageItems }">
          <div v-for="c in pageItems" :key="'ac-' + c.id" class="gov-row">
            <p><b>{{ c.applicant_nickname || ('用户 #' + (c.applicant_id ?? '')) }}</b> <span class="badge">{{ c.category }}</span> <span class="meta">对象：{{ c.activity_title ? '活动「' + c.activity_title + '」' : (c.subject_nickname ? '用户「' + c.subject_nickname + '」' : '—') }}</span></p>
            <p class="meta">{{ c.reason }}</p>
            <p class="meta"><span class="nowrap">{{ fmtWeek(c.submitted_at) }}</span></p>
            <p v-if="c.accept_deadline_at || c.handle_deadline_at" class="meta">受理截止：<span class="nowrap">{{ fmtWeek(c.accept_deadline_at) }}</span>　处理截止：<span class="nowrap">{{ fmtWeek(c.handle_deadline_at) }}</span><span v-if="c.overdue" class="badge badge-full">已逾期</span><span v-if="(c.extended_workdays ?? 0) > 0" class="badge">已延期 {{ c.extended_workdays }} 个工作日</span></p>
            <PagedList v-if="(c.extensions || []).length" class="meta" :name="'admin-complaint-extensions-' + c.id" label="举报延期记录" :items="c.extensions" v-slot="{ pageItems: extensionsPage }"><p v-for="ex in extensionsPage" :key="'ext-COMPLAINT-' + ex.id">延期 {{ ex.extend_workdays }} 个工作日：{{ ex.reason }}（<span class="nowrap">{{ fmtWeek(ex.created_at) }}</span>）</p></PagedList>
            <button class="ghost" @click="toggleDeadlineExt('COMPLAINT', c.id)">延期登记</button>
            <div v-if="adminExtKey === 'COMPLAINT-' + c.id" class="ban-impact">
              <label class="field-label">延期原因</label>
              <input v-model="adminExtForm.reason" maxlength="500" placeholder="必填" />
              <label class="field-label">延长工作日数</label>
              <input v-model.number="adminExtForm.days" type="number" min="1" max="30" />
              <button class="primary" :disabled="adminBusyKey === 'ext-COMPLAINT-' + c.id" @click="submitDeadlineExtension('COMPLAINT', c)">提交延期</button>
            </div>
            <select v-model="c._outcome" aria-label="处理结论">
              <option value="RESOLVED">已处理</option><option value="DISMISSED">驳回</option>
            </select>
            <input v-model="c._result" maxlength="1000" placeholder="处理结论（必填）" />
            <button class="primary" :disabled="adminBusyKey === 'complaint-' + c.id" @click="handleComplaint(c)">处理</button>
          </div>
          </PagedList>
          </div>
        </div>

        <div v-show="adminSub === 'admin-appeals'" id="admin-appeals" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">申诉队列</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-appeals'].count === 0 }">{{ adminSectionSummary['admin-appeals'].count }}</span></span>
          </h3>
          <div id="admin-appeals-content" class="admin-fold-content">
          <p v-if="!adminData.appeals.length" class="meta">暂无待复核申诉。</p>
          <PagedList name="admin-appeals" label="申诉队列" :items="adminData.appeals" :page-size="50" :page-info="listPageInfo['admin-appeals']" :request="api" path="/admin/appeals?state=PENDING" :session="token" :map-items="rows => rows.map(a => ({ ...a, _outcome: 'UPHOLD', _new_result: 'PRESENT', _result: '' }))" v-slot="{ pageItems }">
          <div v-for="a in pageItems" :key="'aap-' + a.id" class="gov-row">
            <p><b>{{ a.applicant_nickname || ('用户 #' + (a.applicant_id ?? '')) }}</b> <span class="activity-no">决定 #{{ a.decision_id }}</span> <span class="meta">（{{ a.decision_type || '—' }}）</span></p>
            <p class="meta">{{ a.reason }}</p>
            <p class="meta"><span class="nowrap">{{ fmtWeek(a.submitted_at) }}</span></p>
            <p v-if="a.accept_deadline_at || a.handle_deadline_at" class="meta">受理截止：<span class="nowrap">{{ fmtWeek(a.accept_deadline_at) }}</span>　处理截止：<span class="nowrap">{{ fmtWeek(a.handle_deadline_at) }}</span><span v-if="a.overdue" class="badge badge-full">已逾期</span><span v-if="(a.extended_workdays ?? 0) > 0" class="badge">已延期 {{ a.extended_workdays }} 个工作日</span></p>
            <PagedList v-if="(a.extensions || []).length" class="meta" :name="'admin-appeal-extensions-' + a.id" label="申诉延期记录" :items="a.extensions" v-slot="{ pageItems: extensionsPage }"><p v-for="ex in extensionsPage" :key="'ext-APPEAL-' + ex.id">延期 {{ ex.extend_workdays }} 个工作日：{{ ex.reason }}（<span class="nowrap">{{ fmtWeek(ex.created_at) }}</span>）</p></PagedList>
            <button class="ghost" @click="toggleDeadlineExt('APPEAL', a.id)">延期登记</button>
            <div v-if="adminExtKey === 'APPEAL-' + a.id" class="ban-impact">
              <label class="field-label">延期原因</label>
              <input v-model="adminExtForm.reason" maxlength="500" placeholder="必填" />
              <label class="field-label">延长工作日数</label>
              <input v-model.number="adminExtForm.days" type="number" min="1" max="30" />
              <button class="primary" :disabled="adminBusyKey === 'ext-APPEAL-' + a.id" @click="submitDeadlineExtension('APPEAL', a)">提交延期</button>
            </div>
            <select v-model="a._outcome" aria-label="复核结论"><option value="UPHOLD">维持原决定</option><option value="CORRECT">更正</option></select>
            <select v-if="a._outcome === 'CORRECT'" v-model="a._new_result" aria-label="更正后的出勤结果">
              <option value="PRESENT">到场</option><option value="ABSENT_VERIFIED">核实缺席</option><option value="EXEMPT">豁免</option><option value="UNVERIFIED">未核实</option>
            </select>
            <input v-model="a._result" maxlength="1000" placeholder="复核说明（可选）" />
            <button class="primary" :disabled="adminBusyKey === 'appeal-' + a.id" @click="reviewAppeal(a)">复核</button>
          </div>
          </PagedList>
          </div>
        </div>

        <div v-show="adminSub === 'admin-recovery'" id="admin-recovery" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">恢复申请队列</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-recovery'].count === 0 }">{{ adminSectionSummary['admin-recovery'].count }}</span></span>
          </h3>
          <div id="admin-recovery-content" class="admin-fold-content">
          <div v-if="adminResetCred" class="cred-box">
            <p><b>重置凭据（仅显示一次）</b></p>
            <p>对应申请 #{{ adminResetCred.reqId }}<span v-if="adminResetCred.account">（账号 {{ adminResetCred.account }}）</span></p>
            <p class="cred-value">{{ adminResetCred.credential }}</p>
            <p class="hint">请立即线下转交申请人<span v-if="adminResetCred.expires_at">，凭据于 <span class="nowrap">{{ fmtWeek(adminResetCred.expires_at) }}</span> 前有效</span>；关闭后无法再次查看。</p>
            <button class="ghost" @click="adminResetCred = null">已转交，关闭</button>
          </div>
          <p v-if="!adminData.recovery.length" class="meta">暂无待审核恢复申请。</p>
          <PagedList name="admin-recovery" label="恢复申请队列" :items="adminData.recovery" :page-size="50" :page-info="listPageInfo['admin-recovery']" :request="api" path="/admin/recovery?state=PENDING" :session="token" :map-items="rows => rows.map(r => ({ ...r, _note: '' }))" v-slot="{ pageItems }">
          <div v-for="r in pageItems" :key="'ar-' + r.id" class="gov-row">
            <p><b>{{ r.account }}</b>（{{ r.nickname }}） <span class="badge">{{ recoveryTypeText(r.request_type) }}</span></p>
            <p class="meta">联系方式：{{ r.contact || '—' }}</p>
            <p class="meta">{{ r.reason }}</p>
            <p class="meta"><span class="nowrap">{{ fmtWeek(r.applied_at) }}</span></p>
            <p v-if="r.accept_deadline_at || r.handle_deadline_at" class="meta">受理截止：<span class="nowrap">{{ fmtWeek(r.accept_deadline_at) }}</span>　处理截止：<span class="nowrap">{{ fmtWeek(r.handle_deadline_at) }}</span><span v-if="r.overdue" class="badge badge-full">已逾期</span><span v-if="(r.extended_workdays ?? 0) > 0" class="badge">已延期 {{ r.extended_workdays }} 个工作日</span></p>
            <PagedList v-if="(r.extensions || []).length" class="meta" :name="'admin-recovery-extensions-' + r.id" label="恢复申请延期记录" :items="r.extensions" v-slot="{ pageItems: extensionsPage }"><p v-for="ex in extensionsPage" :key="'ext-RECOVERY-' + ex.id">延期 {{ ex.extend_workdays }} 个工作日：{{ ex.reason }}（<span class="nowrap">{{ fmtWeek(ex.created_at) }}</span>）</p></PagedList>
            <button class="ghost" @click="toggleDeadlineExt('RECOVERY', r.id)">延期登记</button>
            <div v-if="adminExtKey === 'RECOVERY-' + r.id" class="ban-impact">
              <label class="field-label">延期原因</label>
              <input v-model="adminExtForm.reason" maxlength="500" placeholder="必填" />
              <label class="field-label">延长工作日数</label>
              <input v-model.number="adminExtForm.days" type="number" min="1" max="30" />
              <button class="primary" :disabled="adminBusyKey === 'ext-RECOVERY-' + r.id" @click="submitDeadlineExtension('RECOVERY', r)">提交延期</button>
            </div>
            <input v-model="r._note" maxlength="500" placeholder="审核备注" />
            <button class="primary" :disabled="adminBusyKey === 'recovery-' + r.id" @click="reviewRecovery(r, 'APPROVE')">批准</button>
            <button class="warn" :disabled="adminBusyKey === 'recovery-' + r.id" @click="reviewRecovery(r, 'REJECT')">驳回</button>
          </div>
          </PagedList>
          </div>
        </div>

        <div v-show="adminSub === 'admin-credit-reviews'" id="admin-credit-reviews" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">信用审查队列</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-credit-reviews'].count === 0 }">{{ adminSectionSummary['admin-credit-reviews'].count }}</span></span>
          </h3>
          <div id="admin-credit-reviews-content" class="admin-fold-content">
          <p v-if="!adminData.creditReviews.length" class="meta">暂无待处理信用审查。</p>
          <PagedList name="admin-credit-reviews" label="信用审查队列" :items="adminData.creditReviews" :page-size="50" :page-info="listPageInfo['admin-credit-reviews']" :request="api" path="/admin/credit-reviews?state=PENDING" :session="token" v-slot="{ pageItems }">
          <div v-for="cr in pageItems" :key="'cr-' + cr.id" class="gov-row">
            <p><b>{{ cr.nickname || ('用户 #' + (cr.user_id ?? '')) }}</b> <span class="badge">30 日缺席 {{ cr.absence_count ?? '—' }} 次</span></p>
            <p class="meta">窗口：<span class="nowrap">{{ fmtWeek(cr.window_start) }}</span> – <span class="nowrap">{{ fmtWeek(cr.window_end) }}</span></p>
            <p v-if="cr.accept_deadline_at || cr.handle_deadline_at" class="meta">受理截止：<span class="nowrap">{{ fmtWeek(cr.accept_deadline_at) }}</span>　处理截止：<span class="nowrap">{{ fmtWeek(cr.handle_deadline_at) }}</span><span v-if="cr.overdue" class="badge badge-full">已逾期</span><span v-if="(cr.extended_workdays ?? 0) > 0" class="badge">已延期 {{ cr.extended_workdays }} 个工作日</span></p>
            <PagedList v-if="(cr.extensions || []).length" class="meta" :name="'admin-credit-review-extensions-' + cr.id" label="信用审查延期记录" :items="cr.extensions" v-slot="{ pageItems: extensionsPage }"><p v-for="ex in extensionsPage" :key="'ext-CREDIT_REVIEW-' + ex.id">延期 {{ ex.extend_workdays }} 个工作日：{{ ex.reason }}（<span class="nowrap">{{ fmtWeek(ex.created_at) }}</span>）</p></PagedList>
            <button class="ghost" @click="toggleDeadlineExt('CREDIT_REVIEW', cr.id)">延期登记</button>
            <div v-if="adminExtKey === 'CREDIT_REVIEW-' + cr.id" class="ban-impact">
              <label class="field-label">延期原因</label>
              <input v-model="adminExtForm.reason" maxlength="500" placeholder="必填" />
              <label class="field-label">延长工作日数</label>
              <input v-model.number="adminExtForm.days" type="number" min="1" max="30" />
              <button class="primary" :disabled="adminBusyKey === 'ext-CREDIT_REVIEW-' + cr.id" @click="submitDeadlineExtension('CREDIT_REVIEW', cr)">提交延期</button>
            </div>
            <button class="ghost" :disabled="adminBusyKey === 'credit-' + cr.id" @click="handleCreditReview(cr, 'REVIEWED')">已审查</button>
            <button class="warn" :disabled="adminBusyKey === 'credit-' + cr.id" @click="handleCreditReview(cr, 'DISMISSED')">忽略</button>
          </div>
          </PagedList>
          </div>
        </div>

        <div v-show="adminSub === 'admin-bans-section'" id="admin-bans-section" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">封禁管理</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-bans-section'].count === 0 }">{{ adminSectionSummary['admin-bans-section'].count }}</span></span>
          </h3>
          <div id="admin-bans-content" class="admin-fold-content">
          <div class="dt-row">
            <input v-model="adminUserQuery" placeholder="按账号或昵称搜索用户" @keyup.enter="loadAdminUsers" />
            <button type="button" class="ghost tool-button" aria-label="搜索治理用户" title="搜索治理用户" @click="loadAdminUsers"><Search :size="20" :stroke-width="1.75" aria-hidden="true" /></button>
          </div>
          <!-- DEF-023：管理端用户筛选（状态 / 封禁 / 管理员，可组合）。 -->
          <div class="admin-filters">
            <label class="field-label" for="admin-user-status">账号状态</label>
            <select id="admin-user-status" v-model="adminUserStatusFilter">
              <option value="">全部</option><option value="ACTIVE">正常</option><option value="DISABLED">停用</option><option value="BANNED">封禁中</option>
            </select>
            <label class="field-label" for="admin-user-banned">封禁</label>
            <select id="admin-user-banned" v-model="adminUserBannedFilter">
              <option value="">全部</option><option value="true">封禁中</option><option value="false">未封禁</option>
            </select>
            <label class="field-label" for="admin-user-is-admin">管理员</label>
            <select id="admin-user-is-admin" v-model="adminUserIsAdminFilter">
              <option value="">全部</option><option value="true">是</option><option value="false">否</option>
            </select>
            <button type="button" class="ghost" @click="loadAdminUsers">筛选</button>
          </div>
          <p v-if="!adminData.users.length" class="meta">没有匹配的用户。</p>
          <PagedList name="admin-users" label="用户名单" :items="adminData.users" :page-size="50" :page-info="listPageInfo['admin-users']" :request="api" :path="adminUsersPath" :session="token" v-slot="{ pageItems }">
          <div v-for="u in pageItems" :key="'au-' + u.id" class="gov-row">
            <div class="admin-user-row">
              <span class="admin-user-name"><b>{{ u.account }}</b>（{{ u.nickname }}）</span>
              <span class="admin-user-meta"><span class="admin-user-badges"><span class="badge">信用 {{ u.credit_score ?? '—' }}</span><span v-if="u.is_admin" class="badge">管理员</span><span v-if="u.banned" class="badge badge-full">已封禁</span></span><span class="meta admin-user-id">#{{ u.id }}</span></span>
              <button class="ghost admin-user-action" @click="openAdminUserDetail(u)">{{ adminUserDetail?.user && String(adminUserDetail.user.id) === String(u.id) ? '收起详情' : '详情' }}</button>
              <button v-if="!u.banned" class="warn admin-user-action" @click="openBanImpact(u)">{{ adminBanTarget === u.id ? '收起封禁表单' : '封禁' }}</button>
            </div>
            <div v-if="adminBanTarget === u.id" class="ban-impact">
              <p v-if="adminBanImpactBusy" class="meta">正在加载影响范围…</p>
              <template v-else-if="adminBanImpact">
                <p class="meta">候补 {{ (adminBanImpact.waiting || []).length }} 项<span v-if="impactTitles(adminBanImpact.waiting)">：{{ impactTitles(adminBanImpact.waiting) }}</span></p>
                <p class="meta">待确认邀请 {{ (adminBanImpact.invited || []).length }} 项<span v-if="impactTitles(adminBanImpact.invited)">：{{ impactTitles(adminBanImpact.invited) }}</span></p>
                <p class="meta">未来正式报名 {{ (adminBanImpact.future_formal || []).length }} 项<span v-if="impactTitles(adminBanImpact.future_formal)">：{{ impactTitles(adminBanImpact.future_formal) }}</span></p>
                <p class="meta">进行中正式报名 {{ (adminBanImpact.running_formal || []).length }} 项<span v-if="impactTitles(adminBanImpact.running_formal)">：{{ impactTitles(adminBanImpact.running_formal) }}</span></p>
                <p class="meta">进行中的组队活动 {{ (adminBanImpact.organized_active || []).length }} 项<span v-if="impactTitles(adminBanImpact.organized_active)">：{{ impactTitles(adminBanImpact.organized_active) }}</span></p>
                <label class="field-label" for="ban-days">封禁天数（1–30）</label>
                <input id="ban-days" v-model.number="adminBanForm.days" type="number" min="1" max="30" />
                <label class="field-label" for="ban-reason">封禁原因</label>
                <input id="ban-reason" v-model="adminBanForm.reason" maxlength="500" placeholder="必填" />
                <label class="field-label" for="ban-future">未来活动</label>
                <select id="ban-future" v-model="adminBanForm.future_formal"><option value="REMOVE">移出（默认）</option><option value="KEEP">保留</option></select>
                <label class="field-label" for="ban-organized">进行中的组织活动</label>
                <select id="ban-organized" v-model="adminBanForm.organized"><option value="CANCEL">取消（默认）</option><option value="KEEP">保留</option></select>
                <button class="warn" :disabled="adminBusyKey === 'ban-' + u.id" @click="banUser(u)">确认封禁</button>
              </template>
            </div>
          </div>
          </PagedList>
          <!-- DEF-023：管理端用户详情（GET /admin/users/{id}，账号信息 / 组织的活动 / 参与记录 / 受限记录）。 -->
          <div v-if="adminUserDetailLoading" class="ban-impact"><p class="meta">正在读取用户详情…</p></div>
          <p v-else-if="adminUserDetailError" class="field-hint warn-hint" role="alert">{{ adminUserDetailError }}</p>
          <div v-else-if="adminUserDetail" class="card admin-user-detail">
            <h4>用户详情：{{ adminUserDetail.user.account }}（{{ adminUserDetail.user.nickname }}）</h4>
            <p class="meta">信用 {{ adminUserDetail.user.credit_score ?? '—' }} · {{ adminUserDetail.user.is_admin ? '管理员' : '普通用户' }}<span v-if="adminUserDetail.user.banned"> · 已封禁</span> · 注册 {{ fmtWeek(adminUserDetail.user.created_at) }}</p>
            <h5>组织的活动</h5>
            <p v-if="!adminUserDetail.organized.length" class="meta">暂无。</p>
            <p v-for="a in adminUserDetail.organized" :key="'aud-org-' + a.id" class="meta">{{ a.title }} · {{ fmtWeek(a.start_time) }} · {{ a.status }}<span v-if="a.delisted"> · 已下架</span></p>
            <h5>参与记录</h5>
            <p v-if="!adminUserDetail.participations.length" class="meta">暂无。</p>
            <p v-for="p in adminUserDetail.participations" :key="'aud-part-' + p.id" class="meta">{{ p.title }} · {{ fmtWeek(p.start_time) }} · {{ p.status }}</p>
            <h5>受限记录</h5>
            <p v-if="!adminUserDetail.restrictions.length" class="meta">暂无。</p>
            <p v-for="r in adminUserDetail.restrictions" :key="'aud-res-' + r.decision_id" class="meta">{{ r.reason }} · {{ fmtWeek(r.banned_at) }}<span v-if="r.lifted_at"> · 已于 {{ fmtWeek(r.lifted_at) }} 解除</span></p>
            <button class="ghost" @click="closeAdminUserDetail">收起详情</button>
          </div>
          <h4>封禁记录</h4>
          <p v-if="!adminData.bans.length" class="meta">暂无封禁记录。</p>
          <PagedList name="admin-bans" label="封禁记录" :items="adminData.bans" :page-size="50" :page-info="listPageInfo['admin-bans']" :request="api" path="/admin/bans" :session="token" :map-items="rows => rows.map(b => ({ ...b, _reason: '' }))" v-slot="{ pageItems }">
          <div v-for="b in pageItems" :key="'ab-' + b.user_id + '-' + b.banned_at" class="gov-row">
            <div class="admin-user-row">
              <span class="admin-user-name"><b>{{ b.account }}</b>（{{ b.nickname }}）</span>
              <span class="admin-user-badges"><span v-if="b.expired" class="badge">已过期</span><span v-if="b.lifted_at" class="badge">已解封</span><span v-else class="badge badge-full">生效中</span></span>
            </div>
            <p class="meta">原因：{{ b.reason }}　起：<span class="nowrap">{{ fmtWeek(b.banned_at) }}</span>　止：<span class="nowrap">{{ fmtWeek(b.expires_at) }}</span></p>
            <p v-if="b.review_deadline_at" class="meta">复核截止：<span class="nowrap">{{ fmtWeek(b.review_deadline_at) }}</span><span v-if="b.overdue" class="badge badge-full">已逾期</span></p>
            <template v-if="!b.lifted_at">
              <p v-if="b.failed_count" role="status">仍有 {{ b.failed_count }} 项处置失败，封禁已生效。</p>
              <button v-if="b.failed_count" class="warn" :disabled="!!adminBusyKey" @click="retryDecision(b.decision_id)">重试失败处置</button>
              <input v-model="b._reason" maxlength="500" placeholder="解封原因" />
              <button class="ghost" :disabled="adminBusyKey === 'unban-' + b.user_id" @click="unbanUser(b)">解封</button>
            </template>
            <p v-else class="meta">已于 <span class="nowrap">{{ fmtWeek(b.lifted_at) }}</span> 解封</p>
          </div>
          </PagedList>
          </div>
        </div>

        <div v-show="adminSub === 'admin-activities-section'" id="admin-activities-section" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">活动治理</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-activities-section'].count === 0 }">{{ adminSectionSummary['admin-activities-section'].count }}</span></span>
          </h3>
          <div id="admin-activities-content" class="admin-fold-content">
          <!-- DEF-023：管理端活动筛选（生命周期状态 / 下架状态，可组合）。 -->
          <div class="admin-filters">
            <label class="field-label" for="admin-act-status">活动状态</label>
            <select id="admin-act-status" v-model="adminActivityStatusFilter">
              <option value="">全部</option><option value="OPEN">报名开放</option><option value="READY">即将开始</option><option value="RUNNING">进行中</option><option value="ENDED">已结束</option><option value="CANCELLED">已取消</option>
            </select>
            <label class="field-label" for="admin-act-delisted">下架状态</label>
            <select id="admin-act-delisted" v-model="adminActivityDelistedFilter">
              <option value="">全部</option><option value="true">已下架</option><option value="false">未下架</option>
            </select>
            <button type="button" class="ghost" @click="loadAdminActivities">筛选</button>
          </div>
          <p v-if="!adminData.activities.length" class="meta">暂无活动。</p>
          <PagedList name="admin-activities" label="活动治理" :items="adminData.activities" :page-size="50" :page-info="listPageInfo['admin-activities']" :request="api" :path="adminActivitiesPath" :session="token" :map-items="rows => rows.map(a => ({ ...a, _reason: '' }))" v-slot="{ pageItems }">
          <div v-for="a in pageItems" :key="'ag-' + a.id" class="gov-row">
            <p><b>{{ a.title }}</b> <span class="activity-no">#{{ a.id }}</span> <span class="badge">{{ a.status }}</span><span v-if="a.delisted" class="badge badge-full">已下架</span></p>
            <p class="meta"><span class="nowrap">{{ fmtWeek(a.start_time) }}</span>　组织者：{{ a.organizer_name || '—' }}</p>
            <p v-if="a.delisted && a.failed_count" role="status">下架已生效，活动取消尚未完成。</p>
            <button v-if="a.delisted && a.failed_count" class="warn" :disabled="!!adminBusyKey" @click="retryDecision(a.delist_decision_id)">重试活动取消</button>
            <input v-model="a._reason" maxlength="500" :placeholder="a.delisted ? '恢复展示原因' : '下架原因'" />
            <button v-if="!a.delisted" class="warn" :disabled="adminBusyKey === 'act-' + a.id" @click="delistActivity(a)">下架</button>
            <button v-else class="ghost" :disabled="adminBusyKey === 'act-' + a.id" @click="relistActivity(a)">恢复展示</button>
            <button class="ghost" @click="toggleAdminAttendance(a)">{{ adminAttOpenId === a.id ? '收起出勤' : '出勤' }}</button>
            <!-- DG-ADM-01（2026-11-20）：出勤名单只读展示；组织者本人一行由管理员核对（SDD §6.9）。 -->
            <div v-if="adminAttOpenId === a.id" class="attendance-box paged-list" data-list="admin-attendance">
              <p v-if="adminAttLoading" class="meta">出勤名单加载中…</p>
              <p v-else-if="adminAttError" class="meta">{{ adminAttError }}</p>
              <template v-else>
                <p v-if="!adminAttRows.length" class="meta">暂无出勤记录。</p>
                <template v-for="r in adminAttRows" :key="'aat-' + (r.id ?? r.user_id)">
                  <div class="attendance-row">
                    <span><b>{{ r.nickname || ('用户 #' + (r.user_id ?? '—')) }}</b></span>
                    <span v-if="isAdminOrganizerRow(a, r)" class="badge">组织者本人 · 由管理员核对</span>
                    <span class="meta">出勤：{{ adminAttResultText(r) }}</span>
                    <span v-if="adminAttCheckinAt(r)" class="meta">签到 <span class="nowrap">{{ fmtWeek(adminAttCheckinAt(r)) }}</span></span>
                    <span class="meta">版本 {{ r.version ?? '—' }}</span>
                    <span class="badge">{{ r.finalized_at ? '已定版' : '未定版' }}</span>
                    <template v-if="isAdminOrganizerRow(a, r) && !r.finalized_at">
                      <select v-model="r._result" aria-label="组织者出勤结果">
                        <option value="PRESENT">到场</option><option value="ABSENT_VERIFIED">核实缺席</option>
                        <option value="EXEMPT">豁免</option><option value="UNVERIFIED">未核实</option>
                      </select>
                      <input v-model="r._evidence" maxlength="500" placeholder="核对依据" />
                      <button class="primary" :disabled="adminBusyKey === 'admin-att-org-' + a.id" @click="submitOrganizerAttendance(a)">管理员核对</button>
                    </template>
                  </div>
                  <p v-if="isAdminOrganizerRow(a, r) && r.finalized_at" class="meta">组织者出勤已定版，更正请走申诉复核</p>
                </template>
                <p v-if="adminAttRows.length && !adminAttRows.some(r => isAdminOrganizerRow(a, r))" class="meta">本页未显示组织者本人的出勤记录，可切换页码查找。</p>
                <p class="hint">非组织者成员的出勤更正由组织者核对或申诉复核处理，此处只核对组织者本人。</p>
              </template>
              <PaginationControls v-if="listPageInfo['admin-attendance'] && listPageInfo['admin-attendance'].total > listPageInfo['admin-attendance'].pageSize" label="管理员出勤名单" :page="listPageInfo['admin-attendance'].page" :pages="Math.ceil(listPageInfo['admin-attendance'].total / listPageInfo['admin-attendance'].pageSize)" :busy="adminAttLoading" @page="page => loadAdminAttendance(adminAttOpenId, adminAttSeq, page)" />
            </div>
          </div>
          </PagedList>
          </div>
        </div>

        <div v-show="adminSub === 'admin-admins-section'" id="admin-admins-section" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">管理员</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-admins-section'].count === 0 }">{{ adminSectionSummary['admin-admins-section'].count }}</span></span>
          </h3>
          <div id="admin-admins-content" class="admin-fold-content">
          <p v-if="!adminData.admins.length" class="meta">暂无管理员记录。</p>
          <PagedList name="admin-admins" label="管理员名单" :items="adminData.admins" v-slot="{ pageItems }">
          <div v-for="ad in pageItems" :key="'adm-' + ad.user_id" class="gov-row">
            <div class="admin-user-row">
              <span class="admin-user-name"><b>{{ ad.account }}</b>（{{ ad.nickname }}）</span>
              <span class="admin-user-meta"><span class="admin-user-badges"><span class="badge">{{ ad.enabled ? '启用' : '已停用' }}</span></span><span class="meta admin-user-id">#{{ ad.user_id }}</span></span>
              <button v-if="ad.enabled" class="warn admin-user-action" @click="revokeAdmin(ad)">撤销</button>
            </div>
          </div>
          </PagedList>
          <h4>任命管理员</h4>
          <input v-model="adminAppointForm.user_id" placeholder="用户 ID" />
          <input v-model="adminAppointForm.note" maxlength="500" placeholder="备注（可选）" />
          <button class="ghost" @click="appointAdmin">任命</button>
          </div>
        </div>

        <div v-show="adminSub === 'admin-actions'" id="admin-actions" class="card admin-section-anchor" tabindex="-1">
          <h3 class="admin-section-heading">
            <span class="admin-fold-toggle">
              <span class="admin-fold-title">治理审计</span><span class="badge" :class="{ 'admin-count-zero': adminSectionSummary['admin-actions'].count === 0 }">{{ adminSectionSummary['admin-actions'].count }}</span></span>
          </h3>
          <div id="admin-actions-content" class="admin-fold-content">
          <p v-if="!adminData.actions.length" class="meta">暂无审计记录。</p>
          <PagedList name="admin-actions" label="治理审计" :items="adminData.actions" :page-size="50" :page-info="listPageInfo['admin-actions']" :request="api" path="/admin/actions" :session="token" v-slot="{ pageItems }">
          <div v-for="ac in pageItems" :key="'act-' + ac.id" class="gov-row">
            <p><span class="nowrap">{{ fmtWeek(ac.created_at) }}</span>　<b>{{ adminActionText(ac.action) }}</b></p>
            <p class="meta">对象：{{ ac.target_type || '—' }} #{{ ac.target_id ?? '—' }}<span v-if="ac.reason">　理由：{{ ac.reason }}</span></p>
          </div>
          </PagedList>
          </div>
        </div>
      </div>
    </section>
</template>

<script setup>
import { ref } from 'vue'
import { usePageContext } from './pageContext.js'
import { Search } from 'lucide-vue-next'
import PagedList from '../components/PagedList.vue'
import PaginationControls from '../components/PaginationControls.vue'

const {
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
} = usePageContext('GovernancePage')

// 2026-12-12 拆页：9 个异类治理段改总览入口行进子页（原 SectionNav 锚点跳转 + 折叠堆叠取消），返回恢复滚动。
const adminSub = ref(null)
let adminScrollY = 0
function openAdminSub(id) {
  adminScrollY = window.scrollY
  adminSub.value = id
  if (adminCollapsed.value?.get(id)) toggleAdminSection(id)
  requestAnimationFrame(() => { window.scrollTo(0, 0); document.getElementById(id)?.focus({ preventScroll: true }) })
}
function closeAdminSub() { adminSub.value = null; requestAnimationFrame(() => { window.scrollTo(0, adminScrollY); document.getElementById('admin-overview')?.focus({ preventScroll: true }) }) }
</script>
