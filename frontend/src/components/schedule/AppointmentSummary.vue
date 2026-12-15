<script setup>
import { computed } from 'vue'
import { timeLabel } from '@/utils/schedule'

/**
 * 모임 화면 맨 위 약속 요약 (specs/003-schedule US6, FR-030): 확정된 날짜 · 시간과 장소.
 * 방식이 없는 예전 모임에서는 아무것도 보이지 않는다.
 */
const props = defineProps({
  schedule: { type: Object, default: null },
  placeName: { type: String, default: '' },
})
const time = computed(() => props.schedule?.confirmedTime)
</script>

<template>
  <div v-if="schedule?.mode" class="summary" role="status">
    <span class="label">약속</span>
    <strong>{{ time ? timeLabel(time) : '시간은 아직 정하는 중' }}</strong>
    <span class="dot" aria-hidden="true">·</span>
    <strong>{{ placeName || '장소는 아직 정하는 중' }}</strong>
  </div>
</template>

<style scoped>
.summary {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: var(--space-2);
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-md);
  background: var(--color-accent-bg);
  color: var(--color-accent-text);
}
.label {
  font-size: var(--font-xs);
  font-weight: 800;
  border: 1px solid currentColor;
  border-radius: 999px;
  padding: 0 var(--space-2);
}
.dot {
  color: var(--color-text-muted);
}
</style>
