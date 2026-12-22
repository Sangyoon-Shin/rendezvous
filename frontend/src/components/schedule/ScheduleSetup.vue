<script setup>
import { computed } from 'vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import FormField from '@/components/base/FormField.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'
import MonthCalendar from '@/components/schedule/MonthCalendar.vue'
import { defaultEnd, timeOptions } from '@/utils/schedule'

/**
 * 시간 정하는 방식 · 후보 날짜 · 방장 시간 (specs/003-schedule US1). 모임 만들기와 모임 화면(방장)이 같이 쓴다.
 * v-model: { mode: 'POLL' | 'HOST', candidateDates: [], time: { date, start, end } }
 */
const model = defineModel({ type: Object, required: true })
defineProps({ idPrefix: { type: String, default: 's' } })

const MODES = [
  { value: 'POLL', label: '참여자와 함께 정하기' },
  { value: 'HOST', label: '방장이 정하기' },
]
const MAX_DATES = 14
const START = timeOptions('start')
const END = timeOptions('end')

const dates = computed(() => model.value.candidateDates)
const timeInvalid = computed(() => model.value.mode === 'HOST' && model.value.time.start >= model.value.time.end
  && model.value.time.end !== '24:00')

function setDates(next) {
  model.value = { ...model.value, candidateDates: next }
}

function setMode(mode) {
  model.value = { ...model.value, mode }
}

/** 시작을 바꾸면 끝은 2시간 뒤로 맞춘다 (모임 만들기와 같게) */
function setTime(key, value) {
  const time = { ...model.value.time, [key]: value }
  if (key === 'start') time.end = defaultEnd(value)
  model.value = { ...model.value, time }
}
</script>

<template>
  <div class="setup">
    <ToggleGroup :model-value="model.mode" :options="MODES" label="시간 정하는 방식" @update:model-value="setMode" />

    <!-- 12-19 개편: 날짜는 달력으로 (누르거나 끌어서) -->
    <MonthCalendar v-if="model.mode === 'POLL'" :model-value="dates" :max-count="MAX_DATES" @update:model-value="setDates" />

    <div v-else class="host-time">
      <MonthCalendar class="host-time__cal" single :model-value="model.time.date ? [model.time.date] : []"
        @update:model-value="setTime('date', $event[0] ?? '')" />
      <FormField label="시작" :for="idPrefix + '-hstart'">
        <BaseSelect :id="idPrefix + '-hstart'" :model-value="model.time.start" :options="START"
          @update:model-value="setTime('start', $event)" />
      </FormField>
      <FormField label="끝" :for="idPrefix + '-hend'">
        <BaseSelect :id="idPrefix + '-hend'" :model-value="model.time.end" :options="END"
          @update:model-value="setTime('end', $event)" />
      </FormField>
      <p v-if="timeInvalid" class="bad">끝 시각이 시작보다 늦어야 해요.</p>
    </div>
  </div>
</template>

<style scoped>
.setup {
  display: grid;
  gap: var(--space-3);
}
.muted {
  margin: 0;
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}
.bad {
  margin: 0;
  color: var(--color-bad);
  font-size: var(--font-sm);
}
.chips {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}
.chips li {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  padding: 0 0 0 var(--space-3);
  border: 1px solid var(--color-border-strong);
  border-radius: 999px;
  font-weight: 700;
}
.host-time {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-3);
}
.host-time__cal { grid-column: 1 / -1; }
.host-time .bad {
  grid-column: 1 / -1;
}
@media (max-width: 480px) {
  .host-time {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
