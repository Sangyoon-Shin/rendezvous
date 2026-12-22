<script setup>
import FirstTip from '@/components/app/FirstTip.vue'
import { computed, onBeforeUnmount, ref } from 'vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import { allBlocks, dateLabel, heatLevel, hourLabel, pickedRange, SLOT, toMinutes } from '@/utils/schedule'

/**
 * 겹침 히트맵 (specs/003-schedule US3 · US4). 칸 = 날짜 × 30분, 진할수록 되는 사람이 많다.
 * 칸을 누르면 되는 사람 · 안 되는 사람 · 응답 안 한 사람 (FR-018).
 * 방장은 같은 날짜의 두 칸을 차례로 눌러 확정 범위를 고른다(키보드도 같음). 마우스는 누른 채 끌어도 된다.
 * 터치로 미는 것은 화면 넘기기로 둔다: 표가 늘 펼쳐져 있어 아래 확정 버튼까지 내려가는 길을 막지 않게.
 */
const props = defineProps({
  schedule: { type: Object, required: true },
  /** 방장이 확정할 범위를 고를 수 있는가 */
  selectable: { type: Boolean, default: false },
})
const emit = defineEmits(['pick'])

const names = computed(() => Object.fromEntries(props.schedule.participants.map((p) => [p.id, p.nickname])))
const total = computed(() => props.schedule.participants.length)
const rows = computed(() => props.schedule.grid.days[0]?.slots.map((s) => s.start) ?? [])
const focused = ref(null)   // { date, slot }
const anchor = ref(null)    // 범위 시작 칸 { date, start } — 두 번 누르기에서 첫 칸을 기억
const picked = ref(null)
let drag = null             // { moved }
let touched = false         // 마지막 누르기가 터치 · 펜이면 click 에서 처리한다 (밀어서 넘기면 click 이 오지 않는다)

function cell(day, i) {
  return day.slots[i]
}
/** 전원 되는 시간 덩어리. 첫 칸 자리에 상자 하나로 그리고, 랑이는 가장 긴 덩어리에만 앉힌다 */
const blocks = computed(() => allBlocks(props.schedule))
const best = computed(() => blocks.value.reduce((a, b) => (!a || b.len > a.len ? b : a), null))
const blockAt = (date, i) => blocks.value.find((b) => b.date === date && b.from === i)
/** 랑이가 앉을 자리: 덩어리가 표 맨 위에 붙어 있으면 날짜와 칸 사이를 그만큼 띄운다 (칸 한 줄 26px) */
const headroom = computed(() => (best.value ? Math.max(0, 62 - best.value.from * 26) : 0))
/** 고른 범위도 칸마다가 아니라 상자 하나로 */
const pickedLen = computed(() => (picked.value ? (toMinutes(picked.value.end) - toMinutes(picked.value.start)) / SLOT : 0))

/** 시작점에서 이 칸까지. 시작점이 없거나 날짜가 다르면 이 칸을 새 시작점으로 */
function reach(date, start) {
  if (!anchor.value || anchor.value.date !== date) {
    anchor.value = { date, start }
    picked.value = pickedRange(anchor.value, anchor.value)
    return false
  }
  picked.value = pickedRange(anchor.value, { date, start })
  return true
}

function onDown(e, day, slot) {
  touched = e.pointerType !== 'mouse'
  if (touched) return
  focused.value = { date: day.date, slot }
  if (!props.selectable || e.button !== 0) return
  e.preventDefault()
  if (reach(day.date, slot.start)) {
    // 두 번째 누르기: 범위 완성
    anchor.value = null
    emit('pick', picked.value)
    return
  }
  drag = { moved: false }
  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  window.addEventListener('pointercancel', onUp)
}

function onMove(e) {
  if (!drag || !anchor.value) return
  const el = document.elementFromPoint(e.clientX, e.clientY)?.closest('[data-start]')
  if (!el || el.dataset.date !== anchor.value.date) return
  reach(el.dataset.date, el.dataset.start)
  drag.moved = drag.moved || el.dataset.start !== anchor.value.start
}

function onUp() {
  if (drag?.moved) anchor.value = null   // 끌어서 범위 완성. 끌지 않았으면 시작점을 남겨 두 번 누르기로
  if (drag) emit('pick', picked.value)
  drag = null
  window.removeEventListener('pointermove', onMove)
  window.removeEventListener('pointerup', onUp)
  window.removeEventListener('pointercancel', onUp)
}
onBeforeUnmount(onUp)

/** 터치 · 키보드(Enter · Space): 두 번 누르기 */
function onClick(e, day, slot) {
  if (e.detail !== 0 && !touched) return   // 마우스는 pointerdown 에서 처리
  focused.value = { date: day.date, slot }
  if (!props.selectable) return
  if (reach(day.date, slot.start)) anchor.value = null
  emit('pick', picked.value)
}

function inPicked(date, start) {
  const p = picked.value
  return Boolean(p) && p.date === date && start >= p.start && start < p.end
}

// 누른 칸: 몇 명이 되는지 먼저, 그다음 해당하는 사람만 (없는 줄은 보이지 않는다)
const detailSummary = computed(() => {
  const n = focused.value.slot.available.length
  return n === total.value ? '모두 돼요' : n ? `${total.value}명 중 ${n}명이 돼요` : '되는 사람이 없어요'
})
const detailRows = computed(() => {
  const s = focused.value.slot
  if (s.available.length === total.value) return []
  return [['되는 사람', s.available], ['안 되는 사람', s.unavailable], ['아직 안 넣은 사람', s.noResponse]]
    .filter(([, ids]) => ids.length).map(([label, ids]) => ({ label, names: ids.map((id) => names.value[id]).join(', ') }))
})
</script>

<template>
  <div class="heatmap">
    <FirstTip v-if="selectable" tip="heatmap-confirm" mood="idle">진할수록 많이 되는 시간이에요. 시작 칸과 끝 칸을 차례로 눌러 확정할 시간을 골라 주세요.</FirstTip>
    <div class="frame" :style="{ '--cols': schedule.grid.days.length }">
      <div class="scroll">
        <table>
          <caption class="sr-only">날짜별 30분 칸마다 되는 사람 수 (전체 {{ total }}명)</caption>
          <thead>
            <tr>
              <th scope="col"><span class="sr-only">시각</span></th>
              <th v-for="d in schedule.grid.days" :key="d.date" scope="col">{{ dateLabel(d.date) }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="headroom" aria-hidden="true"><td :colspan="schedule.grid.days.length + 1" :style="{ height: headroom + 'px' }"></td></tr>
            <tr v-for="(t, i) in rows" :key="t">
              <th scope="row" class="time"><span v-if="t.endsWith(':00')">{{ hourLabel(t) }}</span></th>
              <td v-for="d in schedule.grid.days" :key="d.date">
                <button type="button" class="cell" :class="['lv' + heatLevel(cell(d, i).available.length, total),
                  { focus: !inPicked(d.date, t) && focused?.date === d.date && focused?.slot.start === t, pick: selectable }]"
                  :data-date="d.date" :data-start="t"
                  :aria-label="`${dateLabel(d.date)} ${t} 가능 ${cell(d, i).available.length}명 / ${total}명`"
                  @pointerdown="onDown($event, d, cell(d, i))" @click="onClick($event, d, cell(d, i))"></button>
                <span v-if="blockAt(d.date, i)" class="box all" :style="{ '--n': blockAt(d.date, i).len }" aria-hidden="true">
                  <RdvMascot v-if="blockAt(d.date, i) === best" class="all__rangi" holding="yes" :size="56" />
                </span>
                <span v-if="picked?.date === d.date && picked.start === t" class="box range" :style="{ '--n': pickedLen }" aria-hidden="true"><span class="all__tag">고른 시간</span></span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <p class="legend" aria-hidden="true">
      <span>가능한 사람 적음</span><i v-for="n in 5" :key="n" class="legend__sw" :class="'lv' + (n - 1)"></i><span>많음</span>
    </p>
    <div v-if="focused" class="detail" role="status">
      <p class="detail__when">{{ dateLabel(focused.date) }} {{ hourLabel(focused.slot.start) }}<span>{{ detailSummary }}</span></p>
      <dl v-if="detailRows.length">
        <template v-for="r in detailRows" :key="r.label"><dt>{{ r.label }}</dt><dd>{{ r.names }}</dd></template>
      </dl>
    </div>
    <p v-if="selectable && !picked" class="muted">확정할 시간: 같은 날짜에서 시작 칸과 끝 칸을 차례로 눌러 주세요. 마우스로는 끌어도 돼요.</p>
  </div>
</template>

<style scoped>
.heatmap {
  display: grid;
  gap: var(--space-2);
}
/* 테두리는 바깥 틀에 둔다: 스크롤바가 둥근 모서리를 덮지 않게 (AvailabilityForm 과 같은 모양) */
.frame {
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: 20px;
  padding: 8px 4px 8px 0;
}
.scroll {
  overflow: auto;
  max-height: 420px;
  padding-right: 4px;
  scrollbar-width: thin;
  scrollbar-color: var(--color-border-strong) transparent;
}
table {
  border-collapse: collapse;
  width: 100%;
}
th {
  position: sticky;
  top: -1px; /* 0 이면 맨 위 1px 로 칸이 비친다 */
  background: var(--color-surface);
  font-size: var(--font-xs);
  padding: var(--space-1) var(--space-2);
  white-space: nowrap;
  z-index: 5;
}
th.time {
  position: static;
  touch-action: pan-y;
  text-align: right;
  vertical-align: top;
  color: var(--color-text);
  font-weight: 500;
  font-size: 12px;
  padding-right: 10px;
  width: 72px;
}
/* 12-21: "오후 6시"를 칸 위쪽 줄에 걸쳐 부드럽게 */
th.time span { display: inline-block; transform: translateY(-7px); }
td {
  position: relative;
  padding: 1px;
  min-width: 56px;
}
.cell {
  width: 100%;
  height: 24px;
  border: 0;
  border-radius: 6px;
  font-size: var(--font-xs);
  font-weight: 700;
  cursor: pointer;
  background: var(--color-neutral-bg);
  color: var(--color-text);
}
/* 12-21 상윤: 숫자 없이 밝기만으로. 단계 차이를 크게 — 모두 되는 칸(lv4)은 진한 보라로 확 눈에 띄게 */
.cell { transition: background-color .2s; }
.lv1 { background: #e2d5ff; }
.lv2 { background: #c9b0ff; }
.lv3 { background: #a37dfb; }
.lv4 { background: #6d28d9; box-shadow: inset 0 0 0 1px rgb(255 255 255 / .25); }
:root[data-theme='dark'] .lv1 { background: #2c2640; }
:root[data-theme='dark'] .lv2 { background: #3f3366; }
:root[data-theme='dark'] .lv3 { background: #5e47a6; }
:root[data-theme='dark'] .lv4 { background: #8b6cf0; }
.legend { display: flex; align-items: center; justify-content: center; gap: 4px; font-size: 13px; color: var(--color-text-muted); }
.legend__sw { width: 18px; height: 18px; border-radius: 5px; }
.legend__sw.lv0 { background: var(--color-fill); }
.legend span:first-child { margin-right: 6px; }
.legend span:last-child { margin-left: 6px; }
.cell.pick {
  touch-action: manipulation;
}
table {
  user-select: none;
  -webkit-user-select: none;
}
/* 여러 칸을 덮는 상자: 첫 칸 자리에서 칸 수(--n)만큼 아래로 */
.box { position: absolute; z-index: 2; left: 1px; right: 1px; top: 1px; height: calc(100% * var(--n) - 2px); border-radius: 10px; pointer-events: none; }
.all { background: #6d28d9; border: 3px solid var(--color-all); }
:root[data-theme='dark'] .all { background: #8b6cf0; }
.all__tag { position: absolute; left: 7px; top: 0; color: #fff; font-size: 13px; font-weight: 700; line-height: 20px; white-space: nowrap; }
/* 랑이는 늘 상자 위쪽 테두리에 앉는다 */
.all__rangi { position: absolute; right: 2px; bottom: calc(100% - 4px); }
.range { z-index: 3; border: 4px solid var(--color-range); background: color-mix(in srgb, var(--color-range) 22%, var(--color-surface)); }
.range .all__tag { color: var(--color-text); }
.cell.focus { box-shadow: inset 0 0 0 3px var(--color-range); }
.cell:focus-visible { position: relative; z-index: 4; }
.detail { padding: 16px 18px; border: 1px solid var(--color-border); border-radius: var(--radius-sm); font-size: 14px; }
.detail__when { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 2px 12px; margin: 0; font-size: 16px; font-weight: 700; }
.detail__when span { font-weight: 600; color: var(--color-brand-text); }
.detail dl { display: grid; grid-template-columns: max-content 1fr; gap: 6px 16px; margin: 12px 0 0; }
.detail dt { color: var(--color-text-muted); }
.detail dd { margin: 0; min-width: 0; font-weight: 600; }
.muted {
  margin: 0;
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}
/* PC: 되는 시간 넣는 표와 같은 칸 너비(최대 180px)로 가운데에 둔다 */
@media (min-width: 768px) {
  .frame {
    --grid-w: calc(76px + 182px * var(--cols, 2));
    justify-self: center;
    width: min(100%, calc(var(--grid-w) + 25px)); /* 좌우 여백 · 테두리 10px + 스크롤바 최대 15px */
  }
  table {
    table-layout: fixed;
    width: min(100%, var(--grid-w));
    min-width: calc(76px + 80px * var(--cols, 2));
    margin: 0 auto;
  }
  thead th:first-child { width: 76px; }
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
