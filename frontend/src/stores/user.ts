import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { fetchMe, login as loginApi } from '@/api/system'
import type { UserInfo } from '@/types/api'
import { roleLabel } from '@/utils/format'
import { clearSession, readToken, readUserInfo, writeSession } from '@/utils/session'

export const useUserStore = defineStore('user', () => {
  const token = ref(readToken())
  const userInfo = ref<UserInfo | null>(token.value ? readUserInfo<UserInfo>() : null)

  const displayName = computed(() => userInfo.value?.realName || userInfo.value?.username || '未登录')
  const roleLabels = computed(() => (userInfo.value?.roles || []).map((code) => roleLabel(code)).filter(Boolean))

  async function login(username: string, password: string) {
    const data = await loginApi({ username, password })
    token.value = data.token
    userInfo.value = data.userInfo
    writeSession(data.token, data.userInfo)
  }

  function logout() {
    token.value = ''
    userInfo.value = null
    clearSession()
  }

  async function loadMe() {
    const info = await fetchMe()
    userInfo.value = info
    writeSession(token.value, info)
  }

  return { token, userInfo, displayName, roleLabels, login, logout, loadMe }
})
