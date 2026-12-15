<script setup>
import { computed, ref } from 'vue'
import { dateLabel, heatLevel, pickedRange } from '@/utils/schedule'

/**
 * 겹침 히트맵 (specs/003-schedule US3 · US4). 칸 = 날짜 × 30분, 진할수록 되는 사람이 많다.
 * 칸을 누르면 되는 사람 · 안 되는 사람 · 응답 안 한 사람 (FR-018). 방장은 같은 날짜의 두 칸을 눌러 확정 범위를 고른다.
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
const anchor = ref(null)    // 범위 고르기 첫 칸 { date, start }
const picked = ref(null)

function cell(day, i) {
  return day.slots[i]
}

function select(day, slot) {
  focused.value = { date: day.date, slot }
  if (!props.selectable) return
  // 첫 칸 → 시작점(그 칸 하나만 고름), 같은 날짜의 두 번째 칸 → 범위 완성, 그다음 칸 → 새 시작점
  if (!anchor.value || anchor.value.date !== day.date) {
    anchor.value = { date: day.date, start: slot.start }
    picked.value = pickedRange(anchor.value, anchor.value)
  } else {
    picked.value = pickedRange(anchor.value, { date: day.date, start: slot.start })
    anchor.value = null
  }
  emit('pick', picked.value)
}

function inPicked(date, start) {
  const p = picked.value
  return Boolean(p) && p.date === date && start >= p.start && start < p.end
}

const list = (ids) => (ids.length ? ids.map((id) => names.value[id]).join(', ') : '없음')
</script>

<template>
  <div class="heatmap">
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
          <tr v-for="(t, i) in rows" :key="t">
            <th scope="row" class="time">{{ t.endsWith(':00') ? t : '' }}</th>
            <td v-for="d in schedule.grid.days" :key="d.date">
              <button type="button" class="cell" :class="['lv' + heatLevel(cell(d, i).available.length, total),
                { picked: inPicked(d.date, t), focus: focused?.date === d.date && focused?.slot.start === t }]"
                :aria-label="`${dateLabel(d.date)} ${t} 가능 ${cell(d, i).available.length}명 / ${total}명`"
                @click="select(d, cell(d, i))">
                <span v-if="cell(d, i).available.length">{{ cell(d, i).available.length }}</span>
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div v-if="focused" class="detail" role="status">
      <strong>{{ dateLabel(focused.date) }} {{ focused.slot.start }}</strong>
      <span>되는 사람: {{ list(focused.slot.available) }}</span>
      <span>안 되는 사람: {{ list(focused.slot.unavailable) }}</span>
      <span>응답 안 함: {{ list(focused.slot.noResponse) }}</span>
    </div>
    <p v-if="selectable" class="muted">확정할 시간: 같은 날짜에서 시작 칸과 끝 칸을 차례로 눌러 주세요.</p>
  </div>
</template>

<style scoped>
.heatmap {
  display: grid;
  gap: var(--space-2);
}
.scroll {
  overflow-x: auto;
  max-height: 420px;
  overflow-y: auto;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
}
table {
  border-collapse: collapse;
  width: 100%;
}
th {
  position: sticky;
  top: 0;
  background: var(--color-surface);
  font-size: var(--font-xs);
  padding: var(--space-1) var(--space-2);
  white-space: nowrap;
  z-index: 1;
}
th.time {
  position: static;
  text-align: right;
  vertical-align: top;
  color: var(--color-text-muted);
  font-weight: 600;
}
td {
  padding: 1px;
  min-width: 56px;
}
.cell {
  width: 100%;
  height: 24px;
  border: 0;
  border-radius: 4px;
  font-size: var(--font-xs);
  font-weight: 700;
  cursor: pointer;
  background: var(--color-neutral-bg);
  color: var(--color-text);
}
.lv1 { background: color-mix(in srgb, var(--color-accent) 18%, var(--color-surface)); }
.lv2 { background: color-mix(in srgb, var(--color-accent) 38%, var(--color-surface)); }
.lv3 { background: color-mix(in srgb, var(--color-accent) 62%, var(--color-surface)); color: var(--color-on-accent); }
.lv4 { background: var(--color-accent); color: var(--color-on-accent); }
.cell.picked {
  outline: 3px solid var(--color-good);
  outline-offset: -3px;
}
.cell.focus {
  box-shadow: inset 0 0 0 2px var(--color-text);
}
.detail {
  display: grid;
  gap: 2px;
  font-size: var(--font-sm);
  padding: var(--space-2) var(--space-3);
  background: var(--color-neutral-bg);
  border-radius: var(--radius-sm);
}
.muted {
  margin: 0;
  color: var(--color-text-muted);
  font-size: var(--font-sm);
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
