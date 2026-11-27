<script setup>
import { RouterLink, RouterView } from 'vue-router'
</script>

<template>
  <div class="layout">
    <header class="layout__header">
      <div class="container layout__bar">
        <RouterLink to="/" class="brand">MeetPoint</RouterLink>
        <nav class="nav" aria-label="주 메뉴">
          <RouterLink to="/meetings/new">모임 만들기</RouterLink>
          <RouterLink to="/prototype">추천 받기</RouterLink>
        </nav>
      </div>
    </header>

    <main class="layout__main container">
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
.layout {
  --font-editorial: Georgia, 'Batang', '바탕', serif;
  --color-bg: #f8f1e6;
  --color-surface: #fffaf2;
  --color-text: #322719;
  --color-text-muted: #665346;
  --color-border: #ded0c1;
  --color-accent: #8b3b27;
  --color-on-accent: #fffaf2;
  --color-accent-bg: #f0e0d2;
  --color-accent-text: #7d321f;
  color: var(--color-text);
  background: var(--color-bg);
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}
.layout__header {
  border-bottom: 1px solid var(--color-border);
  background: var(--color-surface);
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
  font-weight: 700;
  font-size: 18px;
  color: var(--color-text);
  text-decoration: none;
}
.nav {
  display: flex;
  gap: 6px 16px;
  flex-wrap: wrap;
  font-size: 14px;
}
.nav a {
  color: var(--color-text-muted);
  text-decoration: none;
}
.nav a.router-link-exact-active {
  color: var(--color-accent-text);
  font-weight: 700;
  text-underline-offset: 4px;
  text-decoration: underline;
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
  .layout__bar { flex-wrap: wrap; gap: 4px; }
  .nav { width: 100%; gap: 4px 14px; }
  .nav a, .tools a { display: inline-flex; align-items: center; min-height: 44px; }
  .layout__main { padding-top: 21px; }
}
@media (prefers-color-scheme: dark) {
  .layout {
    --color-bg: #241c18;
    --color-surface: #2d241e;
    --color-text: #faecdd;
    --color-text-muted: #d1bca9;
    --color-border: #554437;
    --color-accent: #efab90;
    --color-on-accent: #332119;
    --color-accent-bg: #422e25;
    --color-accent-text: #f7bc9f;
  }
}
</style>
