<template>
  <section class="login-page">
      <div class="login-main">
      <div class="hero login-rgb-hero">
        <img class="hero-photo sys-img" :src="darkMode ? '/img/hero-dark.webp' : '/img/hero.webp'" alt="" aria-hidden="true" />
        <canvas ref="heroCanvas" class="hero-canvas" aria-hidden="true"></canvas>
        <div class="hero-copy">
          <h2 class="hero-title login-welcome">欢迎来到找个搭子</h2>
          <p class="hero-sub">一个人不想去？发一条活动，同校的人就能报名。满员了排候补，有人退出按顺序递补。</p>
        </div>
      </div>
      <div class="card login auth-card">
      <LogoMark class="login-logo" :size="48" />
      <h3>登录</h3>
      <form @submit.prevent="login">
        <label class="field-label" for="login-account">账号（必填）</label>
        <input id="login-account" v-model="account" placeholder="账号" autocomplete="username" :aria-invalid="loginErrors.account ? 'true' : undefined" aria-describedby="login-account-slot" />
        <p id="login-account-slot" class="field-slot" :class="{'field-error': loginErrors.account}" :role="loginErrors.account ? 'alert' : undefined">{{ loginErrors.account }}</p>
        <label class="field-label" for="login-password">密码（必填）</label>
        <div class="pwd-row">
          <input id="login-password" v-model="password" :type="showPwdLogin ? 'text' : 'password'" placeholder="密码" autocomplete="current-password" :aria-invalid="loginErrors.password ? 'true' : undefined" aria-describedby="login-password-slot" />
          <button type="button" class="pwd-eye" :aria-pressed="showPwdLogin" :aria-label="showPwdLogin ? '隐藏密码' : '显示密码'" :title="showPwdLogin ? '隐藏密码' : '显示密码'" @click="showPwdLogin = !showPwdLogin"><EyeOff v-if="showPwdLogin" :size="20" aria-hidden="true" /><Eye v-else :size="20" aria-hidden="true" /></button>
        </div>
        <p id="login-password-slot" class="field-slot" :class="{'field-error': loginErrors.password}" :role="loginErrors.password ? 'alert' : undefined">{{ loginErrors.password }}</p>
        <button id="login-submit" type="submit" class="primary auth-primary" :disabled="loginBusy">{{ loginBusy ? '提交中…' : '登录' }}</button>
      </form>
      <details class="demo-login">
        <summary>课程演示账号（仅用于试看）</summary>
        <p class="hint demo-login-note">以下是课程演示账号，仅用于试看，不是注册入口。</p>
        <select id="quick-account" v-model="quickAccount" aria-label="演示账号选择">
          <option value="">请选择账号</option>
          <option value="rec1216_org">录制·组织者 rec1216_org</option>
          <option value="rec1216_a">录制·甲 rec1216_a</option>
          <option value="rec1216_b">录制·乙 rec1216_b</option>
          <option value="rec1216_c">录制·丙 rec1216_c</option>
          <option value="rec1216_d">录制·丁 rec1216_d</option>
          <option value="rec1216_restricted">录制·受限 rec1216_restricted</option>
          <option value="admin">录制·管理员 admin</option>
          <option value="admin2">录制·第二管理员 admin2</option>
        </select>
        <button type="button" class="ghost" @click="quick(quickAccount)">以该身份进入（演示）</button>
        <p class="hint">可一键进入演示账号，无需输入密码。</p>
      </details>
      <template v-if="isCapacitor">
      <label class="field-label" for="login-apibase">后端地址（仅手机 App 用）</label>
      <input id="login-apibase" v-model="apiBase" placeholder="后端地址" @change="saveApiBase" />
      <p class="hint">手机 App 才填后端地址，如 http://192.168.1.5:8080；网页 / PWA 留空，用当前地址。</p>
      </template>
      <button type="button" class="ghost recovery-entry" @click="go('recovery')">忘记密码 / 账号被封禁？提交恢复申请</button>
      <div class="auth-switch-row">还没有账号？<button type="button" class="primary auth-register-link" @click="goAuth('register')">注册新账号</button></div>
      </div>
      </div>
      <aside class="card login-hall-aside" aria-labelledby="login-hall-title">
        <h3 id="login-hall-title">当前大厅活动</h3>
        <p class="meta login-sub">先睹为快：以下是大厅活动一览，登录后可查看详情、报名参加</p>
        <label class="login-preview-filter" for="login-preview-search">搜索
          <input id="login-preview-search" v-model="loginPreviewQuery" placeholder="搜索活动，如：答辩" aria-label="搜索活动" />
        </label>
        <label class="login-preview-filter" for="login-preview-category">类别
          <select id="login-preview-category" v-model="loginPreviewCategory" aria-label="预览活动类别">
            <option value="">全部类别</option><option v-for="c in activityCategories" :key="c">{{ c }}</option>
          </select>
        </label>
        <div class="login-hall-summary">
          <PagedList name="login-preview" label="大厅活动预览" :items="loginHall" :page-size="10" :page-info="listPageInfo['login-preview']" :request="api" :path="loginPreviewPath" :session="token" :reset-key="listEpoch.login" :scroll-on-page="false" @rendered="resetLoginPreviewScroll" :map-items="rows => hallOrder(rows.filter(a => a.status !== 'CANCELLED' && !hallStaleEnded(a)))" v-slot="{ pageItems }">
          <div ref="loginPreviewItems" class="login-preview-items">
          <article v-for="a in filterLoginPreview(pageItems)" :key="'login-hall-' + a.id" class="login-preview-item">
            <img class="login-preview-cover" :class="{ 'sys-img': isSystemImage(coverImg(a)) }" :src="coverImg(a)" alt="" loading="lazy" />
            <p><strong>{{ a.title }}</strong><span class="login-preview-category">{{ a.category }}</span> · {{ campusLabel(a.location) || '校区未注明' }} · 已报名 {{ a.formal_count }}/{{ a.capacity }}<span v-if="a.start_time"> · {{ fmtWeekdayHM(a.start_time) }}</span><span v-if="a.status === 'ENDED'"> · 已结束</span><span v-else-if="isFull(a)"> · 已满员</span><span v-else-if="deadlinePassed(a)"> · 已截止</span></p>
          </article>
          <p v-if="!filterLoginPreview(pageItems).length" class="hint login-preview-empty">{{ loginPreviewEmptyText }}</p>
          </div>
          </PagedList>
        </div>
      </aside>
    </section>
</template>

<script setup>
import { usePageContext } from './pageContext.js'
import { Eye, EyeOff } from 'lucide-vue-next'
import LogoMark from '../components/LogoMark.vue'
import PagedList from '../components/PagedList.vue'

const {
  account, activityCategories, api, apiBase, campusLabel, coverImg, darkMode, deadlinePassed, filterLoginPreview, fmtWeekdayHM,
  go, goAuth, hallOrder, hallStaleEnded, heroCanvas, isCapacitor, isFull, isSystemImage, listEpoch, listPageInfo, login,
  loginBusy, loginErrors, loginHall, loginPreviewQuery, loginPreviewCategory, loginPreviewPath, loginPreviewEmptyText, loginPreviewItems,
  password, quick, quickAccount, resetLoginPreviewScroll, saveApiBase, showPwdLogin, token,
  user, view,
} = usePageContext('LoginPage')
</script>
