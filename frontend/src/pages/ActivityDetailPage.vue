<template>
  <section>
      <button v-if="!detailSub" class="ghost" @click="go(detailFrom)">← 返回{{ detailFrom === 'my' ? '我的活动' : '活动大厅' }}</button>
      <div v-if="detail && !detailSub" class="card detail-card simplified-detail">
        <div v-if="checkinBoxVisible" class="checkin-box checkin-prominent" aria-label="组织者签到码">
          <template v-if="checkinWindowOpen">
            <p class="info-line"><span class="info-label">签到码</span><b class="checkin-code">{{ checkinCode ? checkinCode.code : '加载中…' }}</b><span v-if="checkinCode" class="hint">{{ checkinSecondsLeft }} 秒后刷新</span></p>
            <p class="hint">请告知到场成员。签到码每 5 分钟自动轮换。</p>
          </template>
          <p v-else class="hint" role="status">{{ checkinWindowMessage }}</p>
        </div>
        <div class="card-head">
          <h3>详情：{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span> <span v-if="detail.category" class="badge">{{ detail.category }}</span> <span v-if="statusLabel(detail)" class="badge badge-full">{{ statusLabel(detail) }}</span></h3>
        </div>
        <!-- detail-20261129-facts：首屏摘要复用原有起止时间、地点，不新增业务字段。 -->
        <div class="detail-key-facts" aria-label="活动时间与地点">
          <p class="info-line" data-detail-fact="time"><span class="info-label">时间</span><b><span class="nowrap">{{ fmtWeek(detail.start_time) }}</span> – <span class="nowrap">{{ fmtWeek(detail.end_time) }}</span></b></p>
          <p class="info-line" data-detail-fact="location"><span class="info-label">地点</span><b>{{ detail.location }}</b></p>
          <p v-if="detailEndsLate(detail)" class="hint detail-late-reminder" data-detail-late>结束较晚，请留意返程时间与安全。</p>
        </div>
        <div class="card-cover detail-cover detail-cover-main"><img :src="coverImg(detail, { wide: true })" :class="{ 'sys-img': isSystemImage(coverImg(detail, { wide: true })) }" alt="" /></div>
        <p v-if="detail.description" class="detail-desc-excerpt">{{ detail.description }}</p>
        <!-- 2026-11-17：行动卡——状态、名额、截止倒计时与主操作收进同一区域（设计说明书 §6.4.1） -->
        <section class="signup-card" aria-label="活动报名概览">
          <h4 class="detail-section-title">报名与签到</h4>
          <div class="signup-summary">
            <div class="signup-summary-item signup-summary-status" data-signup-section="activity-status">
              <span class="signup-label">活动状态</span>
              <span class="signup-summary-value"><span class="badge badge-full">{{ statusLabel(detail) || '报名开放' }}</span></span>
            </div>
            <div class="signup-summary-item signup-summary-deadline" data-signup-section="deadline">
              <span class="signup-label">报名截止</span>
              <strong class="signup-summary-value">{{ deadlineHumanPoint(detail) }}</strong>
              <span v-if="deadlineCountdown(detail)" class="signup-summary-countdown" :class="deadlineUrgency(detail)">{{ deadlineCountdown(detail) }}</span>
              <span v-else-if="deadlinePassed(detail)" class="signup-summary-countdown expired">已截止</span>
              <span v-if="deadlineGapText(detail)" class="signup-summary-countdown deadline-gap">{{ deadlineGapText(detail) }}</span>
            </div>
            <div class="signup-summary-item signup-summary-capacity" data-signup-section="capacity">
              <span class="signup-label">名额</span>
              <div class="signup-cap-summary">
                <span v-if="!['CANCELLED', 'ENDED'].includes(detail.status) && detail.formal !== undefined && detail.formal !== null && detail.capacity" class="cap-ring-wrap cap-ring-wrap-lg" role="img" :aria-label="'还剩 ' + remainingSeats(detail) + ' 个名额'">
                  <canvas class="cap-ring cap-ring-lg" width="144" height="144"
                    :data-ring-key="'detail:' + detail.id"
                    :data-formal="detail.formal" :data-cap="detail.capacity" :data-remaining="remainingSeats(detail)" :data-cat="detail.category"
                    aria-hidden="true"></canvas>
                  <span class="cap-ring-number" aria-hidden="true">{{ remainingSeats(detail) }}</span>
                </span>
                <div class="signup-cap-text">
                  <p v-if="['CANCELLED', 'ENDED'].includes(detail.status)" class="signup-cap-ended">{{ detail.status === 'CANCELLED' ? '活动已取消' : '活动已结束' }}</p>
                  <p v-else class="signup-cap-num">
                    <span v-if="scarceSeats(detail)" class="badge badge-accent">仅剩 {{ remainingSeats(detail) }} 个名额</span>
                    <span v-else>还剩 {{ remainingSeats(detail) }} 个名额</span>
                  </p>
                  <p class="signup-cap-sub">正式 {{ detail.formal ?? 0 }} / 容量 {{ detail.capacity ?? 0 }} · 候补 {{ detail.waiting ?? 0 }} 人</p>
                </div>
                <details class="capacity-term-help">
                  <summary aria-label="查看名额术语解释" title="查看名额术语解释">?</summary>
                  <div class="capacity-term-popover">
                    <p><b>正式成员：</b>已占一个名额，可以参加活动。</p>
                    <p><b>候补：</b>名额满了，先排队；有人退出时按顺序递补。</p>
                    <p><b>递补：</b>有人退出空出名额时，按候补顺序邀请下一位参加。</p>
                    <p><b>预留：</b>已发出递补邀请、等对方确认的名额；对方确认后转为正式，过期（2 分钟内未确认）则顺延给下一位候补。</p>
                  </div>
                </details>
              </div>
            </div>
            <div class="signup-summary-item signup-summary-membership" data-signup-section="membership">
              <span class="signup-label">报名状态</span>
              <strong v-if="detail.my_status === 'EXPIRED'" class="signup-summary-value signup-result-value">{{ expiredStatusText(detail) }}</strong>
              <strong v-else-if="detail.my_status === 'WITHDRAWN' && !isQueuedWithdrawDetail(detail)" class="signup-summary-value">已退出</strong>
              <strong v-else-if="detailActionState === 'signup'" class="signup-summary-value">尚未报名</strong>
              <strong v-else-if="detailActionState === 'formal'" class="signup-summary-value">✓ 已报名</strong>
              <strong v-else-if="detailActionState === 'waiting'" class="signup-summary-value">候补中</strong>
              <strong v-else-if="detailActionState === 'invited'" class="signup-summary-value">待确认</strong>
              <strong v-else class="signup-summary-value signup-result-value">{{ signupTerminalText(detail) }}</strong>
            </div>
          </div>
          <div class="signup-action-heading" data-signup-section="action"><span class="signup-label">下一步操作</span></div>
          <div class="signup-cols">
            <div class="signup-main">

              <!-- 态 1/2/3：未报名且可报名（报名 / 加入候补；组织者报名占正式名额） -->
              <template v-if="detailActionState === 'signup'">
                <div class="signup-actions">
                  <button class="primary" :disabled="signupPending || signupBusy || resignupBusy" :aria-busy="signupPending || signupBusy || resignupBusy" @click="requestSignup(detail)">{{ joinsQueue(detail) && (signupPending || signupBusy || resignupBusy) ? '加入候补中…' : signupPending ? '等待确认…' : (signupBusy || resignupBusy) ? '正在报名…' : (joinsQueue(detail) ? '加入候补' : '报名') }}</button>
                </div>
                <p v-if="detail.roster" class="signup-hint">组织者报名将占用一个正式名额。</p>
                <p v-else-if="joinsQueue(detail)" class="signup-hint">{{ isFull(detail) ? '名额已满' : '已有候补队列，空缺按原队列顺序递补' }}，加入候补后按报名顺序排队；收到递补邀请后请在 2 分钟内确认，超时顺延给下一位。</p>
                <p v-else class="signup-hint">报名后组织者仅能看到你的昵称，不会索要或公开你的联系方式。</p>
              </template>

              <!-- 态 4/5：已报名（进行中时签到行作第二操作行） -->
              <template v-else-if="detailActionState === 'formal'">
                <div class="signup-actions">
                  <p v-if="detail.my_checkin" class="signup-hint">已签到 {{ fmtWeek(detail.my_checkin.checkin_at) }}</p>
                  <button v-else-if="checkinWindowOpen" class="primary" @click="doCheckin(detail)">签到</button>
                  <p v-else class="signup-hint" role="status">{{ checkinWindowMessage }}</p>
                </div>
                <div v-if="detail.participation_id && !activityStarted(detail)" class="signup-actions">
                  <button class="warn" :disabled="participationLocked(detail.participation_id, detail.activity_id || detail.id)" @click="requestWithdraw(detail.participation_id, detail.activity_id || detail.id, detail.title)">退出活动</button>
                </div>
                <div v-if="acceptSuccess && String(acceptSuccess.activityId) === String(detail.activity_id || detail.id)" class="signup-actions"><button class="ghost" @click="goSignedFromAccept()">查看我报名的活动</button></div>
              </template>

              <!-- 态 6：候补中 -->
              <template v-else-if="detailActionState === 'waiting'">
                <div class="status-card status-card-waiting">
                  <p class="status-card-title">候补中<span v-if="detail.my_rank"> · 第 {{ detail.my_rank }} 名（前面还有 {{ Math.max(0, detail.my_rank - 1) }} 人）</span></p>
                </div>
                <div class="signup-actions">
                  <button v-if="detail.participation_id" class="warn" :disabled="participationLocked(detail.participation_id, detail.activity_id || detail.id)" @click="requestWithdraw(detail.participation_id, detail.activity_id || detail.id, detail.title)">放弃候补</button>
                  <button class="ghost" @click="viewMyWaiting">查看我的候补</button>
                </div>
                <p class="signup-hint">有人退出时按顺序递补，你会收到通知。</p>
              </template>

              <!-- 态 7：待确认（递补邀请；倒计时归零切「邀请已过期」） -->
              <template v-else-if="detailActionState === 'invited'">
                <div class="status-card status-card-invited">
                  <p class="status-card-title">{{ inviteSecondsLeft(detail.invitation_expires_at) === null ? '邀请已过期' : '待确认' }}</p>
                  <p v-if="inviteSecondsLeft(detail.invitation_expires_at) !== undefined && inviteSecondsLeft(detail.invitation_expires_at) !== null" class="status-card-sub">剩余 {{ inviteRemainText(detail.invitation_expires_at) }}，请在 {{ fmtWeek(detail.invitation_expires_at) }} 前确认</p>
                </div>
                <template v-if="detail.invitation_id && inviteSecondsLeft(detail.invitation_expires_at) !== null">
                  <div class="signup-actions">
                    <button class="primary" :disabled="invitationLocked(detail.invitation_id)" @click="accept(detail.invitation_id, { activityId: detail.activity_id || detail.id, title: detail.title })">接受递补</button>
                    <button class="warn" :disabled="invitationLocked(detail.invitation_id)" @click="requestReject(detail.invitation_id)">拒绝递补</button>
                  </div>
                  <p class="signup-hint">拒绝后将退出候补队列，如需再排队请重新报名。</p>
                </template>
                <p v-else-if="inviteSecondsLeft(detail.invitation_expires_at) === null" class="signup-hint">名额将顺延给下一位候补，如需参加请重新报名。</p>
              </template>

              <!-- 态 9-13：终态句保留在本人报名状态处，此处只提供后续操作。 -->
              <template v-else-if="detailActionState === 'terminal'">
                <div class="signup-terminal">
                  <button class="ghost signup-terminal-link" @click="go(detailFrom)">看看其他活动 →</button>
                </div>
              </template>
            </div>
          </div>
        </section>
        <p v-if="signupError" class="field-hint warn-hint" role="alert">{{ signupError }} <button v-if="detailActionState === 'signup'" class="ghost" :disabled="signupLocked" @click="retrySignup">重试</button></p>
        <div v-if="detailReadError || membershipNotice" class="load-error" role="status"><p>{{ detailReadError || membershipNotice.text }}</p><button class="ghost" :disabled="detailRefreshing" @click="refreshCurrentDetail(detail.activity_id || detail.id)">重新查询状态</button></div>

        <!-- 2026-12-12 用户要求：次要功能不堆叠折叠，改入口行点击进子页（iOS 分组列表式）。 -->
        <nav class="detail-entry-list" aria-label="活动更多信息">
          <button v-if="detail.my_removal" type="button" class="detail-entry detail-entry-alert" @click="openSub('removal')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3"/><path d="M12 9v4"/><path d="M12 17h.01"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">移出决定与申诉</span><span class="detail-entry-sub">{{ removalSummary }}</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button type="button" class="detail-entry" @click="openSub('intro')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><path d="M12 16v-4"/><path d="M12 8h.01"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">活动介绍与参与条件</span><span class="detail-entry-sub">{{ introSummary }}</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button type="button" class="detail-entry" @click="openSub('organizer')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">组织者信息</span><span class="detail-entry-sub">{{ organizerSummary }}</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button v-if="user && detail.status === 'ENDED' && detail.my_attendance" type="button" class="detail-entry" @click="openSub('eval')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.123 2.123 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.123 2.123 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.122 2.122 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.122 2.122 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.122 2.122 0 0 0 1.597-1.16z"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">出勤与评价</span><span class="detail-entry-sub">{{ evalSummary }}</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button v-if="detail.roster" type="button" class="detail-entry" @click="openSub('manage')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><line x1="4" x2="4" y1="21" y2="14"/><line x1="4" x2="4" y1="10" y2="3"/><line x1="12" x2="12" y1="21" y2="12"/><line x1="12" x2="12" y1="8" y2="3"/><line x1="20" x2="20" y1="21" y2="16"/><line x1="20" x2="20" y1="12" y2="3"/><line x1="2" x2="6" y1="14" y2="14"/><line x1="10" x2="14" y1="8" y2="8"/><line x1="18" x2="22" y1="16" y2="16"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">组织者管理</span><span class="detail-entry-sub">{{ manageSummary }}</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button v-if="user && !detail.roster" type="button" class="detail-entry" @click="openSub('messages')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M7.9 20A9 9 0 1 0 4 16.1L2 22Z"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">留言与回复</span><span class="detail-entry-sub">{{ messagesSummary }}</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button v-if="user && detail.participation_id" type="button" class="detail-entry" @click="openSub('history')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/><path d="M12 7v5l4 2"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">我的参与记录</span><span class="detail-entry-sub">仅自己可见</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button type="button" class="detail-entry" @click="openSub('terms')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 7v14"/><path d="M3 18a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h5a4 4 0 0 1 4 4 4 4 0 0 1 4-4h5a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1h-6a3 3 0 0 0-3 3 3 3 0 0 0-3-3z"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">术语解释</span><span class="detail-entry-sub">候补 / 递补 / 预留 / 正式成员</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
          <button v-if="user && !detail.roster" type="button" class="detail-entry" @click="openSub('report')">
            <span class="detail-entry-ico" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z"/><line x1="4" x2="4" y1="22" y2="15"/></svg></span>
            <span class="detail-entry-main"><span class="detail-entry-title">举报</span><span class="detail-entry-sub">举报活动或组织者</span></span>
            <span class="detail-entry-chev" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></span>
          </button>
        </nav>
      </div>
      <div v-if="detail && detailSub === 'removal'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>移出决定与申诉</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
          <p class="info-line"><span class="info-label">移出原因</span>{{ detail.my_removal.reason || '—' }}</p>
          <p class="info-line"><span class="info-label">决定时间</span>{{ fmtWeek(detail.my_removal.decided_at) }}</p>
          <p v-if="detail.my_removal.appeal_until" class="info-line"><span class="info-label">申诉截止</span>{{ fmtWeek(detail.my_removal.appeal_until) }}</p>
          <p v-if="detail.my_removal.appeal_id" class="info-line"><span class="info-label">申诉状态</span>{{ appealStateText(detail.my_removal.appeal_status) }}</p>
          <template v-else-if="detail.my_removal.can_appeal">
            <p class="hint">你已被移出本活动。如有异议，可在申诉截止前提交申诉，管理员复核后会通知你。</p>
            <label class="field-label" for="removal-appeal-reason">申诉理由</label>
            <textarea id="removal-appeal-reason" v-model="removalAppealReason" rows="3" maxlength="2000" placeholder="说明申诉理由，如已提前说明集合情况，请求复核组织者的移出决定"></textarea>
            <button class="primary" :disabled="removalAppealBusy || !removalAppealReason.trim()" @click="submitRemovalAppeal">{{ removalAppealBusy ? '提交中…' : '提交移出申诉' }}</button>
            <p v-if="removalAppealError" class="field-hint warn-hint" role="alert">{{ removalAppealError }}</p>
          </template>
          <p v-else class="hint">申诉期已过，不可再申诉。</p>
      </div>
      <div v-if="detail && detailSub === 'intro'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>活动介绍与参与条件</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>

        <p v-if="detail.description" class="info-line"><span class="info-label">介绍</span>{{ detail.description }}</p>
        <p v-if="detail.conditions" class="info-line"><span class="info-label">条件</span>{{ detail.conditions }}</p>
        <!-- 任务 13（2026-11-20）：条件行下的通用兜底指引，不针对具体活动类型写死。 -->
        <p v-if="!detail.roster && hasRealConditions(detail)" class="hint condition-fallback">装备、水平等拿不准的，可在下方留言问组织者（仅组织者可见）。</p>
        <p class="info-line"><span class="info-label">时间</span><b><span class="nowrap">{{ fmtWeek(detail.start_time) }}</span> – <span class="nowrap">{{ fmtWeek(detail.end_time) }}</span></b><span v-if="durationText(detail)">　{{ durationText(detail) }}</span></p>
        <p class="info-line"><span class="info-label">形式</span><b>单次活动</b></p>
        <p class="info-line"><span class="info-label">地点</span><b>{{ detail.location }}</b></p>
        <p class="hint detail-change-notice">时间如有变动或取消会第一时间通知你。</p>
      </div>
      <div v-if="detail && detailSub === 'organizer'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>组织者信息</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
          <p class="info-line"><span class="info-label">组织者</span><b>{{ detail.organizer_name }}</b></p>
        <p v-if="detail.evaluation_summary && detail.evaluation_summary.count > 0" class="info-line"><span class="info-label">评价</span><b>★ {{ detail.evaluation_summary.avg_score ?? '—' }} 分 · {{ detail.evaluation_summary.count }} 人评价</b></p>
      </div>
      <div v-if="detail && detailSub === 'eval'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>出勤与评价</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
          <p class="info-line"><span class="info-label">出勤</span><b>{{ attResultLabel(detail.my_attendance.result) }}<span v-if="detail.my_attendance.finalized_at">（已定版）</span><span v-else-if="detail.my_attendance.result === 'UNVERIFIED'">（待组织者核对）</span></b></p>
          <template v-if="detail.my_attendance.result === 'PRESENT'">
            <p class="info-line"><span class="info-label">评分</span>
              <button v-for="n in 5" :key="'star-' + n" class="ghost star-btn" :class="{ active: n <= evalForm.rating }" @click="evalForm.rating = n">{{ n <= evalForm.rating ? '★' : '☆' }}</button>
              <span class="hint">当前 {{ evalForm.rating }} 分</span>
            </p>
            <textarea v-model="evalForm.content" maxlength="500" rows="3" placeholder="说说这次活动的体验（可选，500 字内）"></textarea>
            <button class="primary" :disabled="evalBusy" @click="submitEvaluation(detail)">{{ evalBusy ? '提交中…' : (detail.my_evaluation ? '修改评价' : '提交评价') }}</button>
          </template>
          <p v-else class="hint">出勤结果为到场后可评价</p>
          <div v-if="detail.my_attendance.finalized_at" class="appeal-box">
            <p class="info-line"><span class="info-label">出勤申诉</span><span class="hint">出勤结果已定版，如有异议可提交申诉，管理员复核后会通知你。</span></p>
            <textarea v-model="appealForm.reason" rows="2" maxlength="2000" placeholder="说明申诉理由，如已签到却被记为缺席"></textarea>
            <button class="ghost" :disabled="appealBusy" @click="submitAttendanceAppeal(detail)">{{ appealBusy ? '提交中…' : '提交出勤申诉' }}</button>
          </div>
      </div>
      <div v-if="detail && detailSub === 'manage'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>组织者管理</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
          <div class="organizer-summary">
            <span>正式 {{ detail.formal ?? 0 }} 人</span>
            <span>候补 {{ detail.waiting ?? 0 }} 人</span>
            <span>待确认 {{ detailRosterState?.sections?.INVITED?.total ?? (detail.pending_invitations || []).length }} 人</span>
          </div>
          <button type="button" class="ghost" @click="openRoster(detail.activity_id || detail.id)">{{ detail.status === 'ENDED' ? '查看名单与出勤核对' : '查看名单与留言' }}</button>
          <div v-if="detail.status === 'OPEN'" class="organizer-actions">
            <button class="ghost" :disabled="deadlinePassed(detail)" @click="openActivityEditor(detail)">编辑活动</button>
            <button v-if="!deadlinePassed(detail)" class="ghost" @click="openReschedule(detail)">修改时间</button>
            <button v-else class="ghost" disabled>已过截止，不可编辑</button>
          </div>
          <ActivityEditor v-if="activityEditId && String(activityEditId) === String(detail.activity_id || detail.id)" :key="'full-' + activityEditId + '-' + token" :activity="detail" :editable="detail.status === 'OPEN' && !deadlinePassed(detail)" :session="token" :request="api" :save="saveActivityEdit" :clock="calibratedNow" @close="activityEditId = null" @saved="onActivityEdited" />
          <ActivityEditor v-if="rescheduleOpen && String(rescheduleForm.activityId) === String(detail.activity_id || detail.id)" :key="'time-' + rescheduleForm.activityId + '-' + token" :activity="detail" :editable="detail.status === 'OPEN' && !deadlinePassed(detail)" time-only :session="token" :request="api" :save="saveActivityEdit" :clock="calibratedNow" @close="rescheduleOpen = false" @saved="onActivityEdited" />
          <div v-if="detail.status !== 'CANCELLED'" class="cover-field edit-cover">
            <h4>活动封面</h4>
            <div class="cover-picker">
              <button type="button" class="cover-option" :class="{ active: editCoverChoice === 'default' }" :aria-pressed="editCoverChoice === 'default'" @click="editCoverChoice = 'default'">
                <span class="cover-option-title">默认</span>
                <span class="cover-option-desc">系统按活动自动轮换封面</span>
              </button>
              <button type="button" class="cover-option" :class="{ active: editCoverChoice === 'gallery' }" :aria-pressed="editCoverChoice === 'gallery'" @click="chooseEditGalleryCover()">
                <span class="cover-option-title">图库</span>
                <span class="cover-option-desc">从 12 张场景封面里选</span>
              </button>
              <button type="button" class="cover-option" :class="{ active: editCoverChoice === 'upload' }" :aria-pressed="editCoverChoice === 'upload'" @click="editCoverChoice = 'upload'">
                <span class="cover-option-title">上传</span>
                <span class="cover-option-desc">用自己的图片</span>
              </button>
            </div>
            <div v-if="editCoverChoice === 'gallery'" class="cover-thumbs">
              <button v-for="cover in COVER_GALLERY" :key="'edit-cover-g-' + cover.n" type="button" class="cover-thumb"
                :class="{ active: editCoverGallery === '/img/cover-' + cover.n + '.webp' }"
                :aria-pressed="editCoverGallery === '/img/cover-' + cover.n + '.webp'"
                @click="editCoverGallery = '/img/cover-' + cover.n + '.webp'">
                <img class="sys-img" :src="displayCover('/img/cover-' + cover.n + '.webp')" alt="" loading="lazy" />
                <span>{{ cover.label }}</span>
              </button>
            </div>
            <div v-if="editCoverChoice === 'upload'" class="cover-upload">
              <input type="file" accept="image/*" @change="onEditCoverFile" />
              <span v-if="editCoverUploading" class="field-hint">上传中…</span>
            </div>
            <div class="cover-preview">
              <img :src="displayCover(editSelectedCover || '/img/cover-1.webp')" :class="{ 'sys-img': isSystemImage(editSelectedCover || '/img/cover-1.webp') }" alt="封面预览" />
              <span v-if="editCoverChoice === 'default'" class="field-hint">默认轮换（示例）</span>
            </div>
            <button class="primary" :disabled="editCoverBusy || editCoverUploading" @click="saveEditCover(detail.activity_id || detail.id)">{{ editCoverBusy ? '保存中…' : '保存封面' }}</button>
            <span v-if="editCoverError" class="field-hint warn-hint">{{ editCoverError }}</span>
          </div>
          <div v-if="canCancelActivity(detail)" class="organizer-danger">
            <button class="warn" :disabled="actLocked('act-' + detail.id) || cardActionLocked(detail.activity_id || detail.id)" @click="cancelActivity(detail.id)">取消活动</button>
          </div>
      </div>
      <div v-if="detail && detailSub === 'messages'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>留言与回复</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
        <div v-if="detail.status !== 'CANCELLED' && detail.status !== 'ENDED'" class="message-box">
          <label class="field-label" for="message-draft">问组织者</label>
          <textarea id="message-draft" v-model="messageDraft" placeholder="如：请问有什么需要注意的吗？" maxlength="200" rows="3"></textarea>
          <button class="ghost" @click="sendMessage(detail.activity_id || detail.id)">发送留言</button>
          <p class="hint">留言仅组织者可见，不公开联系方式。</p>
          <p class="hint message-reply-reminder">组织者回复后会在通知里提醒你。</p>
        </div>
        <!-- 任务 4（2026-11-18）：留言加载失败不再静默显示为空。 -->
        <p v-if="myMessagesError && !detail.roster" class="field-hint warn-hint">留言加载失败，请稍后重试 <button class="ghost" @click="loadMyMessages(detail.activity_id || detail.id)">重试</button></p>
        <div v-if="myMessages.length && !detail.roster" class="my-messages">
          <h4>我发过的留言</h4>
          <PagedList name="my-messages" label="我发过的留言" :items="myMessages" :reset-key="detail.activity_id || detail.id" v-slot="{ pageItems }">
          <div v-for="m in pageItems" :key="'mm-' + m.id" class="message-item">
            <p><span class="nowrap">{{ fmtWeek(m.created_at) }}</span></p>
            <p>{{ m.content }}</p>
            <p v-if="m.reply" class="hint">组织者回复（{{ fmtWeek(m.reply.created_at) }}）：{{ m.reply.content }}</p>
            <p v-else class="hint">组织者尚未回复</p>
          </div>
          </PagedList>
        </div>
      </div>
      <div v-if="detail && detailSub === 'history'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>我的参与记录</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
          <p class="hint">以下为历史事件，当前状态以本页状态区为准。</p>
          <p v-if="partHistory.loading" role="status">正在读取参与记录…</p>
          <div v-else-if="partHistory.error" role="alert"><p>{{ partHistory.error }}</p><button type="button" class="ghost" @click="loadPartHistory">重试读取记录</button></div>
          <PagedList v-else-if="partHistory.items.length" name="part-history" label="本人参与事件" :items="partHistory.items" :reset-key="partHistory.pid" v-slot="{ pageItems, startIndex }">
          <ol :start="startIndex + 1">
            <li v-for="event in pageItems" :key="event.id">
              <p><strong>{{ partEventTitle(event) }}</strong> · {{ fmtWeek(event.created_at) }}</p>
              <p v-if="partEventTransition(event)" class="meta">{{ partEventTransition(event) }}</p>
              <p v-if="partEventDetail(event)" class="hint">{{ partEventDetail(event) }}</p>
            </li>
          </ol>
          </PagedList>
          <p v-else-if="partHistory.loaded">暂无参与事件记录。</p>
      </div>
      <div v-if="detail && detailSub === 'terms'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>术语解释</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
          <p class="hint">正式成员：已占一个名额，可以参加活动。</p>
          <p class="hint">候补：名额满了，先排队；有人退出时按顺序递补。</p>
          <p class="hint">递补：有人退出空出名额时，按候补顺序邀请下一位参加。</p>
          <p class="hint">预留：已发出递补邀请、等对方确认的名额；对方确认后转为正式，过期（2 分钟内未确认）则顺延给下一位候补。</p>
      </div>
      <div v-if="detail && detailSub === 'report'" class="card detail-card detail-subpage">
        <button class="ghost" @click="closeSub">← 返回活动详情</button>
        <div class="card-head detail-sub-head">
          <h3>举报</h3>
          <p class="hint detail-sub-context">{{ detail.title }} <span class="activity-no">#{{ detail.activity_id || detail.id }}</span></p>
        </div>
        <div v-if="user && !detail.roster" id="report-box" class="report-box">
          <template>
            <h4>举报</h4>
            <p class="hint">当前举报对象：<b>{{ complaintTarget === 'organizer' ? ('组织者「' + (detail.organizer_name || '') + '」') : ('活动「' + detail.title + '」') }}</b></p>
            <p>
              <button class="ghost" @click="complaintTarget = complaintTarget === 'organizer' ? 'activity' : 'organizer'">改为{{ complaintTarget === 'organizer' ? '举报活动' : '举报组织者' }}</button>
            </p>
            <label class="field-label" for="complaint-category">举报类别</label>
            <select id="complaint-category" v-model="complaintForm.category">
              <option value="">请选择</option>
              <option>违规内容</option><option>人身攻击</option><option>虚假信息</option><option>其他</option>
            </select>
            <label class="field-label" for="complaint-reason">举报理由</label>
            <textarea id="complaint-reason" v-model="complaintForm.reason" rows="3" maxlength="2000" placeholder="请描述具体问题，便于管理员核实"></textarea>
            <button class="primary" :disabled="complaintBusy" @click="submitComplaint">{{ complaintBusy ? '提交中…' : '提交举报' }}</button>
            <p class="hint">举报内容仅管理员可见，请勿在公共留言中填写联系方式。</p>
            <button class="ghost" @click="closeSub">返回活动详情</button>
          </template>
        </div>
      </div>
    </section>
</template>
<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { usePageContext } from './pageContext.js'
import { parseShanghai } from '../utils/time.js'
import { appealStateText } from '../utils/statusLabels.js'
import ActivityEditor from '../components/ActivityEditor.vue'
import PagedList from '../components/PagedList.vue'

const { openRoster } = usePageContext('MyActivitiesPage')

const {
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
} = usePageContext('ActivityDetailPage')

const checkinClock = ref(calibratedNow())
const checkinTimer = setInterval(() => { checkinClock.value = calibratedNow() }, 1000)
const checkinClose = computed(() => Math.min(parseShanghai(detail.value?.start_time) + 30 * 60000, parseShanghai(detail.value?.end_time)))
// ST-11-08：签到窗为半开区间 [start-15m, min(start+30m, end))，OPEN/READY/RUNNING 均可；
// 组织者签到码区自窗开启前 15 分钟起可见，窗外显示未开放/已结束，活动结束（ENDED）后隐藏。
const checkinWindowOpen = computed(() => detail.value
  && ['OPEN', 'READY', 'RUNNING'].includes(detail.value.status)
  && checkinClock.value >= parseShanghai(detail.value.start_time) - 15 * 60000
  && checkinClock.value < checkinClose.value)
const checkinBoxVisible = computed(() => {
  const d = detail.value
  if (!d?.roster || !['OPEN', 'READY', 'RUNNING'].includes(d.status)) return false
  return checkinClock.value >= parseShanghai(d.start_time) - 15 * 60000
})
const checkinWindowMessage = computed(() => detail.value?.status === 'ENDED' || checkinClock.value >= checkinClose.value
  ? '签到时间已结束。' : '签到尚未开放。')
// DEF-006：本人移出申诉（POST /appeals，decision_id 为移出决定号；提交后刷新详情看申诉状态）。
const removalAppealReason = ref('')
const removalAppealBusy = ref(false)
const removalAppealError = ref('')
async function submitRemovalAppeal() {
  const removal = detail.value?.my_removal
  if (!removal || removalAppealBusy.value || !removalAppealReason.value.trim()) return
  removalAppealBusy.value = true
  removalAppealError.value = ''
  try {
    await api('/appeals', 'POST', { decision_id: removal.decision_id, reason: removalAppealReason.value.trim() })
    removalAppealReason.value = ''
    await refreshCurrentDetail(detail.value.activity_id || detail.value.id)
  } catch (e) { removalAppealError.value = (e && e.message) || '提交失败，请重试' }
  finally { removalAppealBusy.value = false }
}

// 2026-12-12 用户要求：次要功能拆独立子页（详情页内本地状态，详情数据/草稿不丢，返回恢复滚动）。
// 不新增 App view 值：go() 会清编辑草稿并废弃在途详情响应，子页与详情共享 detail 对象，本地状态更稳。
const detailSub = ref(null)
let detailScrollY = 0
function openSub(name) {
  detailScrollY = window.scrollY
  detailSub.value = name
  if (name === 'history' && !partHistory.value.loaded && !partHistory.value.loading) void loadPartHistory()
  requestAnimationFrame(() => window.scrollTo(0, 0))
}
function closeSub() {
  detailSub.value = null
  requestAnimationFrame(() => window.scrollTo(0, detailScrollY))
}
watch(() => detail.value?.activity_id || detail.value?.id, () => { detailSub.value = null })
const removalSummary = computed(() => {
  const r = detail.value?.my_removal
  if (!r) return ''
  if (r.appeal_id) return '申诉' + appealStateText(r.appeal_status)
  if (r.can_appeal) return r.appeal_until ? '可申诉 · 截止 ' + fmtWeek(r.appeal_until) : '可提交申诉'
  return '申诉期已过'
})
const introSummary = computed(() => detail.value?.conditions ? '含参与条件' : '介绍与时间地点')
const organizerSummary = computed(() => {
  const d = detail.value
  if (!d) return ''
  const ev = d.evaluation_summary
  return (d.organizer_name || '') + (ev && ev.count > 0 ? ' · ★ ' + (ev.avg_score ?? '—') + ' 分（' + ev.count + ' 人评价）' : '')
})
const evalSummary = computed(() => {
  const d = detail.value
  if (!d?.my_attendance) return ''
  const base = '出勤：' + attResultLabel(d.my_attendance.result)
  if (d.my_attendance.result !== 'PRESENT') return base
  return base + (d.my_evaluation ? ' · 已评价' : ' · 可评价')
})
const manageSummary = computed(() => {
  const d = detail.value
  if (!d) return ''
  return '正式 ' + (d.formal ?? 0) + ' · 候补 ' + (d.waiting ?? 0) + ' · 待确认 ' + (detailRosterState.value?.sections?.INVITED?.total ?? (d.pending_invitations || []).length)
})
const messagesSummary = computed(() => {
  const list = myMessages.value || []
  if (!list.length) return '问组织者（仅组织者可见）'
  const replied = list.filter(m => m.reply).length
  return '已发 ' + list.length + ' 条' + (replied ? ' · ' + replied + ' 条已回复' : ' · 待回复')
})
onUnmounted(() => clearInterval(checkinTimer))
</script>
