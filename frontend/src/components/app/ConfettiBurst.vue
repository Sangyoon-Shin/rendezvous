<script setup>
/**
 * 폭죽 (12-19 개편): 링크가 만들어지는 등 한 단계가 끝났을 때 가운데에서 색종이가 한 번 터진다.
 * 부모 기준 가운데 위쪽에서 터지므로 부모에 position: relative 를 준다. 움직임 줄이기 설정이면 그리지 않는다.
 * wide 면 화면 양쪽 아래에서 가운데로 크게 쏘아 올린다 (만날 곳 확정, 12-22).
 */
const props = defineProps({
  wide: { type: Boolean, default: false },
  /** wide 폭죽을 몇 초 뒤에 터뜨릴지 (랑이가 도장을 찍는 순간에 맞춘다) */
  after: { type: Number, default: 0 },
})
const COLORS = ['#ff7ab6', '#8b5cf6', '#ffc83d', '#34d399', '#60a5fa', '#ff4f9a']
function shot(i) {
  const left = i % 2 === 0
  return {
    left,
    x: (left ? 1 : -1) * (4 + Math.random() * 52) + 'vw',
    y: -(38 + Math.random() * 54) + 'vh',
    r: Math.round(Math.random() * 1080 - 540) + 'deg',
    color: ['#ff7ab6', '#8b5cf6', '#c6f22e', '#ffc83d', '#60a5fa'][i % 5],
    round: i % 4 === 0,
    delay: props.after + Math.random() * 0.25 + (i % 3 === 0 ? 0.55 : 0) + 's',
  }
}
const shots = props.wide ? Array.from({ length: 110 }, (_, i) => shot(i)) : []
const pieces = props.wide ? [] : Array.from({ length: 36 }, (_, i) => {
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
  <Teleport v-if="wide" to="body">
    <div class="shots" aria-hidden="true">
      <span v-for="(p, i) in shots" :key="i" class="shots__bit" :class="{ 'shots__bit--round': p.round, 'shots__bit--left': p.left }"
        :style="{ '--x': p.x, '--y': p.y, '--r': p.r, background: p.color, animationDelay: p.delay }" />
    </div>
  </Teleport>
  <div v-else class="confetti" aria-hidden="true">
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
.shots { position: fixed; inset: 0; z-index: 95; overflow: hidden; pointer-events: none; }
.shots__bit { position: absolute; right: -12px; bottom: -16px; width: 9px; height: 15px; border-radius: 2px; opacity: 0; animation: shoot 2.8s linear forwards; }
.shots__bit--left { right: auto; left: -12px; }
.shots__bit--round { width: 10px; height: 10px; border-radius: 50%; }
@keyframes shoot {
  0% { transform: translate(0, 0) rotate(0); opacity: 1; animation-timing-function: cubic-bezier(.1,.7,.3,1); }
  40% { transform: translate(var(--x), var(--y)) rotate(calc(var(--r) * .6)); opacity: 1; animation-timing-function: cubic-bezier(.5,0,.8,.6); }
  85% { opacity: 1; }
  100% { transform: translate(calc(var(--x) * 1.08), 4vh) rotate(var(--r)); opacity: 0; }
}
@media (prefers-reduced-motion: reduce) { .confetti, .shots { display: none; } }
</style>
