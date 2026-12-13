<template>
  <section class="card profile-page" aria-labelledby="profile-title">
      <div class="profile-page-head">
        <div>
          <p class="profile-eyebrow">账户设置</p>
          <h2 id="profile-title">个人资料</h2>
        </div>
        <p class="profile-account"><span>账号</span><b>{{ user.account }}</b></p>
      </div>
      <p v-if="profileLoading" class="hint" role="status">正在读取资料…</p>
      <div v-if="profileError && !profileLoaded" class="load-error profile-load-error" role="alert">
        <p class="field-hint field-error">{{ profileError }}</p>
        <button v-if="!profileLoading" class="ghost" type="button" @click="openProfile">重新读取资料</button>
      </div>
      <button v-else-if="!profileLoading && !profileLoaded" class="ghost profile-retry" type="button" @click="openProfile">重新读取资料</button>
      <form class="profile-form" @submit.prevent="saveProfile" :aria-busy="profileLoading || profileBusy">
        <fieldset class="profile-group">
          <legend>基本信息</legend>
          <p class="profile-group-note">昵称用于站内展示；账号不可在此修改。</p>
          <div class="profile-field">
            <label class="field-label" for="profile-nickname">昵称（必填）</label>
            <!-- 原生 maxlength 按 UTF-16 单元截断；由 validateProfile 按接口的 Unicode 码点口径校验，保留 IME 输入。 -->
            <input id="profile-nickname" name="nickname" v-model="profileForm.nickname" :disabled="profileLoading || profileBusy || !profileLoaded" autocomplete="nickname" placeholder="站内显示的名字" :aria-invalid="profileErrors.nickname ? 'true' : undefined" aria-describedby="profile-nickname-slot" @input="profileErrors.nickname = ''" />
            <p id="profile-nickname-slot" class="field-slot" :class="{'field-error': profileErrors.nickname}" :role="profileErrors.nickname ? 'alert' : undefined">{{ profileErrors.nickname || '1–30 字（按 Unicode 码点计）。' }}</p>
          </div>
        </fieldset>
        <fieldset class="profile-group">
          <legend>联系方式与可见性</legend>
          <p class="profile-group-note">联系方式不会出现在活动详情或名单中。</p>
          <div class="profile-field">
            <label class="field-label" for="profile-contact">联系方式（可选）</label>
            <input id="profile-contact" v-model="profileForm.contact" :disabled="profileLoading || profileBusy || !profileLoaded" autocomplete="tel" placeholder="手机号、邮箱等（可留空）" :aria-invalid="profileErrors.contact ? 'true' : undefined" aria-describedby="profile-contact-slot" @input="profileErrors.contact = ''" />
            <p id="profile-contact-slot" class="field-slot" :class="{'field-error': profileErrors.contact}" :role="profileErrors.contact ? 'alert' : undefined">{{ profileErrors.contact || '最多 100 字（按 Unicode 码点计）；留空可清除已保存的联系方式。' }}</p>
          </div>
        </fieldset>
        <div class="profile-actions">
          <button class="primary" type="submit" :disabled="profileBusy || profileLoading || !profileLoaded">{{ profileLoading ? '读取中…' : profileBusy ? '保存中…' : '保存资料' }}</button>
          <p v-if="profileError && profileLoaded" class="field-hint field-error profile-save-error" role="alert">{{ profileError }}</p>
        </div>
      </form>
    </section>
</template>

<script setup>
import { usePageContext } from './pageContext.js'

const {
  openProfile, profileBusy, profileError, profileErrors, profileForm, profileLoaded, profileLoading,
  saveProfile, user, view,
} = usePageContext('ProfilePage')
</script>
