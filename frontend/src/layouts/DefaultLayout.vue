<script setup>
import { computed, onMounted, ref } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import ThemeToggle from '@/components/base/ThemeToggle.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import TabBar from '@/components/app/TabBar.vue'
import SplashScreen from '@/components/app/SplashScreen.vue'
import CoachMarks from '@/components/app/CoachMarks.vue'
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
function onSplashDone() {
  let done = false
  try { done = localStorage.getItem('rdv-tour') === 'done' } catch { /* 저장 못 하면 매번 보일 수 있음 */ }
  if (!done) setTimeout(() => { tourOpen.value = true }, 250)
}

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
        <!-- 웹에서만 보이는 메뉴 (폰에서는 아래 탭) -->
        <nav class="topnav" aria-label="주 메뉴">
          <RouterLink to="/" class="topnav__link" :class="{ 'is-active': route.path === '/' }" data-tour="home">홈</RouterLink>
          <RouterLink to="/me/meetings" class="topnav__link" :class="{ 'is-active': route.path.startsWith('/me/meetings') }" data-tour="meetings">내 모임</RouterLink>
          <RouterLink to="/me/friends" class="topnav__link" :class="{ 'is-active': route.path.startsWith('/me/friends') }" data-tour="friends">친구</RouterLink>
          <RouterLink to="/prototype" class="topnav__link" :class="{ 'is-active': route.path.startsWith('/prototype') }">빠른 추천</RouterLink>
          <RouterLink to="/me" class="topnav__link" :class="{ 'is-active': route.path === '/me' }" data-tour="my">MY</RouterLink>
          <RouterLink to="/meetings/new" class="topnav__create" data-tour="create">+ 모임 만들기</RouterLink>
        </nav>
        <div class="topbar__right">
          <template v-if="auth.checked">
            <RouterLink v-if="auth.loggedIn" to="/me" class="topbar__me">{{ auth.me.nickname }}</RouterLink>
            <a v-else :href="auth.loginUrl(route.fullPath)" class="topbar__login">카카오로 시작</a>
          </template>
          <ThemeToggle class="topbar__theme" />
        </div>
      </div>
    </header>

    <main class="app__main container">
      <BaseAlert v-if="notice" tone="warning" class="app__notice" :title="notice">
        <button type="button" class="app__link" @click="dismissNotice">닫기</button>
      </BaseAlert>
      <RouterView />

      <footer class="app__footer">
        <button type="button" class="app__link" @click="tourOpen = true">사용법 다시 보기</button>
        <RouterLink to="/prototype">빠른 추천</RouterLink>
        <RouterLink to="/me/places">내 장소</RouterLink>
        <button v-if="auth.loggedIn" type="button" class="app__link" @click="signOut">로그아웃</button>
        <!-- 평가 · 운영 도구: 참여자용 탭과 섞지 않는다 -->
        <RouterLink to="/evaluation">평가 집계</RouterLink>
        <RouterLink to="/status">시스템 상태</RouterLink>
        <span class="app__credit">공원 데이터
          <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">© OpenStreetMap contributors</a></span>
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
.topbar__me { max-width: 9em; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 14px; font-weight: 600; text-decoration: none; padding: 7px 12px; border-radius: 999px; background: var(--color-fill); }
.topbar__login { font-size: 13px; font-weight: 700; text-decoration: none; padding: 8px 14px; border-radius: 999px; background: var(--color-accent); color: var(--color-on-accent); }
.topbar__theme :deep(.theme-toggle__label) { display: none; }
.topnav { display: flex; align-items: center; gap: 4px; }
.topnav__link { padding: 8px 12px; border-radius: 999px; font-size: 15px; font-weight: 500; color: var(--color-text-muted); text-decoration: none; white-space: nowrap; }
.topnav__link:hover { color: var(--color-text); background: var(--color-fill); }
.topnav__link.is-active { color: var(--color-text); font-weight: 700; }
.topnav__create { margin-left: 8px; padding: 8px 14px; border-radius: 999px; font-size: 14px; font-weight: 700; text-decoration: none; white-space: nowrap; color: var(--color-on-accent); border: 2px solid transparent;
  background: linear-gradient(var(--color-accent), var(--color-accent)) padding-box, var(--gradient-brand) border-box; }
.app__main { flex: 1; width: 100%; padding-top: 28px; padding-bottom: 56px; }
.app__notice { margin-bottom: 16px; }
.app__footer { margin-top: 48px; padding-top: 16px; border-top: 1px solid var(--color-border); display: flex; flex-wrap: wrap; gap: 8px 14px; font-size: 12px; color: var(--color-text-muted); }
.app__footer a { color: var(--color-text-muted); }
.app__link { border: 0; background: none; padding: 0; font: inherit; color: var(--color-text-muted); text-decoration: underline; cursor: pointer; box-shadow: none; }
.app__credit { flex-basis: 100%; }

/* 폰: 위는 로고 바만, 메뉴는 아래 탭 */
@media (max-width: 767px) {
  .topbar { border-bottom: 0; }
  .topbar__inner { height: 56px; padding: 0 16px 0 18px; }
  .topbar__brand { font-size: 25px; }
  .topnav { display: none; }
  .app__main { padding-top: 12px; padding-bottom: calc(var(--tabbar-height) + 40px + env(safe-area-inset-bottom, 0px)); }
  .app__footer { margin-top: 40px; }
}
/* 태블릿: 메뉴 글자를 조금 줄인다 */
@media (min-width: 768px) and (max-width: 1023px) {
  .topbar__inner { gap: 12px; padding: 0 16px; }
  .topnav__link { padding: 8px 8px; font-size: 14px; }
  .topbar__me { display: none; }
}
</style>
