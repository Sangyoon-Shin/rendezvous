<script setup>
import { computed, ref } from 'vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import FormField from '@/components/base/FormField.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'
import { addDays, dateLabel, timeOptions, todaySeoul } from '@/utils/schedule'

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
const today = todaySeoul()
const maxDate = addDays(today, 60)
const picking = ref('')
const START = timeOptions('start')
const END = timeOptions('end')

const dates = computed(() => model.value.candidateDates)
const timeInvalid = computed(() => model.value.mode === 'HOST' && model.value.time.start >= model.value.time.end
  && model.value.time.end !== '24:00')

function addDate() {
  const d = picking.value
  if (!d || dates.value.includes(d) || dates.value.length >= MAX_DATES) return
  model.value = { ...model.value, candidateDates: [...dates.value, d].sort() }
  picking.value = ''
}

function removeDate(d) {
  model.value = { ...model.value, candidateDates: dates.value.filter((x) => x !== d) }
}

function setMode(mode) {
  model.value = { ...model.value, mode }
}

function setTime(key, value) {
  model.value = { ...model.value, time: { ...model.value.time, [key]: value } }
}
</script>

<template>
  <div class="setup">
    <ToggleGroup :model-value="model.mode" :options="MODES" label="시간 정하는 방식" @update:model-value="setMode" />
    <p class="muted">
      {{ model.mode === 'POLL'
        ? '후보 날짜만 고르면, 참여자가 날짜마다 되는 시간을 넣어요. 겹치는 시간을 보고 방장이 확정해요.'
        : '방장이 날짜와 시간을 정해요. 참여자는 괜찮은지만 표시해요.' }}
    </p>

    <template v-if="model.mode === 'POLL'">
      <div class="add">
        <FormField :label="`후보 날짜 (${dates.length}/${MAX_DATES})`" :for="idPrefix + '-date'">
          <input :id="idPrefix + '-date'" v-model="picking" type="date" :min="today" :max="maxDate" @change="addDate" />
        </FormField>
      </div>
      <ul v-if="dates.length" class="chips" aria-label="고른 후보 날짜">
        <li v-for="d in dates" :key="d">
          {{ dateLabel(d) }}
          <BaseButton variant="link" :aria-label="dateLabel(d) + ' 빼기'" @click="removeDate(d)">빼기</BaseButton>
        </li>
      </ul>
      <p v-else class="muted">날짜를 하나 이상 골라 주세요.</p>
    </template>

    <div v-else class="host-time">
      <FormField label="날짜" :for="idPrefix + '-hdate'">
        <input :id="idPrefix + '-hdate'" :value="model.time.date" type="date" :min="today" :max="maxDate"
          @input="setTime('date', $event.target.value)" />
      </FormField>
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
.host-time .bad {
  grid-column: 1 / -1;
}
@media (max-width: 480px) {
  .host-time {
    grid-template-columns: 1fr 1fr;
  }
  .host-time > :first-child {
    grid-column: 1 / -1;
  }
}
</style>
