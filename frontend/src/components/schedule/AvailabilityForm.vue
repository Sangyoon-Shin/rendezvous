<script setup>
import { computed, ref, watch } from 'vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'
import { dateLabel, mergeRanges, timeOptions, todaySeoul, validRange } from '@/utils/schedule'

/**
 * 날짜별 가능 시간 입력 (specs/003-schedule US2). 날짜마다 종일 가능 · 시간 · 안 됨, 시간은 30분 단위 1 ~ 3개.
 * 저장하면 이전 응답을 통째로 바꾼다 (FR-011). 고르지 않은 날짜는 "응답 안 함".
 */
const props = defineProps({
  candidateDates: { type: Array, required: true },
  /** 저장된 응답 { date: { type, ranges } } (없으면 null) */
  initial: { type: Object, default: null },
  busy: { type: Boolean, default: false },
  who: { type: String, default: '' },
})
const emit = defineEmits(['save'])

const MAX_RANGES = 3
const TYPES = [
  { value: 'ALL_DAY', label: '종일 가능' },
  { value: 'RANGES', label: '시간 고르기' },
  { value: 'NONE', label: '안 돼요' },
]
const START = timeOptions('start')
const END = timeOptions('end')
const today = todaySeoul()

const draft = ref({})
const dirty = ref(false)

function reset() {
  const out = {}
  for (const d of props.candidateDates) {
    const a = props.initial?.[d]
    out[d] = a ? { type: a.type, ranges: a.ranges?.length ? a.ranges.map((r) => ({ ...r })) : [{ start: '18:00', end: '21:00' }] }
      : { type: null, ranges: [{ start: '18:00', end: '21:00' }] }
  }
  draft.value = out
  dirty.value = false
}
// 다른 사람의 저장 · 자동 갱신으로 바뀐 값은 내가 고치는 중이 아닐 때만 다시 채운다
watch(() => [props.candidateDates, props.initial], () => {
  if (!dirty.value) reset()
}, { immediate: true, deep: true })

function setType(d, type) {
  draft.value[d].type = draft.value[d].type === type ? null : type
  dirty.value = true
}
function addRange(d) {
  draft.value[d].ranges.push({ start: '12:00', end: '14:00' })
  dirty.value = true
}
function removeRange(d, i) {
  draft.value[d].ranges.splice(i, 1)
  dirty.value = true
}
function setRange(d, i, key, value) {
  draft.value[d].ranges[i][key] = value
  dirty.value = true
}

const invalid = computed(() => props.candidateDates.some((d) => draft.value[d]?.type === 'RANGES'
  && (!draft.value[d].ranges.length || draft.value[d].ranges.some((r) => !validRange(r)))))
const answered = computed(() => props.candidateDates.filter((d) => draft.value[d]?.type).length)

function submit() {
  const days = {}
  for (const d of props.candidateDates) {
    const a = draft.value[d]
    if (!a?.type) continue
    days[d] = a.type === 'RANGES' ? { type: 'RANGES', ranges: mergeRanges(a.ranges) } : { type: a.type }
  }
  emit('save', days)
  dirty.value = false
}
</script>

<template>
  <form class="form" @submit.prevent="submit">
    <p class="muted">{{ who ? who + '님의 ' : '' }}되는 시간을 날짜마다 골라 주세요. 고르지 않은 날짜는 "응답 안 함"이에요.</p>
    <fieldset v-for="d in candidateDates" :key="d" class="day" :disabled="d < today">
      <legend>{{ dateLabel(d) }}<span v-if="d < today" class="muted"> · 지난 날짜</span></legend>
      <ToggleGroup :model-value="draft[d]?.type" :options="TYPES" :label="dateLabel(d) + ' 응답'"
        @update:model-value="setType(d, $event)" />
      <div v-if="draft[d]?.type === 'RANGES'" class="ranges">
        <div v-for="(r, i) in draft[d].ranges" :key="i" class="range">
          <BaseSelect :model-value="r.start" :options="START" :aria-label="`${dateLabel(d)} ${i + 1}번째 시작`"
            @update:model-value="setRange(d, i, 'start', $event)" />
          <span aria-hidden="true">~</span>
          <BaseSelect :model-value="r.end" :options="END" :aria-label="`${dateLabel(d)} ${i + 1}번째 끝`"
            @update:model-value="setRange(d, i, 'end', $event)" />
          <BaseButton v-if="draft[d].ranges.length > 1" variant="link" @click="removeRange(d, i)">빼기</BaseButton>
          <span v-if="!validRange(r)" class="bad">끝이 시작보다 늦어야 해요</span>
        </div>
        <BaseButton v-if="draft[d].ranges.length < MAX_RANGES" variant="link" @click="addRange(d)">+ 시간 더하기</BaseButton>
      </div>
    </fieldset>
    <div class="row">
      <BaseButton type="submit" variant="primary" :disabled="busy || invalid || !answered">
        {{ busy ? '저장 중…' : '내 시간 저장' }}
      </BaseButton>
      <BaseButton v-if="dirty" variant="ghost" @click="reset">되돌리기</BaseButton>
    </div>
  </form>
</template>

<style scoped>
.form {
  display: grid;
  gap: var(--space-3);
}
.muted {
  margin: 0;
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}
.bad {
  color: var(--color-bad);
  font-size: var(--font-xs);
}
.day {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  padding: var(--space-3);
  margin: 0;
  display: grid;
  gap: var(--space-2);
  min-width: 0;
}
.day:disabled {
  opacity: 0.55;
}
legend {
  font-weight: 800;
  padding: 0 var(--space-1);
}
.ranges {
  display: grid;
  gap: var(--space-2);
}
.range {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}
.range :deep(.select) {
  width: auto;
  min-width: 96px;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}
</style>
