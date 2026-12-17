<script setup>
import { computed, onMounted } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import ThemeToggle from '@/components/base/ThemeToggle.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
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

async function signOut() {
  await auth.logout()
  router.push('/')
}
</script>

<template>
  <div class="layout">
    <header class="layout__header">
      <div class="container layout__bar">
        <RouterLink to="/" class="brand">MeetPoint</RouterLink>
        <nav class="nav" aria-label="주 메뉴">
          <RouterLink to="/meetings/new">모임 만들기</RouterLink>
          <RouterLink to="/prototype">추천 받기</RouterLink>
          <template v-if="auth.checked">
            <RouterLink v-if="auth.loggedIn" to="/me/meetings">내 모임</RouterLink>
            <RouterLink v-if="auth.loggedIn" to="/me/friends">친구</RouterLink>
            <RouterLink v-if="auth.loggedIn" to="/me/places">내 장소</RouterLink>
            <span v-if="auth.loggedIn" class="nav__me">
              <RouterLink to="/me" class="nav__nick"><strong>{{ auth.me.nickname }}</strong>님</RouterLink>
              <button type="button" class="nav__link" @click="signOut">로그아웃</button>
            </span>
            <a v-else :href="auth.loginUrl(route.fullPath)" class="nav__login">카카오로 시작하기</a>
          </template>
          <ThemeToggle class="nav__theme" />
        </nav>
      </div>
    </header>

    <main class="layout__main container">
      <BaseAlert v-if="notice" tone="warning" class="layout__notice" :title="notice">
        <button type="button" class="nav__link" @click="dismissNotice">닫기</button>
      </BaseAlert>
      <RouterView />
    </main>

    <footer class="layout__footer">
      <div class="container layout__footer-row">
        <span>
          MeetPoint · 명세서 v2.5 1단계 프로토타입 (수도권) · 공원 데이터
          <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">© OpenStreetMap contributors</a>
        </span>
        <!-- 평가·운영 도구: 참여자용 주 메뉴와 섞지 않는다 -->
        <nav class="tools" aria-label="평가·운영 도구">
          <RouterLink to="/evaluation">평가 집계</RouterLink>
          <RouterLink to="/status">시스템 상태</RouterLink>
        </nav>
      </div>
    </footer>
  </div>
</template>

<style scoped>
/* 색·글꼴은 assets/main.css 토큰만 쓴다 (D-64: 화면별 덮어쓰기 없음) */
.layout {
  color: var(--color-text);
  background: var(--color-bg);
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}
.layout__header {
  position: sticky;
  top: 0;
  z-index: 10;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-header-bg);
  backdrop-filter: saturate(1.4) blur(8px);
}
.layout__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 62px;
  padding-block: 9px;
}
.brand {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-weight: 800;
  font-size: 18px;
  letter-spacing: var(--tracking-heading);
  color: var(--color-text);
  text-decoration: none;
}
.brand::before {
  content: '';
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--color-accent);
  box-shadow: 0 0 0 4px var(--color-accent-bg);
}
.nav {
  display: flex;
  align-items: center;
  gap: 6px 16px;
  flex-wrap: wrap;
  font-size: 14px;
}
.nav a {
  color: var(--color-text-muted);
  text-decoration: none;
}
.nav a {
  padding: 6px 10px;
  border-radius: 999px;
}
.nav__theme {
  margin-left: 6px;
}
/* 로그인 (001-member): 카카오 노란색은 쓰지 않고 기존 강조 토큰을 쓴다 (D-64) */
.nav .nav__login {
  color: var(--color-on-accent);
  background: var(--color-accent);
  font-weight: 700;
}
.nav__me {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--color-text-muted);
}
.nav .nav__nick {
  padding: 0;
  color: var(--color-text-muted);
}
.nav__link {
  border: 0;
  background: none;
  padding: 0;
  font: inherit;
  color: var(--color-text-muted);
  text-decoration: underline;
  cursor: pointer;
}
.layout__notice {
  margin-bottom: 16px;
}
.nav a:hover {
  color: var(--color-text);
}
.nav a.router-link-exact-active {
  color: var(--color-accent-text);
  background: var(--color-accent-bg);
  font-weight: 700;
}
.layout__main {
  flex: 1;
  padding-top: 32px;
  padding-bottom: 48px;
}
.layout__footer {
  border-top: 1px solid var(--color-border);
  font-size: 12px;
  color: var(--color-text-muted);
  padding: 16px 0;
}
.layout__footer-row {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 8px 16px;
}
.tools {
  display: flex;
  gap: 4px 14px;
}
.tools a {
  color: var(--color-text-muted);
}
.tools a.router-link-exact-active {
  color: var(--color-accent-text);
  font-weight: 700;
}
@media (max-width: 600px) {
  /* 고정 헤더가 화면을 덜 가리게 한 줄로 */
  .layout__bar { min-height: 56px; padding-block: 6px; }
  .brand { font-size: 17px; }
  .nav { gap: 2px; flex-wrap: nowrap; font-size: 14px; }
  .nav a { padding: 6px 10px; white-space: nowrap; }
  .nav a, .tools a { display: inline-flex; align-items: center; min-height: 44px; }
  .layout__main { padding-top: 21px; }
}
</style>
