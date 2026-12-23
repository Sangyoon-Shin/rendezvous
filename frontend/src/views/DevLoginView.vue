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
const asking = ref(false)
const name = ref('')

// ?as= 가 없으면 이름을 받는다 (여러 사람이 각자 폰으로 처음부터 해 볼 때)
onMounted(() => {
  const nickname = String(route.query.as || '').trim()
  if (nickname) login(nickname)
  else asking.value = true
})

function submit() {
  const nickname = name.value.trim()
  if (!nickname) return
  asking.value = false
  login(nickname)
}

async function login(raw) {
  const nickname = raw.slice(0, 20)
  const next = String(route.query.next || '/')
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
}
</script>

<template>
  <form v-if="asking" class="dev" @submit.prevent="submit">
    <p class="dev__title">테스트로 들어가기</p>
    <input v-model="name" class="dev__input" maxlength="20" placeholder="이름을 입력하세요" autofocus>
    <button class="dev__btn" type="submit" :disabled="!name.trim()">들어가기</button>
  </form>
  <p v-else class="dev">{{ message }}</p>
</template>

<style scoped>
.dev { padding: 40px 0; text-align: center; color: var(--color-text-muted); }
form.dev { display: grid; gap: 12px; max-width: 320px; margin: 0 auto; }
.dev__title { margin: 0; font-size: 20px; font-weight: 700; color: var(--color-text); }
.dev__input { height: 48px; padding: 0 14px; border: 1px solid var(--color-border); border-radius: 12px; font-size: 16px; }
.dev__btn { height: 48px; border: 0; border-radius: 12px; background: var(--color-primary); color: var(--color-on-primary); font-size: 16px; font-weight: 700; }
.dev__btn:disabled { opacity: .4; }
</style>
