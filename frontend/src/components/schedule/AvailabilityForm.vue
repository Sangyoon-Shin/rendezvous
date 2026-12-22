<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import BaseButton from '@/components/base/BaseButton.vue'
import FirstTip from '@/components/app/FirstTip.vue'
import { dateLabel, hourLabel, rangeLabel, rangesToSlots, slotRows, slotsToRanges, toTime, todaySeoul } from '@/utils/schedule'

/**
 * 가능 시간 입력 (specs/003-schedule US2). 날짜 × 30분 칸 표에서 누른 채 끌어 칠한다(빈 칸에서 시작하면 칠하기,
 * 칠한 칸에서 시작하면 지우기). 날짜마다 "종일 / 안 돼요" 버튼도 있다. 칠한 칸은 이어진 구간으로 바꿔 저장하고(FR-010),
 * 저장하면 이전 응답을 통째로 바꾼다(FR-011). 아무것도 안 고른 날짜는 "응답 안 함".
 * 키보드: 칸에 초점을 두고 Enter · Space 로 한 칸씩 켜고 끈다.
 * 12-19 개편: 여러 날짜에 걸쳐 끌면 시작 칸 ~ 지금 칸 사각형을 칠한다(되돌아가면 원래대로). 이어진 칸은 둥근 덩어리로 보인다.
 */
const props = defineProps({
  candidateDates: { type: Array, required: true },
  /** 저장된 응답 { date: { type, ranges } } (없으면 null) */
  initial: { type: Object, default: null },
  busy: { type: Boolean, default: false },
  who: { type: String, default: '' },
})
const emit = defineEmits(['save'])

/** 합친 뒤 하루 구간 최대 (서버 Availability.MAX_RANGES, D-80) */
const MAX_RANGES = 6
/** 기본 표는 09:00 ~ 24:00, "이른 시간도 보기"를 누르면 00:00 부터 */
const DEFAULT_FROM = 9 * 60
/** 처음 열면 약속이 많은 저녁(17:00)부터 보이게 표를 내려 둔다 */
const EVENING_FROM = 17 * 60
const ALL_SLOTS = slotRows(0, 24 * 60)
const today = todaySeoul()
const DAY_TYPES = [['ALL_DAY', '종일', '종일 가능'], ['NONE', '안 돼요', '안 돼요']]

/** draft[date] = { type: null | 'ALL_DAY' | 'NONE' | 'RANGES', slots: Set<분> } */
const draft = ref({})
const dirty = ref(false)
const showEarly = ref(false)

function reset() {
  const out = {}
  for (const d of props.candidateDates) {
    const a = props.initial?.[d]
    out[d] = { type: a?.type ?? null, slots: new Set(a?.type === 'RANGES' ? rangesToSlots(a.ranges) : []) }
  }
  draft.value = out
  dirty.value = false
  if (Object.values(out).some((x) => [...x.slots].some((t) => t < DEFAULT_FROM))) showEarly.value = true
}
// 다른 사람의 저장 · 자동 갱신으로 바뀐 값은 내가 고치는 중이 아닐 때만 다시 채운다
watch(() => [props.candidateDates, props.initial], () => {
  if (!dirty.value) reset()
}, { immediate: true, deep: true })

const rows = computed(() => slotRows(showEarly.value ? 0 : DEFAULT_FROM, 24 * 60))
const past = (d) => d < today

// ------------------------------------------------------------ 처음 보이는 위치
const scroller = ref(null)
let seen = null

/** 저녁이 맨 위에 오게. 이미 칠한 더 이른 시간이 있으면 그 시간부터 */
function scrollToEvening() {
  const painted = Object.values(draft.value).flatMap((x) => [...x.slots])
  const from = Math.min(EVENING_FROM, ...painted)
  const el = scroller.value
  const row = el.querySelector(`[data-slot="${from}"]`)
  if (!row) return
  el.scrollTop += row.getBoundingClientRect().top - el.querySelector('thead th').getBoundingClientRect().bottom
}
// 접힌 칸 안에서는 표를 내려도 적용되지 않는다. 처음 화면에 보일 때 한 번만 맞춘다
onMounted(() => {
  seen = new IntersectionObserver((entries) => {
    if (!entries.some((e) => e.isIntersecting)) return
    seen.disconnect()
    scrollToEvening()
  })
  seen.observe(scroller.value)
})
onBeforeUnmount(() => seen?.disconnect())

async function openEarly() {
  showEarly.value = true
  await nextTick()
  scroller.value.scrollTop = 0
}

function isOn(d, t) {
  const x = draft.value[d]
  return x?.type === 'ALL_DAY' || (x?.type === 'RANGES' && x.slots.has(t))
}

/** 한 칸을 칠하거나 지운다. 종일에서 지우면 그 칸만 빠진 시간 구간으로 바뀐다 */
function apply(d, t, paint) {
  const x = draft.value[d]
  if (!x || past(d) || isOn(d, t) === paint) return
  if (paint) {
    if (x.type !== 'RANGES') {
      x.type = 'RANGES'
      x.slots = new Set()
    }
    x.slots.add(t)
  } else {
    if (x.type === 'ALL_DAY') {
      x.type = 'RANGES'
      x.slots = new Set(ALL_SLOTS)
    }
    x.slots.delete(t)
    if (!x.slots.size) x.type = null
  }
  dirty.value = true
}

// ------------------------------------------------------------ 드래그 (마우스 · 터치 공통 pointer 이벤트)
let drag = null   // { paint, from: { d, t }, snapshot }
// 12-21: 끄는 동안 손가락 옆에 지금 칠하는 범위를 보여 준다
const bubble = ref(null) // { x, y, left, text, paint }
/** 화면 오른쪽 절반에서는 손가락 왼쪽에 띄워 잘리지 않게 한다 */
function at(e) {
  return { x: e.clientX, y: e.clientY, left: e.clientX > window.innerWidth / 2 }
}
function showBubble(e, d0, d1, t0, t1, paint) {
  const ds = [d0, d1].sort()
  const days = ds[0] === ds[1] ? dateLabel(ds[0]) : `${dateLabel(ds[0])}–${dateLabel(ds[1])}`
  bubble.value = { ...at(e), paint,
    text: `${days} ${rangeLabel({ start: toTime(Math.min(t0, t1)), end: toTime(Math.max(t0, t1) + 30) })}` }
}

function cellAt(e) {
  const el = document.elementFromPoint(e.clientX, e.clientY)?.closest('[data-slot]')
  return el ? { d: el.dataset.date, t: Number(el.dataset.slot) } : null
}

function snapshot() {
  return Object.fromEntries(Object.entries(draft.value).map(([d, x]) => [d, { type: x.type, slots: new Set(x.slots) }]))
}

function onDown(e, d, t) {
  if (past(d) || (e.pointerType === 'mouse' && e.button !== 0)) return
  e.preventDefault()
  drag = { paint: !isOn(d, t), from: { d, t }, at: `${d}|${t}`, snapshot: snapshot() }
  apply(d, t, drag.paint)
  showBubble(e, d, d, t, t, drag.paint)
  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  window.addEventListener('pointercancel', onUp)
}

/** 시작 칸 ~ 지금 칸 사각형만 칠한다: 시작 때 모습으로 되돌린 뒤 사각형을 다시 칠한다 */
function onMove(e) {
  if (!drag) return
  if (bubble.value) bubble.value = { ...bubble.value, ...at(e) }
  const c = cellAt(e)
  if (!c || `${c.d}|${c.t}` === drag.at) return
  const di = [props.candidateDates.indexOf(drag.from.d), props.candidateDates.indexOf(c.d)].sort((a, b) => a - b)
  const [t0, t1] = [drag.from.t, c.t].sort((a, b) => a - b)
  const next = Object.fromEntries(Object.entries(drag.snapshot).map(([d, x]) => [d, { type: x.type, slots: new Set(x.slots) }]))
  draft.value = next
  for (let i = di[0]; i <= di[1]; i++) {
    for (let t = t0; t <= t1; t += 30) apply(props.candidateDates[i], t, drag.paint)
  }
  drag.at = `${c.d}|${c.t}`
  showBubble(e, drag.from.d, c.d, drag.from.t, c.t, drag.paint)
}

function onUp() {
  drag = null
  bubble.value = null
  window.removeEventListener('pointermove', onMove)
  window.removeEventListener('pointerup', onUp)
  window.removeEventListener('pointercancel', onUp)
}
onBeforeUnmount(onUp)

/** 이어진 칸 덩어리의 위 · 아래 끝 (둥글게) */
function edge(d, t) {
  if (!isOn(d, t)) return ''
  return [!isOn(d, t - 30) && 'top', !isOn(d, t + 30) && 'bottom'].filter(Boolean).join(' ')
}

function toggleKey(d, t) {
  apply(d, t, !isOn(d, t))
}

function setType(d, type) {
  const x = draft.value[d]
  x.type = x.type === type ? null : type
  x.slots = new Set()
  dirty.value = true
}

// ------------------------------------------------------------ 요약 · 저장

const summary = computed(() => props.candidateDates.map((d) => {
  const x = draft.value[d]
  const ranges = x?.type === 'RANGES' ? slotsToRanges([...x.slots]) : []
  const text = !x?.type ? '응답 안 함' : x.type === 'ALL_DAY' ? '종일 가능' : x.type === 'NONE' ? '안 돼요'
    : ranges.map(rangeLabel).join(', ')
  return { d, ranges, text, tooMany: ranges.length > MAX_RANGES }
}))
const tooMany = computed(() => summary.value.some((s) => s.tooMany))
const answered = computed(() => summary.value.some((s) => draft.value[s.d]?.type))

function submit() {
  const days = {}
  for (const s of summary.value) {
    const x = draft.value[s.d]
    if (!x?.type) continue
    days[s.d] = x.type === 'RANGES' ? { type: 'RANGES', ranges: s.ranges } : { type: x.type }
  }
  emit('save', days)
  dirty.value = false
}

const cellLabel = (d, t) => `${dateLabel(d)} ${rangeLabel({ start: toTime(t), end: toTime(t + 30) })} ${isOn(d, t) ? '가능' : '선택 안 함'}`
</script>

<template>
  <form class="form" @submit.prevent="submit">
    <FirstTip tip="availability-drag" holding="calendar">되는 시간을 <b>누른 채 끌어서</b> 칠해 주세요. 여러 날짜에 걸쳐 끌면 한 번에 칠해져요.</FirstTip>

    <div class="frame" :style="{ '--cols': candidateDates.length }">
      <div ref="scroller" class="scroll">
        <table class="avail-grid" :class="{ dragging: bubble }">
          <thead>
            <tr>
              <th scope="col" class="corner"><span class="sr-only">시각</span></th>
              <th v-for="d in candidateDates" :key="d" scope="col" :class="{ past: past(d) }">
                <span class="date">{{ dateLabel(d) }}</span>
                <span class="day-buttons">
                  <button v-for="[type, text, label] in DAY_TYPES" :key="type" type="button" class="day-btn" :disabled="past(d)"
                    :aria-pressed="String(draft[d]?.type === type)" :aria-label="`${dateLabel(d)} ${label}`" @click="setType(d, type)">{{ text }}</button>
                </span>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="t in rows" :key="t">
              <th scope="row" class="time"><span v-if="t % 60 === 0">{{ hourLabel(t) }}</span></th>
              <td v-for="d in candidateDates" :key="d" :class="{ none: draft[d]?.type === 'NONE', past: past(d) }">
                <button type="button" class="cell" :class="[{ on: isOn(d, t), allday: draft[d]?.type === 'ALL_DAY' }, edge(d, t)]"
                  :data-date="d" :data-slot="t" :disabled="past(d)" :aria-pressed="String(isOn(d, t))"
                  :aria-label="cellLabel(d, t)"
                  @pointerdown="onDown($event, d, t)" @keydown.enter.prevent="toggleKey(d, t)"
                  @keydown.space.prevent="toggleKey(d, t)" @click.prevent />
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <Teleport to="body">
      <div v-if="bubble" class="drag-bubble" :class="{ erase: !bubble.paint, left: bubble.left }" :style="{ left: bubble.x + 'px', top: bubble.y + 'px' }" aria-hidden="true">
        {{ bubble.paint ? '' : '지우기 ' }}{{ bubble.text }}
      </div>
    </Teleport>
    <BaseButton v-if="!showEarly" variant="link" class="early" @click="openEarly">이른 시간(자정 ~ 오전 9시)도 보기</BaseButton>

    <ul class="summary" aria-live="polite">
      <li v-for="s in summary" :key="s.d" :class="{ bad: s.tooMany }">
        <strong>{{ dateLabel(s.d) }}</strong> {{ s.text }}
        <span v-if="s.tooMany"> — 떨어진 시간은 하루 {{ MAX_RANGES }}개까지예요</span>
      </li>
    </ul>

    <div class="row">
      <BaseButton type="submit" variant="primary" :disabled="busy || tooMany || !answered">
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
.touch-hint {
  display: none;
}
@media (pointer: coarse) {
  .touch-hint {
    display: inline;
  }
}
/* 테두리는 바깥 틀에 둔다: 스크롤되는 칸에 두면 스크롤바가 둥근 모서리를 덮어 오른쪽이 잘려 보인다 */
.frame {
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: 20px;
  padding: 8px 4px 8px 0;
}
.scroll {
  overflow: auto;
  max-height: 60vh;
  padding-right: 4px;
  scrollbar-width: thin;
  scrollbar-color: var(--color-border-strong) transparent;
}
.avail-grid {
  border-collapse: collapse;
  table-layout: fixed;
  width: 100%;
  min-width: calc(76px + 92px * var(--cols, 2));
  user-select: none;
  -webkit-user-select: none;
}
thead th {
  position: sticky;
  top: -1px; /* 0 이면 맨 위 1px 로 칸 선이 비친다 */
  z-index: 1;
  background: var(--color-surface);
  padding: 1px var(--space-1) var(--space-1);
  font-size: var(--font-xs);
  vertical-align: bottom;
  min-width: 84px;
}
thead th.corner {
  width: 76px;
  min-width: 0;
}
.date {
  display: block;
  font-size: 14px;
  font-weight: 700;
  white-space: nowrap;
}
/* 날짜마다 한 덩어리 스위치: 칸 폭에 맞추고 둘 중 하나만 */
.day-buttons { display: grid; grid-template-columns: 1fr 1fr; margin: 6px 3px 8px; border-radius: 10px; background: var(--color-fill); }
.day-btn { min-width: 0; min-height: 34px; padding: 0 2px; border: 0; border-radius: 10px; background: none; font: inherit; font-size: 13px; font-weight: 600;
  letter-spacing: -0.02em; white-space: nowrap; color: var(--color-text-muted); cursor: pointer; transition: background-color .15s, color .15s; }
.day-btn:hover:not(:disabled):not([aria-pressed='true']) { color: var(--color-brand-text); }
.day-btn[aria-pressed='true'] { background: var(--color-primary); color: var(--color-on-primary); }
.day-btn:focus-visible { outline: 2px solid var(--color-primary); outline-offset: 2px; }
/* 12-21: "오후 6시"를 칸 위쪽 줄에 걸쳐 옅고 부드럽게 */
th.time span { display: inline-block; transform: translateY(-8px); }
th.time {
  text-align: right;
  vertical-align: top;
  padding: 0 10px 0 0;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-text);
  white-space: nowrap;
  /* 휴대폰: 이 칸을 끌면 표가 스크롤된다 (칸 위에서는 칠하기) */
  touch-action: pan-y;
}
td {
  padding: 0 3px;
}
.intro { display: flex; align-items: center; gap: 12px; }
.intro p { margin: 0; font-size: 14px; color: var(--color-text-muted); line-height: 1.5; }
.intro b { color: var(--color-text); }
.cell {
  display: block;
  width: 100%;
  min-width: 0;
  height: 26px;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: var(--color-fill);
  box-shadow: inset 0 1px 0 var(--color-surface);
  cursor: pointer;
  touch-action: none;
  transition: background-color .12s ease;
}
.cell:hover:not(.on):not(:disabled) { background: var(--color-border); }
/* 끄는 동안은 색이 바로 바뀌게 (늦게 따라오는 느낌 없앰) */
.dragging .cell { transition: none; }
tr:nth-child(even) .cell {
  box-shadow: inset 0 1px 0 rgb(255 255 255 / .55);
}
.cell.on {
  background: var(--color-pick);
  box-shadow: none;
}
.cell.on.top { border-top-left-radius: 10px; border-top-right-radius: 10px; }
.cell.on.bottom { border-bottom-left-radius: 10px; border-bottom-right-radius: 10px; }
.cell.allday {
  background: color-mix(in srgb, var(--color-pick) 80%, var(--color-surface));
}
td.none .cell {
  background: repeating-linear-gradient(45deg, var(--color-neutral-bg), var(--color-neutral-bg) 4px,
    var(--color-surface) 4px, var(--color-surface) 8px);
}
td.past .cell,
th.past {
  opacity: 0.45;
  cursor: not-allowed;
}
.cell:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: -2px;
}
.early {
  justify-self: start;
}
.summary {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: 2px;
  font-size: var(--font-sm);
}
.summary .bad {
  color: var(--color-bad);
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}
/* PC: 날짜가 적어도 칸이 길게 늘어나지 않게 180px(+ 좌우 여백 6px)로 맞추고 가운데에 둔다. 날짜가 많아 넘치면 좁아진다 */
@media (min-width: 768px) {
  .frame {
    --grid-w: calc(76px + 186px * var(--cols, 2));
    justify-self: center;
    width: min(100%, calc(var(--grid-w) + 25px)); /* 좌우 여백 · 테두리 10px + 스크롤바 최대 15px */
  }
  .avail-grid { width: min(100%, var(--grid-w)); margin: 0 auto; }
  .early, .summary, .row { justify-self: center; }
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
}
</style>

<style>
/* 끄는 동안 뜨는 범위 말풍선 (body 로 옮겨 그려서 scoped 밖) */
.drag-bubble { position: fixed; z-index: 95; transform: translate(14px, -130%); padding: 6px 12px; border-radius: 12px; background: var(--color-primary); color: #fff;
  font-size: 13px; font-weight: 700; white-space: nowrap; pointer-events: none; box-shadow: 0 8px 20px -8px rgb(0 0 0 / .4); }
.drag-bubble.left { transform: translate(calc(-100% - 14px), -130%); }
.drag-bubble.erase { background: #6e6e69; }

</style>
