<script setup>
/**
 * 하단 탭 (W-9.6, DESIGN.md 3장): 홈 · 내 모임 · (+ 모임 만들기) · 친구 · MY.
 * data-tour 는 첫 실행 사용법(CoachMarks)이 가리키는 자리다.
 */
import { RouterLink, useRoute } from 'vue-router'

const route = useRoute()
const TABS = [
  { to: '/', label: '홈', tour: 'home', exact: true, d: 'M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z' },
  { to: '/me/meetings', label: '내 모임', tour: 'meetings', d: 'M4 6h16M4 12h16M4 18h10' },
  { fab: true },
  { to: '/me/friends', label: '친구', tour: 'friends', d: 'M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z M2 21c.8-3.6 3.6-6 7-6s6.2 2.4 7 6 M16 3.5a4 4 0 0 1 0 7 M18.5 15c1.9.8 3 2.9 3.5 6' },
  { to: '/me', label: 'MY', tour: 'my', exact: true, d: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8z M4 21c1-4 4-6 8-6s7 2 8 6' },
]
const active = (t) => (t.exact ? route.path === t.to : route.path.startsWith(t.to))
</script>

<template>
  <nav class="tabbar" aria-label="아래 탭">
    <template v-for="(t, i) in TABS" :key="i">
      <div v-if="t.fab" class="tabbar__fab-wrap">
        <RouterLink to="/meetings/new" class="tabbar__fab" data-tour="create" aria-label="모임 만들기">
          <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" aria-hidden="true"><path d="M12 5v14M5 12h14" /></svg>
        </RouterLink>
      </div>
      <RouterLink v-else :to="t.to" class="tabbar__item" :class="{ 'is-active': active(t) }" :data-tour="t.tour"
                  :aria-current="active(t) ? 'page' : undefined">
        <svg width="22" height="22" viewBox="0 0 24 24" :fill="active(t) && t.tour === 'home' ? 'currentColor' : 'none'" stroke="currentColor"
             stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path :d="t.d" /></svg>
        <span>{{ t.label }}</span>
      </RouterLink>
    </template>
  </nav>
</template>

<style scoped>
.tabbar {
  position: fixed;
  z-index: 30;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  height: calc(var(--tabbar-height) + env(safe-area-inset-bottom, 0px));
  padding-bottom: env(safe-area-inset-bottom, 0px);
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  background: var(--color-header-bg);
  backdrop-filter: saturate(1.4) blur(12px);
  -webkit-backdrop-filter: saturate(1.4) blur(12px);
  border-top: 1px solid var(--color-border);
}
.tabbar__item {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  font-size: 11px;
  font-weight: 500;
  color: #b0b8c1;
  text-decoration: none;
}
.tabbar__item.is-active { color: var(--color-text); font-weight: 700; }
.tabbar__item:focus-visible, .tabbar__fab:focus-visible { outline: 2px solid var(--color-text); outline-offset: -4px; border-radius: 12px; }
.tabbar__fab-wrap { display: grid; place-items: center; }
/* 가운데 + : 잉크 원 + 로고 색 링이 천천히 돎 (테두리 자리에 원뿔 그라데이션) */
.tabbar__fab {
  margin-top: -26px;
  width: 58px;
  height: 58px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: var(--color-on-accent);
  border: 3px solid transparent;
  background:
    linear-gradient(var(--color-accent), var(--color-accent)) padding-box,
    conic-gradient(from var(--ang, 0deg), #ff4f9a, #a855f7, #7c3aed, #ff4f9a) border-box;
  box-shadow: 0 10px 24px -8px rgb(0 0 0 / .5);
  animation: fab-spin 6s linear infinite;
}
@property --ang { syntax: '<angle>'; inherits: false; initial-value: 0deg; }
@keyframes fab-spin { to { --ang: 360deg; } }
@media (prefers-reduced-motion: reduce) { .tabbar__fab { animation: none; } }
/* 웹(768px 이상)에서는 위 메뉴를 쓴다 */
@media (min-width: 768px) { .tabbar { display: none; } }
</style>
