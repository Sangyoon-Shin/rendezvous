<script setup>
import { computed } from 'vue'

/** 상권 활성도 1 ~ 5단계 그림 (D-107): 활발할수록 초록에서 빨강으로, 파동이 빠르고 크게 퍼진다. */
const props = defineProps({ level: { type: Number, required: true } })

const STEPS = [
  { color: '#22a565', beat: 4.4, rings: 2, fill: 0.1, line: 1.5, grow: 1.05 },
  { color: '#7dbb2e', beat: 3.2, rings: 2, fill: 0.14, line: 2, grow: 1.1 },
  { color: '#f0b429', beat: 2.2, rings: 3, fill: 0.18, line: 2.5, grow: 1.18 },
  { color: '#f2802b', beat: 1.4, rings: 3, fill: 0.22, line: 3, grow: 1.28 },
  { color: '#e5383b', beat: 0.8, rings: 3, fill: 0.3, line: 4, grow: 1.45 },
]
const step = computed(() => STEPS[props.level - 1])
</script>

<template>
  <svg class="mark" width="76" height="76" viewBox="0 0 104 104" role="img" :aria-label="`상권 활성도 5단계 중 ${level}단계`"
    :style="{ '--beat': step.beat + 's', '--grow': step.grow }">
    <circle v-for="k in step.rings" :key="level + '-' + k" class="ring" cx="52" cy="52" r="49" :fill="step.color" :stroke="step.color"
      :fill-opacity="step.fill" :stroke-width="step.line" :style="{ animationDelay: -step.beat * (k - 1) / step.rings + 's' }" />
    <circle class="heart" cx="52" cy="52" r="12" :fill="step.color" />
  </svg>
</template>

<style scoped>
.mark { display: block; overflow: visible; }
.ring, .heart { transform-box: fill-box; transform-origin: center; }
.ring { animation: ring var(--beat) linear infinite; }
.heart { animation: heart var(--beat) ease-in-out infinite; }
@keyframes ring { from { transform: scale(.2); opacity: .85; } to { transform: scale(1); opacity: 0; } }
@keyframes heart { 0%, 45%, 100% { transform: scale(1); } 15% { transform: scale(var(--grow)); } 30% { transform: scale(1.03); } }
@media (prefers-reduced-motion: reduce) {
  .ring, .heart { animation: none; }
  .ring { opacity: .35; }
}
</style>
