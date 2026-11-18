<script setup>
import { RouterLink, RouterView } from 'vue-router'
</script>

<template>
  <div class="layout">
    <header class="layout__header">
      <div class="container layout__bar">
        <RouterLink to="/" class="brand">MeetPoint</RouterLink>
        <span class="tag">개발 골격 단계</span>
      </div>
    </header>

    <main class="layout__main container">
      <RouterView />
    </main>

    <footer class="layout__footer">
      <div class="container">MeetPoint · 명세서 v2.2 기준 개발 중</div>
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
.tag {
  font-size: 12px;
  color: var(--color-text-muted);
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
