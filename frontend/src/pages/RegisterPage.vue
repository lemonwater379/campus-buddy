<template>
  <section class="register-page">
      <!-- 任务 1（2026-11-21）：字段级校验失败用页顶大横幅 + 字段提示放大加粗；
           服务端结果型失败仍走既有居中浮层，两者不叠加。 -->
      <div v-if="regFormError" class="msg reg-form-error" role="alert" aria-live="assertive"><span class="msg-text">{{ regFormError }}</span></div>
      <h2 class="login-welcome">欢迎加入找个搭子</h2>
      <p class="meta login-sub">注册后可报名活动、接收递补通知；站内只用昵称展示，不公开联系方式。</p>
      <div class="card auth-card">
        <h3>注册新账号</h3>
        <form @submit.prevent="submitRegister">
          <label class="field-label" for="reg-account">账号（必填）</label>
          <input id="reg-account" v-model="account" placeholder="如学号或自定账号" autocomplete="username" @blur="onRegBlur('account')" @input="onRegInput('account')" :aria-invalid="regErrors.account ? 'true' : undefined" aria-describedby="reg-account-slot" />
          <p id="reg-account-slot" class="field-slot" :class="{'field-error': regErrors.account}" :role="regErrors.account ? 'alert' : undefined">{{ regErrors.account || '4–32 个字符，区分大小写' }}</p>
          <label class="field-label" for="reg-password">密码（必填）</label>
          <div class="pwd-row">
            <input id="reg-password" v-model="password" :type="showPwdReg ? 'text' : 'password'" :placeholder="passwordPolicyText" autocomplete="new-password" :aria-describedby="(regPwdError || regPwdServerError) ? 'reg-password-slot' : undefined" :aria-invalid="(regPwdError || regPwdServerError) ? 'true' : undefined" @input="onConfirmInput" />
            <button type="button" class="pwd-eye" :aria-pressed="showPwdReg" :aria-label="showPwdReg ? '隐藏密码' : '显示密码'" :title="showPwdReg ? '隐藏密码' : '显示密码'" @click="showPwdReg = !showPwdReg"><EyeOff v-if="showPwdReg" :size="20" aria-hidden="true" /><Eye v-else :size="20" aria-hidden="true" /></button>
          </div>
          <p v-if="regPwdError || regPwdServerError" id="reg-password-slot" class="field-slot field-error" role="alert">{{ regPwdError || regPwdServerError }}</p>
          <ul class="pwd-rules">
            <li :class="{ok: pwdRuleLen}"><span class="tick">{{ pwdRuleLen ? '✓' : '○' }}</span> {{ passwordPolicy.minLength }}–{{ passwordPolicy.maxLength }} 位</li>
            <li :class="{ok: pwdRuleLetter}"><span class="tick">{{ pwdRuleLetter ? '✓' : '○' }}</span> 含字母</li>
            <li :class="{ok: pwdRuleDigit}"><span class="tick">{{ pwdRuleDigit ? '✓' : '○' }}</span> 含数字</li>
          </ul>
          <p class="field-hint">{{ (pwdRuleLen && pwdRuleLetter && pwdRuleDigit) ? '已满足密码要求' : '密码须同时满足以上要求。' }}</p>
          <label class="field-label" for="reg-password-confirm">确认密码（必填）</label>
          <div class="pwd-row">
            <input id="reg-password-confirm" v-model="passwordConfirm" :type="showPwdReg ? 'text' : 'password'" placeholder="再次输入相同的密码" autocomplete="new-password" aria-describedby="reg-confirm-slot" :aria-invalid="regConfirmError ? 'true' : undefined" @input="onConfirmInput" />
          </div>
          <p id="reg-confirm-slot" class="field-slot" :class="{'field-error': regConfirmError}" :role="regConfirmError ? 'alert' : undefined">{{ regConfirmError || '请再次输入密码，两次保持一致' }}</p>
          <label class="field-label" for="reg-nickname">昵称（可选）</label>
          <input id="reg-nickname" name="nickname" v-model="nickname" placeholder="不填则取账号前 30 字" autocomplete="nickname" @blur="onRegBlur('nickname')" @input="onRegInput('nickname')" :aria-invalid="regErrors.nickname ? 'true' : undefined" aria-describedby="reg-nickname-slot" />
          <p id="reg-nickname-slot" class="field-slot" :class="{'field-error': regErrors.nickname}" :role="regErrors.nickname ? 'alert' : undefined">{{ regErrors.nickname || '可不填；不填时用账号前 30 字，最多 30 字。' }}</p>
          <button id="reg-submit" type="submit" class="primary auth-primary" :disabled="registerBusy">{{ registerBusy ? '提交中…' : '注册新账号' }}</button>
        </form>
        <div class="auth-switch-row">已有账号？<button type="button" class="link-btn" @click="goAuth('login')">去登录</button></div>
      </div>
      <p class="hint">账号可自定，建议用不易猜到的自定账号，无需使用学号。</p>
    </section>
</template>

<script setup>
import { usePageContext } from './pageContext.js'
import { Eye, EyeOff } from 'lucide-vue-next'

const {
  account, goAuth, nickname, onConfirmInput, onRegBlur, onRegInput, password, passwordConfirm,
  passwordPolicy, passwordPolicyText, pwdRuleDigit, pwdRuleLen, pwdRuleLetter, regConfirmError, regErrors,
  regFormError, regPwdError, regPwdServerError, registerBusy, showPwdReg, submitRegister, user, view,
} = usePageContext('RegisterPage')
</script>
