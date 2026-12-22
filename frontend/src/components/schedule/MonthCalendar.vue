<script setup>
/**
 * 달력으로 날짜 고르기 (12-19 개편, ufree 참고). 눌러서 켜고 끄고, 누른 채 끌면 지나간 날짜를 한 번에 칠한다.
 * 같은 주에서 이어진 날짜는 띠로 이어 보인다. 오늘에는 점, 지난 날 · max 뒤는 못 고른다.
 * - multi(기본): v-model 은 고른 날짜 배열(정렬), maxCount 까지
 * - single: v-model 은 날짜 하나만 든 배열
 */
import { computed, onBeforeUnmount, ref } from 'vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { addDays, dateLabel, todaySeoul } from '@/utils/schedule'

const model = defineModel({ type: Array, required: true })
const props = defineProps({
  single: { type: Boolean, default: false },
  maxCount: { type: Number, default: 14 },
  maxDays: { type: Number, default: 60 },
})

const DOW = ['일', '월', '화', '수', '목', '금', '토']
const today = todaySeoul()
const last = addDays(today, props.maxDays)
const view = ref(today.slice(0, 7)) // "YYYY-MM"

const picked = computed(() => new Set(model.value))
const title = computed(() => {
  const [y, m] = view.value.split('-').map(Number)
  return `${y}년 ${m}월`
})
const canPrev = computed(() => view.value > today.slice(0, 7))
const canNext = computed(() => view.value < last.slice(0, 7))

function shift(n) {
  const [y, m] = view.value.split('-').map(Number)
  const d = new Date(Date.UTC(y, m - 1 + n, 1))
  view.value = d.toISOString().slice(0, 7)
}

/** 이번 달 칸: 앞쪽 빈칸(null) + 날짜 */
const cells = computed(() => {
  const [y, m] = view.value.split('-').map(Number)
  const first = new Date(Date.UTC(y, m - 1, 1)).getUTCDay()
  const days = new Date(Date.UTC(y, m, 0)).getUTCDate()
  const out = Array.from({ length: first }, () => null)
  for (let d = 1; d <= days; d++) {
    const iso = `${view.value}-${String(d).padStart(2, '0')}`
    out.push({ iso, d, dow: (first + d - 1) % 7, off: iso < today || iso > last })
  }
  return out
})

/** 띠: 같은 주에서 앞 · 뒤 날짜도 골랐는가 */
function band(c) {
  if (!picked.value.has(c.iso)) return ''
  const prev = c.dow > 0 && picked.value.has(addDays(c.iso, -1))
  const next = c.dow < 6 && picked.value.has(addDays(c.iso, 1))
  return [prev && 'band-l', next && 'band-r'].filter(Boolean).join(' ')
}

function set(iso, on) {
  if (iso < today || iso > last) return
  if (props.single) {
    if (on) model.value = [iso]
    return
  }
  const has = picked.value.has(iso)
  if (on === has) return
  if (on && model.value.length >= props.maxCount) return
  model.value = on ? [...model.value, iso].sort() : model.value.filter((x) => x !== iso)
}

// ------------------------------------------------------------ 끌어서 칠하기
let drag = null
function dayAt(e) {
  const el = document.elementFromPoint(e.clientX, e.clientY)?.closest('[data-iso]')
  return el?.dataset.iso ?? null
}
function onDown(e, c) {
  if (c.off || (e.pointerType === 'mouse' && e.button !== 0)) return
  e.preventDefault()
  drag = { paint: props.single ? true : !picked.value.has(c.iso), last: c.iso }
  set(c.iso, drag.paint)
  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  window.addEventListener('pointercancel', onUp)
}
function onMove(e) {
  if (!drag || props.single) return
  const iso = dayAt(e)
  if (!iso || iso === drag.last) return
  // 빨리 끌어 건너뛴 날짜도 칠한다
  const [a, b] = iso < drag.last ? [iso, drag.last] : [drag.last, iso]
  for (let d = a; d <= b; d = addDays(d, 1)) set(d, drag.paint)
  drag.last = iso
}
function onUp() {
  drag = null
  window.removeEventListener('pointermove', onMove)
  window.removeEventListener('pointerup', onUp)
  window.removeEventListener('pointercancel', onUp)
}
onBeforeUnmount(onUp)

function onKey(c) {
  if (!c.off) set(c.iso, props.single ? true : !picked.value.has(c.iso))
}

/** "4일 선택 (12/19(토) ~ 12/22(화))" (이어진 날짜면 범위, 아니면 처음 · 끝) */
const summary = computed(() => {
  const v = model.value
  if (!v.length) return ''
  if (v.length === 1) return `${dateLabel(v[0])}`
  return `${v.length}일 선택 (${dateLabel(v[0])} ~ ${dateLabel(v[v.length - 1])})`
})
defineExpose({ summary })
</script>

<template>
  <div class="cal">
    <div class="cal__head">
      <span class="cal__icon" aria-hidden="true"><RdvIcon name="calendar" :size="18" /></span>
      <strong class="cal__title" aria-live="polite">{{ title }}</strong>
      <button type="button" class="cal__nav" :disabled="!canPrev" aria-label="이전 달" @click="shift(-1)"><RdvIcon name="chevron-left" :size="22" /></button>
      <button type="button" class="cal__nav" :disabled="!canNext" aria-label="다음 달" @click="shift(1)"><RdvIcon name="chevron" :size="22" /></button>
    </div>
    <div class="cal__grid" role="grid" :aria-label="title">
      <span v-for="(w, i) in DOW" :key="w" class="cal__dow" :class="{ sun: i === 0 }" role="columnheader">{{ w }}</span>
      <template v-for="(c, i) in cells" :key="c ? c.iso : 'e' + i">
        <span v-if="!c" class="cal__cell" />
        <span v-else class="cal__cell" :class="band(c)">
          <button type="button" class="cal__day"
            :class="{ on: picked.has(c.iso), sun: c.dow === 0, today: c.iso === today }"
            :data-iso="c.iso" :disabled="c.off" :aria-pressed="String(picked.has(c.iso))" :aria-label="dateLabel(c.iso)"
            @pointerdown="onDown($event, c)" @keydown.enter.prevent="onKey(c)" @keydown.space.prevent="onKey(c)" @click.prevent>
            {{ c.d }}
          </button>
        </span>
      </template>
    </div>
    <p class="cal__sum">{{ summary || (single ? '날짜를 하나 골라 주세요' : '날짜를 누르거나 끌어서 골라 주세요') }}</p>
  </div>
</template>

<style scoped>
.cal { display: grid; gap: 12px; }
.cal__head { display: flex; align-items: center; gap: 10px; }
.cal__icon { width: 36px; height: 36px; border-radius: 50%; display: grid; place-items: center; background: var(--color-fill); }
.cal__title { flex: 1; font-size: 20px; font-weight: 700; letter-spacing: -0.02em; }
.cal__nav { width: 40px; height: 40px; padding: 0; border: 0; border-radius: 50%; background: none; display: grid; place-items: center; color: var(--color-text); }
.cal__nav:hover:not(:disabled) { background: var(--color-fill); }
.cal__nav:disabled { opacity: .25; }
.cal__grid { display: grid; grid-template-columns: repeat(7, 1fr); row-gap: 6px; user-select: none; -webkit-user-select: none; touch-action: none; }
.cal__dow { text-align: center; font-size: 13px; color: var(--color-text-muted); padding-bottom: 6px; }
.cal__dow.sun { color: var(--color-bad); }
.cal__cell { position: relative; display: grid; place-items: center; height: 48px; }
/* 이어진 날짜 띠 (원 뒤에서 양옆으로) */
.cal__cell.band-l::before, .cal__cell.band-r::after { content: ''; position: absolute; top: 4px; bottom: 4px; width: 50%; background: var(--color-pick-band); }
.cal__cell.band-l::before { left: 0; }
.cal__cell.band-r::after { right: 0; }
.cal__day { position: relative; z-index: 1; width: 40px; height: 40px; padding: 0; border: 0; border-radius: 50%; background: transparent; color: var(--color-text);
  font-size: 16px; font-weight: 600; font-variant-numeric: tabular-nums; cursor: pointer;
  transition: background-color .18s, color .18s, transform .18s cubic-bezier(.3,1.6,.5,1); }
.cal__day:hover:not(:disabled):not(.on) { background: var(--color-fill); }
.cal__day.sun { color: var(--color-bad); }
.cal__day.today::after { content: ''; position: absolute; left: 50%; bottom: 4px; width: 4px; height: 4px; margin-left: -2px; border-radius: 50%; background: currentColor; }
.cal__day.on { background: var(--color-pick); color: var(--color-on-pick); font-weight: 800; transform: scale(1.06); }
.cal__day:disabled { color: var(--color-text-muted); opacity: .35; cursor: default; }
.cal__day:focus-visible { outline: 2px solid var(--color-accent); outline-offset: 2px; }
.cal__sum { margin: 0; font-size: 14px; color: var(--color-text-muted); }
@media (prefers-reduced-motion: reduce) { .cal__day { transition: none; } }
</style>
