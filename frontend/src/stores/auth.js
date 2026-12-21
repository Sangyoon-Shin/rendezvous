import { defineStore } from 'pinia'
import { fetchAvatarInfo, fetchMe, logout, myAvatarUrl } from '@/api/memberApi'
import { loginUrl } from '@/config/authLinks'

/** 로그인 상태 (001-member). 앱 시작 때 한 번 확인하고, 로그아웃하면 비운다. */
export const useAuthStore = defineStore('auth', {
  state: () => ({
    me: null,
    checked: false,
    /** 프로필 사진 버전 (없으면 null) — 사진 주소 뒤에 붙여 바뀐 사진을 다시 받는다 */
    avatarVersion: null,
  }),
  getters: {
    loggedIn: (s) => s.me !== null,
    avatarUrl: (s) => myAvatarUrl(s.avatarVersion),
  },
  actions: {
    async check() {
      try {
        this.me = await fetchMe()
        this.refreshAvatar()
      } catch {
        this.me = null
      } finally {
        this.checked = true
      }
    },
    async refreshAvatar() {
      try {
        this.avatarVersion = (await fetchAvatarInfo()).version
      } catch {
        this.avatarVersion = null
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
