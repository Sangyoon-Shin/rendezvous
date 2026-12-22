<script setup>
/** 만난 날을 칠한 달력. 칠한 날을 누르면 그날만 고른다 (다시 누르면 풀림). */
import { computed, ref } from 'vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { dateLong, todaySeoul } from '@/utils/schedule'

const picked = defineModel({ type: String, default: null })
const props = defineProps({
  /** 만난 날짜 "YYYY-MM-DD" 목록 */
  dates: { type: Array, required: true },
})

const DOW = ['일', '월', '화', '수', '목', '금', '토']
const today = todaySeoul()
const marked = computed(() => new Set(props.dates))
const months = computed(() => [...props.dates, today].map((d) => d.slice(0, 7)).sort())
// 가장 최근에 만난 달부터 연다
const lastPast = props.dates.filter((d) => d <= today).sort().at(-1)
const view = ref((lastPast ?? props.dates.at(-1) ?? today).slice(0, 7))
const title = computed(() => `${Number(view.value.slice(0, 4))}년 ${Number(view.value.slice(5))}월`)

function shift(n) {
  const [y, m] = view.value.split('-').map(Number)
  view.value = new Date(Date.UTC(y, m - 1 + n, 1)).toISOString().slice(0, 7)
}
const cells = computed(() => {
  const [y, m] = view.value.split('-').map(Number)
  const blanks = new Date(Date.UTC(y, m - 1, 1)).getUTCDay()
  const days = new Date(Date.UTC(y, m, 0)).getUTCDate()
  return [...Array(blanks).fill(null), ...Array.from({ length: days }, (_, i) => `${view.value}-${String(i + 1).padStart(2, '0')}`)]
})
const label = (iso) => dateLong(iso) + (iso > today ? ' 다가오는 약속' : ' 만난 날')
</script>

<template>
  <div class="cal">
    <div class="cal__head">
      <button type="button" class="cal__nav" aria-label="이전 달" :disabled="view <= months[0]" @click="shift(-1)"><RdvIcon name="chevron-left" :size="22" /></button>
      <strong aria-live="polite">{{ title }}</strong>
      <button type="button" class="cal__nav" aria-label="다음 달" :disabled="view >= months.at(-1)" @click="shift(1)"><RdvIcon name="chevron" :size="22" /></button>
    </div>
    <div class="cal__grid">
      <span v-for="(d, i) in DOW" :key="d" class="cal__dow" :class="{ sun: i === 0 }">{{ d }}</span>
      <template v-for="(iso, i) in cells" :key="iso ?? 'blank' + i">
        <span v-if="!iso" />
        <button v-else-if="marked.has(iso)" type="button" class="cal__day met" :class="{ soon: iso > today }"
          :aria-pressed="String(picked === iso)" :aria-label="label(iso)" @click="picked = picked === iso ? null : iso">{{ Number(iso.slice(8)) }}</button>
        <span v-else class="cal__day" :class="{ today: iso === today, sun: i % 7 === 0 }">{{ Number(iso.slice(8)) }}</span>
      </template>
    </div>
  </div>
</template>

<style scoped>
.cal { display: grid; gap: 12px; }
.cal__head { display: flex; align-items: center; justify-content: space-between; font-size: 18px; }
.cal__nav { width: 44px; height: 44px; padding: 0; border: 0; border-radius: 50%; background: none; display: grid; place-items: center; color: var(--color-text); }
.cal__nav:hover:not(:disabled) { background: var(--color-fill); }
.cal__nav:disabled { opacity: .25; }
.cal__grid { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); justify-items: center; row-gap: 4px; }
.cal__dow { padding-bottom: 4px; font-size: 13px; font-weight: 600; }
.cal__day { width: min(40px, 100%); aspect-ratio: 1; padding: 0; border: 2px solid transparent; border-radius: 50%; display: grid; place-items: center; background: none; font-size: 15px; font-weight: 500; font-variant-numeric: tabular-nums; color: var(--color-text); }
.sun { color: var(--color-bad); }
.today { border-color: var(--color-border-strong); }
.met { background: var(--color-primary); color: var(--color-on-primary); font-weight: 800; cursor: pointer; }
.met.soon { background: var(--color-pick-band); border-color: var(--color-primary); color: var(--color-accent-text); }
.met[aria-pressed='true'] { box-shadow: 0 0 0 3px var(--color-range); }
.met:focus-visible { outline: 2px solid var(--color-accent); outline-offset: 3px; }
</style>
