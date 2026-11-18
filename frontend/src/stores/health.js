import { defineStore } from 'pinia'
import { fetchHealth } from '@/api/healthApi'

export const useHealthStore = defineStore('health', {
  state: () => ({
    data: null,
    error: null,
    loading: false,
    checkedAt: null,
  }),
  actions: {
    async check() {
      this.loading = true
      this.error = null
      try {
        this.data = await fetchHealth()
      } catch (e) {
        this.data = null
        this.error = e
      } finally {
        this.loading = false
        this.checkedAt = new Date()
      }
    },
  },
})
