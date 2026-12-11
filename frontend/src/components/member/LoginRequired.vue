<script setup>
import BasePanel from '@/components/base/BasePanel.vue'
import { useAuthStore } from '@/stores/auth'

/** 회원 전용 화면의 비로그인 안내 (001-member). 로그인 뒤 같은 화면으로 돌아온다. */
defineProps({
  redirect: { type: String, required: true },
  message: { type: String, default: '카카오로 로그인하면 쓸 수 있어요.' },
})
const auth = useAuthStore()
</script>

<template>
  <BasePanel padding="lg" title="로그인이 필요해요">
    <p class="plain">{{ message }}</p>
    <a :href="auth.loginUrl(redirect)" class="go">카카오로 시작하기</a>
  </BasePanel>
</template>

<style scoped>
.plain {
  margin: 0 0 var(--space-3);
}
.go {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 var(--space-4);
  border-radius: var(--radius-sm);
  background: var(--color-accent);
  color: var(--color-on-accent);
  font-weight: 700;
  text-decoration: none;
}
</style>
