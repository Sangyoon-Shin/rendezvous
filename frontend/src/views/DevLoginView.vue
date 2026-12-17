<script setup>
/**
 * 개발용 로그인 (W-9.6, 상윤 12-17: 여러 사람 흐름을 웹에서 직접 보기). /dev/login?as=닉네임&next=/m/공유토큰
 * 백엔드가 개발용 로그인을 켰을 때(DEV_LOGIN_ENABLED=true)만 된다 — 운영에서는 백엔드가 404 를 돌려줘 아무 일도 없다.
 * 창마다 다른 사람으로 보려면 일반 창 · 시크릿 창 · 다른 브라우저를 섞어 쓴다 (로그인은 브라우저 쿠키 단위).
 */
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const message = ref('로그인하는 중…')

onMounted(async () => {
  const nickname = String(route.query.as || '').slice(0, 20)
  const next = String(route.query.next || '/')
  if (!nickname) {
    message.value = '?as=닉네임 을 붙여 주세요. 예: /dev/login?as=데모-지영&next=/me/friends'
    return
  }
  try {
    await http.get('/api/health')
    await http.post('/api/auth/dev-login', { nickname })
    await auth.check(true)
    router.replace(next.startsWith('/') ? next : '/')
  } catch (e) {
    message.value = e?.status === 404
      ? '개발용 로그인이 꺼져 있어요. 백엔드를 DEV_LOGIN_ENABLED=true 로 띄워 주세요.'
      : `로그인하지 못했어요: ${e?.message ?? e}`
  }
})
</script>

<template>
  <p class="dev">{{ message }}</p>
</template>

<style scoped>
.dev { padding: 40px 0; text-align: center; color: var(--color-text-muted); }
</style>
