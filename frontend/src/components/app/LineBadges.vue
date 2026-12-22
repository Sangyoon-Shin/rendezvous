<script setup>
import { computed } from 'vue'
import { parseLines } from '@/utils/subwayLines'

/** 지하철 노선 로고 (공식 노선색). lines: ["2호선", "신분당선"] 또는 "2호선, 신분당선" */
const props = defineProps({
  lines: { type: [Array, String], required: true },
})
const text = computed(() => (Array.isArray(props.lines) ? props.lines.join(', ') : props.lines))
const badges = computed(() => parseLines(text.value))
</script>

<template>
  <span v-if="badges.length" class="lines" role="img" :aria-label="text">
    <span v-for="l in badges" :key="l.name" class="line" :class="{ 'line--round': l.round }" :style="{ background: l.color }">{{ l.short }}</span>
  </span>
</template>

<style scoped>
.lines { display: inline-flex; flex-wrap: wrap; gap: 4px; }
.line { display: inline-grid; place-items: center; min-width: 26px; height: 26px; padding: 0 9px; border-radius: 13px; color: #fff; font-size: 12px; font-weight: 800; line-height: 1; white-space: nowrap; }
.line--round { width: 26px; padding: 0; }
</style>
