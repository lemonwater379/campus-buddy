<template>
  <section class="card publish-form">
      <h3>发布活动</h3>
      <p class="hint publish-participation-hint">只想参加活动？直接去大厅报名就行，不用发布。</p>
      <fieldset class="publish-group">
        <legend>基本信息</legend>
      <label>标题（必填） <input id="publish-title" v-model="form.title" :aria-invalid="!!publishErrors.title" :aria-describedby="publishErrors.title ? 'publish-title-error' : undefined" placeholder="如：羽毛球友谊赛" @input="publishErrors.title = ''" /><span id="publish-title-error" v-if="publishErrors.title" class="field-hint warn-hint" role="alert">{{ publishErrors.title }}</span><span class="field-hint">必填，最多 50 字</span><span v-if="titleWeekdayHint" class="field-hint warn-hint">{{ titleWeekdayHint }}</span></label>
      <!-- 任务 18（2026-11-20）：封面选择上移到标题下方，发布前第一眼可见；三选一逻辑不变。 -->
      <div class="cover-field">
        <span class="field-label">活动封面</span>
        <div class="cover-picker">
          <button type="button" class="cover-option" :class="{ active: coverChoice === 'default' }" :aria-pressed="coverChoice === 'default'" @click="coverChoice = 'default'">
            <span class="cover-option-title">默认</span>
            <span class="cover-option-desc">系统按活动自动轮换封面</span>
          </button>
          <button type="button" class="cover-option" :class="{ active: coverChoice === 'gallery' }" :aria-pressed="coverChoice === 'gallery'" @click="chooseGalleryCover()">
            <span class="cover-option-title">图库</span>
            <span class="cover-option-desc">从 12 张场景封面里选</span>
          </button>
          <button type="button" class="cover-option" :class="{ active: coverChoice === 'upload' }" :aria-pressed="coverChoice === 'upload'" @click="coverChoice = 'upload'">
            <span class="cover-option-title">上传</span>
            <span class="cover-option-desc">用自己的图片</span>
          </button>
        </div>
        <div v-if="coverChoice === 'gallery'" class="cover-thumbs">
          <button v-for="cover in COVER_GALLERY" :key="'cover-g-' + cover.n" type="button" class="cover-thumb"
            :class="{ active: coverGallery === '/img/cover-' + cover.n + '.webp' }"
            :aria-pressed="coverGallery === '/img/cover-' + cover.n + '.webp'"
            @click="coverGallery = '/img/cover-' + cover.n + '.webp'">
            <img class="sys-img" :src="displayCover('/img/cover-' + cover.n + '.webp')" alt="" loading="lazy" />
            <span>{{ cover.label }}</span>
          </button>
        </div>
        <div v-if="coverChoice === 'upload'" class="cover-upload">
          <input type="file" accept="image/*" @change="onPublishCoverFile" />
          <span v-if="coverUploading" class="field-hint">上传中…</span>
          <span v-if="coverUploadError" class="field-hint warn-hint">{{ coverUploadError }}</span>
        </div>
        <div class="cover-preview">
          <img :src="displayCover(selectedCover || '/img/cover-1.webp')" :class="{ 'sys-img': isSystemImage(selectedCover || '/img/cover-1.webp') }" alt="封面预览" />
          <span v-if="coverChoice === 'default'" class="field-hint">默认轮换（示例）</span>
        </div>
      </div>
      <label>类别（必填）
        <select id="publish-category" v-model="form.category" :aria-invalid="!!publishErrors.category" :aria-describedby="publishErrors.category ? 'publish-category-error' : undefined" @change="publishErrors.category = ''"><option value="">请选择</option><option>羽毛球</option><option>桌游</option><option>学习组</option><option>其他</option></select>
        <span id="publish-category-error" v-if="publishErrors.category" class="field-hint warn-hint" role="alert">{{ publishErrors.category }}</span>
        <span class="field-hint">必填</span>
        <span v-if="form.category === '其他'" class="field-hint">「其他」类活动：请在标题和介绍里写明关键词，方便别人搜到；转让类请写清人数、时间、价格；招募类请写清招募对象、固定训练时间与选拔方式；运动/兴趣约人请写清场地、水平要求、新手是否友好、有无器材可借；拼单/费用类请把费用与截单时间写进介绍第一行</span>
        <span v-if="form.category === '学习组'" class="field-hint">学习 / 读书类活动：请在介绍里写明书目或学习内容、讨论频率、是否定期</span>
      </label>
      </fieldset>
      <fieldset class="publish-group">
        <legend>时间、地点与人数</legend>
      <label>地点 <input id="publish-location" v-model="form.location" :aria-invalid="!!publishErrors.location" :aria-describedby="publishErrors.location ? 'publish-location-error' : undefined" placeholder="如：江安校区体育馆三楼，有电梯，提前 10 分钟在一楼大厅集合；拼车请写清出发地和目的地，如：春熙路出发 → 江安校区南门" @input="publishErrors.location = ''" /><span id="publish-location-error" v-if="publishErrors.location" class="field-hint warn-hint" role="alert">{{ publishErrors.location }}</span></label><span class="field-hint">必填，最多 100 字；先写校区，再写场馆与楼层、集合点</span><details class="field-examples"><summary>查看例子</summary><p class="field-hint">请先写校区（望江/华西/江安/眉山/其他），再写场馆与楼层；如有电梯/坡道请写明，如：江安校区体育馆三楼，有电梯。拼车请写清出发地和目的地，如：市中心春熙路出发 → 江安校区南门。拼单请写取餐点，如：江安校区六舍楼下取餐点。球场等多片场地的请写清场地号与集合点，如：江安校区体育馆三楼 3 号场门口集合。</p></details>
      <label>人数上限 <input id="publish-capacity" v-model.number="form.capacity" :aria-invalid="!!publishErrors.capacity" :aria-describedby="publishErrors.capacity ? 'publish-capacity-error' : undefined" type="number" min="1" max="100" @input="publishErrors.capacity = ''" /><span id="publish-capacity-error" v-if="publishErrors.capacity" class="field-hint warn-hint" role="alert">{{ publishErrors.capacity }}</span><span class="field-hint">范围 1–100 人；请按实际需要改人数，默认 4 人（含组织者自己）</span></label>
      <label class="field-label" for="publish-deadline">报名截止（必填）</label>
      <div class="dt-row"><input id="publish-deadline" v-model="form.deadline" :aria-invalid="!!dtErrors.deadline" :aria-describedby="dtErrors.deadline ? 'publish-deadline-error' : undefined" :placeholder="'如：' + todayStr + ' 21:00'" @blur="onDTBlur('deadline')" @input="onDTInput('deadline')" /><button class="ghost picker-btn" type="button" aria-label="选择报名截止时间" @click="openPicker('form','deadline')">📅 选择</button></div>
      <span id="publish-deadline-error" v-if="dtErrors.deadline" class="field-hint warn-hint" role="alert">{{ dtErrors.deadline }}</span>
      <span class="field-hint">点「📅 选择」打开日历，或直接按「年-月-日 时:分」输入（24 小时制）。</span>
      <span v-if="form.deadline && !dtErrors.deadline" class="field-hint">已选：{{ fmtWeek(form.deadline.replace('T', ' ')) }}</span>
      <span class="field-hint">截止须早于开始，建议提前 24 小时；临时活动可填在开始前不久，适合临时约饭。</span>
      <label class="field-label" for="publish-start_time">开始时间（必填）</label>
      <div class="dt-row"><input id="publish-start_time" v-model="form.start_time" :aria-invalid="!!dtErrors.start_time" :aria-describedby="dtErrors.start_time ? 'publish-start_time-error' : undefined" :placeholder="'如：' + tomorrowStr + ' 10:00'" @blur="onDTBlur('start_time')" @input="onDTInput('start_time')" /><button class="ghost picker-btn" type="button" aria-label="选择开始时间" @click="openPicker('form','start_time')">📅 选择</button></div>
      <span id="publish-start_time-error" v-if="dtErrors.start_time" class="field-hint warn-hint" role="alert">{{ dtErrors.start_time }}</span>
      <span class="field-hint">点「📅 选择」打开日历，或直接按「年-月-日 时:分」输入（24 小时制）。</span>
      <span v-if="form.start_time && !dtErrors.start_time" class="field-hint">已选：{{ fmtWeek(form.start_time.replace('T', ' ')) }}</span>
      <label class="field-label" for="publish-end_time">结束时间（必填）</label>
      <div class="dt-row"><input id="publish-end_time" v-model="form.end_time" :aria-invalid="!!dtErrors.end_time" :aria-describedby="dtErrors.end_time ? 'publish-end_time-error' : undefined" :placeholder="'如：' + tomorrowStr + ' 12:00'" @blur="onDTBlur('end_time')" @input="onDTInput('end_time')" /><button class="ghost picker-btn" type="button" aria-label="选择结束时间" @click="openPicker('form','end_time')">📅 选择</button></div>
      <span id="publish-end_time-error" v-if="dtErrors.end_time" class="field-hint warn-hint" role="alert">{{ dtErrors.end_time }}</span>
      <span class="field-hint">点「📅 选择」打开日历，或直接按「年-月-日 时:分」输入（24 小时制）。</span>
      <span v-if="form.end_time && !dtErrors.end_time" class="field-hint">已选：{{ fmtWeek(form.end_time.replace('T', ' ')) }}</span>
      <p class="hint publish-change-notice">修改时间或取消活动后，系统会通知全部报名者。</p>
      </fieldset>
      <fieldset class="publish-group">
        <legend>活动介绍</legend>
      <label>介绍 <textarea id="publish-description" v-model="form.description" :aria-invalid="!!publishErrors.description" :aria-describedby="publishErrors.description ? 'publish-description-error' : undefined" rows="3" @input="publishErrors.description = ''" placeholder="如：拍照类请写清取景特点与最佳光线时段；一起自习，互相监督、互不打扰；学习组如：高数自习，安静刷题，图书馆三楼大厅集合（科目/自习或讨论/集合点）；主题关键词：考研/四六级/自习；活动均为单次，想找固定搭子请写明频率，如：每周三晚固定；轮换玩法请写明本期玩什么，如：本周玩《长夜将明》；想认识同好请写明面向人群，如：欢迎新手、想认识羽毛球爱好者"></textarea><span id="publish-description-error" v-if="publishErrors.description" class="field-hint warn-hint" role="alert">{{ publishErrors.description }}</span><span class="field-hint">选填，最多 2000 字</span><span class="field-hint warn-hint">介绍是公开的，请勿填写微信号、手机号等联系方式</span></label>
      <label>参与条件 <textarea id="publish-conditions" v-model="form.conditions" :aria-invalid="!!publishErrors.conditions" :aria-describedby="publishErrors.conditions ? 'publish-conditions-error' : undefined" rows="3" @input="publishErrors.conditions = ''" placeholder="如：水平不限，免费参加；没有球拍可提前说一声；新手友好，有人带，主持人会先教规则，零基础可来；费用请写明，如：AA 场地费 10 元；招募队友请写明水平、每周投入与合作期限，如：招募建模队友，要求会 Python，每周投入 8 小时以上，合作到国赛结束；夜间活动请写明灯光与结伴情况，如：全程路灯明亮，请穿亮色衣服；无障碍信息请写明：有无电梯/坡道、一楼集合点等。如需说明语言要求请写在这里。"></textarea><span id="publish-conditions-error" v-if="publishErrors.conditions" class="field-hint warn-hint" role="alert">{{ publishErrors.conditions }}</span><span class="field-hint">选填，最多 500 字</span><span class="field-hint warn-hint">参与条件是公开的，请勿填写微信号、手机号等联系方式</span></label>
      </fieldset>
      <div class="publish-actions">
        <button class="primary" :disabled="publishBusy" @click="publish">{{ publishBusy ? '提交中…' : '发布' }}</button>
      </div>
    </section>
</template>

<script setup>
import { usePageContext } from './pageContext.js'

const {
  COVER_GALLERY, chooseGalleryCover, coverChoice, coverGallery, coverUploadError, coverUploading,
  displayCover, dtErrors, fmtWeek, form, isSystemImage, onDTBlur, onDTInput, onPublishCoverFile, openPicker,
  publish, publishBusy, publishErrors, selectedCover, titleWeekdayHint, todayStr, tomorrowStr, user, view,
} = usePageContext('PublishPage')
</script>
