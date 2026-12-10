import { defineStore } from 'pinia'
import { fetchMe, logout } from '@/api/memberApi'
import { loginUrl } from '@/config/authLinks'

/** 로그인 상태 (001-member). 앱 시작 때 한 번 확인하고, 로그아웃하면 비운다. */
export const useAuthStore = defineStore('auth', {
  state: () => ({
    me: null,
    checked: false,
  }),
  getters: {
    loggedIn: (s) => s.me !== null,
  },
  actions: {
    async check() {
      try {
        this.me = await fetchMe()
      } catch {
        this.me = null
      } finally {
        this.checked = true
      }
    },
    async logout() {
      try {
        await logout()
      } finally {
        this.me = null
      }
    },
    loginUrl(path) {
      return loginUrl(path)
    },
  },
})
