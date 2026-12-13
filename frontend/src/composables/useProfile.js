import { ref } from 'vue'

export function useProfile({ user, view, token, go, api, friendlyErr, showMsg }) {
  // G01：个人资料页（昵称 + 本人可选联系方式）。联系方式只在资料页读取/编辑，
  // 不进入活动公开详情、名单或其他用户视图。
  const profileForm = ref({ nickname: '', contact: '' })
  const profileErrors = ref({ nickname: '', contact: '' })
  const profileError = ref('')
  const profileBusy = ref(false)
  const profileLoading = ref(false), profileLoaded = ref(false)
  let profileSeq = 0
  // G01：个人资料完整入口。进入页面时重新读取 /me，避免资料页展示旧的联系方式。
  function setProfileForm(u) {
    profileForm.value = {
      nickname: String(u?.nickname ?? ''),
      contact: String(u?.contact ?? ''),
    }
    profileErrors.value = { nickname: '', contact: '' }
    profileError.value = ''
  }
  function invalidateProfile() {
    profileSeq++
    profileLoading.value = false
    profileBusy.value = false
    profileLoaded.value = false
  }
  function currentProfileRequest(seq, ownerId, sessionToken) {
    return seq === profileSeq && view.value === 'profile' && token.value === sessionToken
      && user.value && String(user.value.id) === String(ownerId)
  }
  async function openProfile() {
    if (!user.value || (view.value === 'profile' && profileBusy.value)) return
    go('profile')
    setProfileForm(user.value)
    const seq = ++profileSeq, ownerId = user.value.id, sessionToken = token.value
    profileLoading.value = true
    profileLoaded.value = false
    try {
      const j = await api('/me')
      if (!currentProfileRequest(seq, ownerId, sessionToken)) return
      if (!j?.user || String(j.user.id) !== String(ownerId)) throw new Error('资料响应与当前账号不一致，请重试')
      user.value = { ...user.value, ...j.user }
      setProfileForm(user.value)
      profileLoaded.value = true
    } catch (e) {
      if (currentProfileRequest(seq, ownerId, sessionToken)) profileError.value = '资料读取失败：' + friendlyErr(e)
    } finally {
      if (currentProfileRequest(seq, ownerId, sessionToken)) profileLoading.value = false
    }
  }
  function validateProfile() {
    const nickname = String(profileForm.value.nickname ?? '').trim()
    const contact = String(profileForm.value.contact ?? '').trim()
    profileErrors.value = { nickname: '', contact: '' }
    if (!nickname) profileErrors.value.nickname = '昵称不能为空'
    else if ([...nickname].length > 30) profileErrors.value.nickname = '昵称最多 30 字'
    if ([...contact].length > 100) profileErrors.value.contact = '联系方式不能超过 100 字'
    return { nickname, contact, ok: !Object.values(profileErrors.value).some(Boolean) }
  }
  async function saveProfile() {
    // 处理器也设门禁，不能靠 disabled 阻挡程序化 submit 或读取失败后的盲写。
    if (!user.value || view.value !== 'profile' || profileBusy.value || profileLoading.value || !profileLoaded.value) return
    const checked = validateProfile()
    if (!checked.ok) return
    const seq = ++profileSeq, ownerId = user.value.id, sessionToken = token.value
    profileBusy.value = true
    profileError.value = ''
    try {
      const j = await api('/me/profile', 'PATCH', {
        nickname: checked.nickname,
        contact: checked.contact,
      })
      if (!currentProfileRequest(seq, ownerId, sessionToken)) return
      if (!j?.user || String(j.user.id) !== String(ownerId)) throw new Error('资料响应与当前账号不一致，请重新读取核对')
      user.value = { ...user.value, ...j.user }
      setProfileForm(user.value)
      showMsg('个人资料已更新')
    } catch (e) {
      if (!currentProfileRequest(seq, ownerId, sessionToken)) return
      const fields = e?.data?.fieldErrors || e?.data?.field_errors || {}
      profileErrors.value = {
        nickname: fields.nickname || '',
        contact: fields.contact || '',
      }
      profileError.value = Object.values(profileErrors.value).some(Boolean) ? '' : friendlyErr(e)
    } finally {
      // 旧账号/旧页请求的 finally 也不得释放新请求的锁。
      if (currentProfileRequest(seq, ownerId, sessionToken)) profileBusy.value = false
    }
  }

  return { profileForm, profileErrors, profileError, profileBusy, profileLoading, profileLoaded, invalidateProfile, openProfile, saveProfile }
}
