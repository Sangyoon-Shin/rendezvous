<script setup>
/**
 * 폭죽 (12-19 개편): 링크가 만들어지는 등 한 단계가 끝났을 때 가운데에서 색종이가 한 번 터진다.
 * 부모 기준 가운데 위쪽에서 터지므로 부모에 position: relative 를 준다. 움직임 줄이기 설정이면 그리지 않는다.
 */
const COLORS = ['#ff7ab6', '#8b5cf6', '#ffc83d', '#34d399', '#60a5fa', '#ff4f9a']
const pieces = Array.from({ length: 36 }, (_, i) => {
  const angle = (Math.PI * 2 * i) / 36 + (Math.random() - 0.5) * 0.4
  const dist = 120 + Math.random() * 120
  return {
    x: Math.cos(angle) * dist,
    y: Math.sin(angle) * dist * 0.8 - 40,
    r: Math.round(Math.random() * 540 - 270),
    color: COLORS[i % COLORS.length],
    round: i % 3 === 0,
    delay: Math.random() * 0.12,
  }
})
</script>

<template>
  <div class="confetti" aria-hidden="true">
    <span v-for="(p, i) in pieces" :key="i" class="confetti__bit" :class="{ 'confetti__bit--round': p.round }"
      :style="{ '--x': p.x + 'px', '--y': p.y + 'px', '--r': p.r + 'deg', background: p.color, animationDelay: p.delay + 's' }" />
  </div>
</template>

<style scoped>
.confetti { position: absolute; left: 50%; top: 38%; width: 0; height: 0; pointer-events: none; z-index: 2; }
.confetti__bit { position: absolute; width: 8px; height: 13px; border-radius: 2px; opacity: 0; animation: burst 1.4s cubic-bezier(.15,.7,.3,1) forwards; }
.confetti__bit--round { width: 9px; height: 9px; border-radius: 50%; }
@keyframes burst {
  0% { transform: translate(0, 0) rotate(0) scale(.4); opacity: 1; }
  70% { opacity: 1; }
  100% { transform: translate(var(--x), calc(var(--y) + 90px)) rotate(var(--r)) scale(1); opacity: 0; }
}
@media (prefers-reduced-motion: reduce) { .confetti { display: none; } }
</style>
