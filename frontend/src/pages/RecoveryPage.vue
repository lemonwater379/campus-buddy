<template>
  <section class="login-page recovery-page">
      <template v-if="recoveryStep === 'nav'">
        <div class="recovery-toolbar recovery-nav-toolbar">
          <h2>账号恢复</h2>
          <button type="button" class="ghost recovery-login-btn" @click="backToLogin">← 返回登录</button>
        </div>
        <p v-if="recoveryMine && recoveryMine.id" class="saved-creds">
          本机已保存申请：编号 <b>{{ recoveryMine.id }}</b><span v-if="recoveryMine.query_token">，查询凭据 <b>{{ recoveryMine.query_token }}</b></span>
        </p>
        <div class="recovery-options" aria-label="账号恢复功能">
          <button type="button" class="card recovery-option" @click="recoveryStep = 'apply'"><span class="recovery-option-title">提交恢复申请</span><span class="meta">忘记密码或账号被封禁时，提交申请请管理员审核。</span></button>
          <button type="button" class="card recovery-option" @click="recoveryStep = 'query'"><span class="recovery-option-title">查询申请进度</span><span class="meta">凭申请编号与查询凭据查看审核状态。</span></button>
          <button type="button" class="card recovery-option" @click="recoveryStep = 'reset'"><span class="recovery-option-title">使用重置凭据</span><span class="meta">用管理员转交的重置凭据设置新密码。</span></button>
        </div>
      </template>
      <template v-else>
        <div class="recovery-toolbar recovery-panel-toolbar">
          <button type="button" class="ghost recovery-back-btn" @click="recoveryStep = 'nav'">← 返回导航</button>
          <button type="button" class="ghost recovery-login-btn" @click="backToLogin">← 返回登录</button>
        </div>
        <div v-if="recoveryStep === 'apply'" class="card recovery-card">
        <h3>账号恢复申请</h3>
        <p class="meta">忘记密码、或账号被封禁需要复核，都可在这里提交申请。提交后请保存好申请编号与查询凭据，凭据只显示一次。</p>
        <p v-if="recoveryMine && recoveryMine.id" class="saved-creds">
          本机已保存申请：编号 <b>{{ recoveryMine.id }}</b><span v-if="recoveryMine.query_token">，查询凭据 <b>{{ recoveryMine.query_token }}</b></span>
        </p>
        <label class="field-label" for="rec-account">账号</label>
        <input id="rec-account" v-model="recoveryForm.account" placeholder="你的账号" autocomplete="username" />
        <label class="field-label" for="rec-type">申请类型</label>
        <select id="rec-type" v-model.number="recoveryForm.request_type">
          <option :value="1">1 密码找回</option>
          <option :value="2">2 封禁复核</option>
        </select>
        <label class="field-label" for="rec-contact">联系方式</label>
        <input id="rec-contact" v-model="recoveryForm.contact" placeholder="手机号 / 邮箱，便于管理员联系" />
        <label class="field-label" for="rec-reason">理由</label>
        <textarea id="rec-reason" v-model="recoveryForm.reason" rows="3" maxlength="2000" placeholder="说明情况，如忘记密码、对封禁有异议"></textarea>
        <button class="primary" :disabled="recoveryBusy" @click="submitRecovery">{{ recoveryBusy ? '提交中…' : '提交申请' }}</button>
      </div>
        <div v-else-if="recoveryStep === 'query'" class="card recovery-card">
        <h3>查询申请进度</h3>
        <p v-if="recoveryMine && recoveryMine.id" class="saved-creds">
          本机已保存申请：编号 <b>{{ recoveryMine.id }}</b><span v-if="recoveryMine.query_token">，查询凭据 <b>{{ recoveryMine.query_token }}</b></span>
        </p>
        <label class="field-label" for="rec-qid">申请编号</label>
        <input id="rec-qid" v-model="recoveryQueryForm.id" placeholder="提交后得到的申请编号" />
        <label class="field-label" for="rec-qtoken">查询凭据</label>
        <input id="rec-qtoken" v-model="recoveryQueryForm.query_token" placeholder="提交后得到的查询凭据" />
        <button class="ghost" :disabled="recoveryQueryBusy" @click="queryRecovery">{{ recoveryQueryBusy ? '查询中…' : '查询状态' }}</button>
        <div v-if="recoveryStatusData">
          <p class="info-line"><span class="info-label">状态</span><b>{{ recoveryStateText(recoveryStatusData.state) }}</b></p>
          <p class="meta">申请时间：<span class="nowrap">{{ fmtWeek(recoveryStatusData.applied_at) }}</span><span v-if="recoveryStatusData.reviewed_at">　审核时间：<span class="nowrap">{{ fmtWeek(recoveryStatusData.reviewed_at) }}</span></span></p>
          <div v-if="recoveryStatusData.state === 'APPROVED' && recoveryStatusData.has_reset_credential" class="saved-creds recovery-reset-link">管理员已批准，请向管理员索取重置凭据后使用<span v-if="recoveryStatusData.reset_expires_at">（凭据于 <span class="nowrap">{{ fmtWeek(recoveryStatusData.reset_expires_at) }}</span> 前有效）</span>。<button type="button" class="ghost recovery-inline-action" @click="recoveryStep = 'reset'">使用重置凭据</button></div>
          <p v-else-if="recoveryStatusData.state === 'COMPLETED'" class="hint">密码已重置完成，可直接返回登录。</p>
        </div>
      </div>
        <div v-else-if="recoveryStep === 'reset'" class="card recovery-card">
        <h3>使用重置凭据</h3>
        <p class="meta">向管理员取得重置凭据后，在此设置新密码。</p>
        <label class="field-label" for="rec-credential">重置凭据</label>
        <input id="rec-credential" v-model="resetForm.credential" placeholder="管理员转交的重置凭据" />
        <label class="field-label" for="rec-newpw">新密码</label>
        <input id="rec-newpw" v-model="resetForm.new_password" type="password" autocomplete="new-password" :placeholder="passwordPolicyText" @input="onResetConfirmInput" />
        <label class="field-label" for="rec-confirm-newpw">确认新密码</label>
        <div class="pwd-row">
          <input id="rec-confirm-newpw" v-model="resetForm.confirm_password" type="password" placeholder="再次输入相同的密码" autocomplete="new-password" aria-describedby="rec-confirm-newpw-slot" :aria-invalid="resetConfirmError ? 'true' : undefined" @input="onResetConfirmInput" />
        </div>
        <p id="rec-confirm-newpw-slot" class="field-slot" :class="{'field-error': resetConfirmError}" :role="resetConfirmError ? 'alert' : undefined">{{ resetConfirmError || '请再次输入密码，两次保持一致' }}</p>
        <button class="primary" :disabled="resetBusy" @click="useResetCredential">{{ resetBusy ? '提交中…' : '重置密码' }}</button>
        <p class="hint">凭据一次性有效，成功后需回登录页用新密码登录。</p>
      </div>
      </template>
    </section>
</template>

<script setup>
import { usePageContext } from './pageContext.js'

const {
  backToLogin, fmtWeek, onResetConfirmInput, passwordPolicyText, queryRecovery, recoveryBusy, recoveryForm,
  recoveryMine, recoveryQueryBusy, recoveryQueryForm, recoveryStateText, recoveryStatusData, recoveryStep,
  resetBusy, resetConfirmError, resetForm, submitRecovery, useResetCredential, user, view,
} = usePageContext('RecoveryPage')
</script>
