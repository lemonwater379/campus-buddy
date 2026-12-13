<template>
  <section class="card password-page">
      <h4>修改密码</h4>
      <label class="field-label" for="pw-old">原密码</label>
      <input id="pw-old" v-model="pwForm.oldPw" type="password" autocomplete="current-password" />
      <label class="field-label" for="pw-new">新密码</label>
      <input id="pw-new" v-model="pwForm.newPw" type="password" autocomplete="new-password" @input="onPwConfirmInput" />
      <label class="field-label" for="pw-confirm-new">确认新密码</label>
      <div class="pwd-row">
        <input id="pw-confirm-new" v-model="pwForm.confirmPw" type="password" placeholder="再次输入相同的密码" autocomplete="new-password" aria-describedby="pw-confirm-new-slot" :aria-invalid="pwConfirmError ? 'true' : undefined" @input="onPwConfirmInput" />
      </div>
      <p id="pw-confirm-new-slot" class="field-slot" :class="{'field-error': pwConfirmError}" :role="pwConfirmError ? 'alert' : undefined">{{ pwConfirmError || '请再次输入密码，两次保持一致' }}</p>
      <button class="primary" :disabled="pwBusy" @click="changePassword">{{ pwBusy ? '提交中…' : '修改密码' }}</button>
      <p class="hint">新密码须 {{ passwordPolicyText }}；修改后需要重新登录。</p>
    </section>
</template>

<script setup>
import { usePageContext } from './pageContext.js'

const {
  changePassword, onPwConfirmInput, passwordPolicyText, pwBusy, pwConfirmError, pwForm, user, view,
} = usePageContext('PasswordPage')
</script>
