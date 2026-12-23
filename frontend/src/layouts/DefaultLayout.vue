<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import ThemeToggle from '@/components/base/ThemeToggle.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import TabBar from '@/components/app/TabBar.vue'
import SplashScreen from '@/components/app/SplashScreen.vue'
import CoachMarks from '@/components/app/CoachMarks.vue'
import UserAvatar from '@/components/app/UserAvatar.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { useAuthStore } from '@/stores/auth'
import { loginNotice } from '@/config/authLinks'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

onMounted(() => auth.check())

// 카카오 로그인 취소 · 실패 안내 (?login=..., 001-member US1-3 · US1-4)
const notice = computed(() => loginNotice(route.query.login))
function dismissNotice() {
  const { login, ...rest } = route.query
  router.replace({ query: rest })
}

// 첫 방문이면 시작 화면이 끝난 뒤 사용법 안내를 연다 (W-9.6). "사용법 다시 보기"로 언제든 다시
const tourOpen = ref(false)
// 다시 보기: 화면마다 한 번 뜨는 설명(FirstTip)도 처음 상태로 돌리고 홈에서 시작한다
window.addEventListener('rdv:tour', async () => {
  try { Object.keys(localStorage).filter((k) => k.startsWith('rdv-tip:')).forEach((k) => localStorage.removeItem(k)) } catch { /* 무시 */ }
  await router.push('/')
  tourPending.value = true
})
function onSplashDone() {
  let done = false
  try { done = localStorage.getItem('rdv-tour') === 'done' } catch { /* 저장 못 하면 매번 보일 수 있음 */ }
  if (!done) tourPending.value = true
}
// 홈의 버튼부터 짚어 주므로 홈에서만 연다 (D-104). 초대 링크로 먼저 들어온 사람은 홈에 처음 갔을 때 본다
const tourPending = ref(false)
watch([tourPending, () => route.path], ([pending, path]) => {
  if (!pending || path !== '/') return
  setTimeout(() => {
    if (route.path !== '/') return
    tourPending.value = false
    tourOpen.value = true
  }, 250)
})

async function signOut() {
  await auth.logout()
  router.push('/')
}
</script>

<template>
  <!-- W-9.6 앱 틀 (frontend/DESIGN.md 3장): 폰(768px 미만)은 위 워드마크 바 + 아래 탭, 웹(768px 이상)은 위 메뉴 바 + 넓은 본문 -->
  <div class="app">
    <SplashScreen @done="onSplashDone" />

    <header class="topbar">
      <div class="topbar__inner">
        <RouterLink to="/" class="topbar__brand" aria-label="랑데부 홈"><span class="wordmark">Rendezvous</span></RouterLink>
        <!-- 웹에서만 보이는 메뉴 (폰에서는 아래 탭). 빠른 추천은 홈 입구로만 -->
        <nav class="topnav" aria-label="주 메뉴">
          <RouterLink to="/" class="topnav__link" :class="{ 'is-active': route.path === '/' }" data-tour="home">홈</RouterLink>
          <RouterLink to="/me/meetings" class="topnav__link" :class="{ 'is-active': route.path.startsWith('/me/meetings') }" data-tour="meetings">내 모임</RouterLink>
          <RouterLink to="/me/friends" class="topnav__link" :class="{ 'is-active': route.path.startsWith('/me/friends') }" data-tour="friends">친구</RouterLink>
          <RouterLink to="/guide" class="topnav__link" :class="{ 'is-active': route.path === '/guide' }">사용법</RouterLink>
          <RouterLink to="/me" class="topnav__link" :class="{ 'is-active': route.path === '/me' }" data-tour="my">마이페이지</RouterLink>
          <RouterLink to="/meetings/new" class="topnav__create" data-tour="create">+ 모임 만들기</RouterLink>
        </nav>
        <div class="topbar__right">
          <template v-if="auth.checked">
            <RouterLink v-if="auth.loggedIn" to="/me" class="topbar__me"><UserAvatar :src="auth.avatarUrl" :name="auth.me.nickname" :size="26" />{{ auth.me.nickname }}</RouterLink>
            <a v-else :href="auth.loginUrl(route.fullPath)" class="topbar__login">카카오로 시작</a>
          </template>
          <!-- 폰은 위 메뉴가 없어서 사용법을 아이콘으로 둔다 (웹은 위 메뉴 "사용법"). 로그인 전에도 갈 수 있게 -->
          <RouterLink to="/guide" class="topbar__help" aria-label="사용법과 자주 묻는 질문" title="사용법"><RdvIcon name="help" :size="18" /></RouterLink>
          <ThemeToggle class="topbar__theme" />
        </div>
      </div>
    </header>

    <main class="app__main container" :class="{ 'app__main--narrow': route.path === '/me' || route.path.startsWith('/me/') }">
      <BaseAlert v-if="notice" tone="warning" class="app__notice" :title="notice">
        <button type="button" class="app__link" @click="dismissNotice">닫기</button>
      </BaseAlert>
      <RouterView />

      <!-- 바닥: 지도와 버스 노선 데이터 출처만 (서울 노선 정보는 출처 표시 조건, D-110. 평가 · 상태 도구는 주소로 연다, 사용법 다시 보기는 마이페이지) -->
      <footer class="app__footer">
        <span>지도 데이터 <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">© OpenStreetMap</a>, 카카오, 버스 노선 서울특별시, 경기도, 인천광역시</span>
      </footer>
    </main>

    <TabBar />
    <CoachMarks :open="tourOpen" @close="tourOpen = false" />
  </div>
</template>

<style scoped>
/* 색 · 글꼴은 assets/main.css 토큰만 쓴다. 폰(768px 미만) = 앱 모양, 웹 = 위 메뉴 + 넓은 본문 */
.app {
  min-height: 100vh;
  background: var(--color-bg);
  color: var(--color-text);
  display: flex;
  flex-direction: column;
}
.topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  padding-top: env(safe-area-inset-top, 0px);
  background: var(--color-header-bg);
  backdrop-filter: saturate(1.4) blur(12px);
  -webkit-backdrop-filter: saturate(1.4) blur(12px);
  border-bottom: 1px solid var(--color-border);
}
.topbar__inner { max-width: 1080px; margin: 0 auto; height: 64px; padding: 0 24px; display: flex; align-items: center; gap: 24px; }
.topbar__brand { text-decoration: none; font-size: 26px; display: inline-flex; flex: none; }
.topbar__right { margin-left: auto; display: flex; align-items: center; gap: 8px; }
.topbar__me { display: inline-flex; align-items: center; gap: 8px; max-width: 12em; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 14px; font-weight: 600; text-decoration: none; padding: 4px 12px 4px 4px; border-radius: 999px; background: var(--color-fill); }
.topbar__login { white-space: nowrap; font-size: 13px; font-weight: 700; text-decoration: none; padding: 8px 14px; border-radius: var(--radius-sm); background: var(--color-primary); color: var(--color-on-primary); }
.topbar__theme :deep(.theme-toggle__label) { display: none; }
.topbar__help { display: none; }
.topnav { display: flex; align-items: center; gap: 4px; }
.topnav__link { padding: 8px 12px; border-radius: var(--radius-sm); font-size: 15px; font-weight: 500; color: var(--color-text-muted); text-decoration: none; white-space: nowrap; }
.topnav__link:hover { color: var(--color-text); background: var(--color-fill); }
.topnav__link.is-active { color: var(--color-accent-text); font-weight: 700; }
.topnav__create { margin-left: 8px; padding: 8px 14px; border-radius: var(--radius-sm); font-size: 14px; font-weight: 700; text-decoration: none; white-space: nowrap; color: var(--color-on-primary); border: 0;
  background: var(--color-primary); }
.app__main { flex: 1; width: 100%; padding-top: 28px; padding-bottom: 56px; }
.app__main--narrow { max-width: 760px; }
.app__notice { margin-bottom: 16px; }
.app__footer { margin-top: 48px; font-size: 12px; color: var(--color-text); text-align: center; }
.app__footer a { color: inherit; }
.app__link { border: 0; background: none; padding: 0; font: inherit; color: var(--color-text-muted); text-decoration: underline; cursor: pointer; box-shadow: none; }
.app__credit { flex-basis: 100%; }

/* 폰: 위는 로고 바만, 메뉴는 아래 탭 */
@media (max-width: 767px) {
  .topbar { border-bottom: 0; }
  .topbar__inner { height: 56px; padding: 0 16px 0 18px; }
  .topbar__brand { font-size: 25px; }
  .topnav { display: none; }
  .topbar__right { gap: 6px; }
  .topbar__login { padding: 8px 12px; }
  .topbar__me { max-width: 6em; font-size: 13px; padding: 7px 10px; }
  .topbar__help { display: inline-grid; place-items: center; width: 40px; height: 40px; border: 1px solid var(--color-border); border-radius: 999px; background: var(--color-surface); color: var(--color-text-muted); }
  .topbar__help:hover { color: var(--color-text); border-color: var(--color-border-strong); }
  .app__main { padding-top: 12px; padding-bottom: calc(var(--tabbar-height) + 40px + env(safe-area-inset-bottom, 0px)); }
  .app__footer { margin-top: 40px; }
}
/* 태블릿: 메뉴 글자를 조금 줄인다 */
/* 아주 좁은 폰(360 미만): 로고 · 로그인 버튼을 줄여 한 줄에 */
@media (max-width: 359px) {
  .topbar__inner { padding: 0 12px 0 14px; }
  .topbar__brand { font-size: 21px; }
  .topbar__right { gap: 4px; }
  .topbar__login { padding: 7px 10px; font-size: 12px; }
  .topbar__help { width: 36px; height: 36px; }
}
@media (min-width: 768px) and (max-width: 1023px) {
  .topbar__inner { gap: 12px; padding: 0 16px; }
  .topnav__link { padding: 8px 8px; font-size: 14px; }
  .topbar__me { display: none; }
}
</style>
