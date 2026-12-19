<script setup>
/**
 * AI 답을 기다리는 동안 도는 점 원 (12-19, 상윤 요청: uiverse.io abrahamcalsin/serious-turkey-52, MIT).
 * 점마다 로고 베리 그라데이션 색을 나눠 칠했다. label 은 화면 읽기용.
 */
defineProps({
  size: { type: Number, default: 40 },
  label: { type: String, default: '불러오는 중' },
})
const COLORS = ['#ff4f9a', '#ff6fae', '#f06bd0', '#d561e6', '#b95af0', '#a052f2', '#8b47ef', '#7c3aed']
</script>

<template>
  <span class="dot-spinner" role="status" :aria-label="label" :style="{ '--uib-size': size + 'px' }">
    <span v-for="(c, i) in COLORS" :key="i" class="dot-spinner__dot" :style="{ '--c': c }" />
  </span>
</template>

<style scoped>
.dot-spinner { --uib-speed: .9s; position: relative; display: inline-flex; align-items: center; justify-content: flex-start; flex: none;
  height: var(--uib-size); width: var(--uib-size); }
.dot-spinner__dot { position: absolute; top: 0; left: 0; display: flex; align-items: center; justify-content: flex-start; height: 100%; width: 100%; }
.dot-spinner__dot::before { content: ''; height: 20%; width: 20%; border-radius: 50%; background-color: var(--c); transform: scale(0); opacity: .5;
  animation: dot-pulse calc(var(--uib-speed) * 1.111) ease-in-out infinite; box-shadow: 0 0 16px color-mix(in srgb, var(--c) 45%, transparent); }
.dot-spinner__dot:nth-child(2) { transform: rotate(45deg); }
.dot-spinner__dot:nth-child(2)::before { animation-delay: calc(var(--uib-speed) * -0.875); }
.dot-spinner__dot:nth-child(3) { transform: rotate(90deg); }
.dot-spinner__dot:nth-child(3)::before { animation-delay: calc(var(--uib-speed) * -0.75); }
.dot-spinner__dot:nth-child(4) { transform: rotate(135deg); }
.dot-spinner__dot:nth-child(4)::before { animation-delay: calc(var(--uib-speed) * -0.625); }
.dot-spinner__dot:nth-child(5) { transform: rotate(180deg); }
.dot-spinner__dot:nth-child(5)::before { animation-delay: calc(var(--uib-speed) * -0.5); }
.dot-spinner__dot:nth-child(6) { transform: rotate(225deg); }
.dot-spinner__dot:nth-child(6)::before { animation-delay: calc(var(--uib-speed) * -0.375); }
.dot-spinner__dot:nth-child(7) { transform: rotate(270deg); }
.dot-spinner__dot:nth-child(7)::before { animation-delay: calc(var(--uib-speed) * -0.25); }
.dot-spinner__dot:nth-child(8) { transform: rotate(315deg); }
.dot-spinner__dot:nth-child(8)::before { animation-delay: calc(var(--uib-speed) * -0.125); }
@keyframes dot-pulse { 0%, 100% { transform: scale(0); opacity: .5; } 50% { transform: scale(1); opacity: 1; } }
@media (prefers-reduced-motion: reduce) { .dot-spinner__dot::before { animation-duration: 3s; } }
</style>
