<script setup>
import { RouterLink, RouterView } from 'vue-router'
</script>

<template>
  <div class="layout">
    <header class="layout__header">
      <div class="container layout__bar">
        <RouterLink to="/" class="brand">MeetPoint</RouterLink>
        <nav class="nav">
          <RouterLink to="/meetings/new">모임 만들기</RouterLink>
          <RouterLink to="/prototype">추천 받기</RouterLink>
          <RouterLink to="/evaluation">평가 집계</RouterLink>
          <RouterLink to="/">상태</RouterLink>
        </nav>
      </div>
    </header>

    <main class="layout__main container">
      <RouterView />
    </main>

    <footer class="layout__footer">
      <div class="container">MeetPoint · 명세서 v2.5 1단계 프로토타입 (서울)</div>
    </footer>
  </div>
</template>

<style scoped>
.layout {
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
  height: 56px;
}
.brand {
  font-weight: 700;
  font-size: 18px;
  color: var(--color-text);
  text-decoration: none;
}
.nav {
  display: flex;
  gap: 16px;
  font-size: 14px;
}
.nav a {
  color: var(--color-text-muted);
  text-decoration: none;
}
.nav a.router-link-exact-active {
  color: var(--color-text);
  font-weight: 600;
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
</style>
