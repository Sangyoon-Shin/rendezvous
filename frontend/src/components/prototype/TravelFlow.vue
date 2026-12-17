<script setup>
import { computed } from 'vue'
import { MODE_STYLES } from './routeColors'

/**
 * 참여자 한 명의 총 이동시간을 수단별로 나눈 흐름 그래프 (왼쪽 총시간 → 오른쪽 수단별 시간).
 *
 * 시간 출처 (명세서 4.3)
 * - 지하철·버스 탑승, 환승 도보: 카카오 구간 시간 (실측)
 * - 처음·마지막 도보: 총 도보(walkingMinutes) − 환승 도보. 직선거리 추정 → '약', 빗금
 * - 대기·기타: 총시간 − 나머지. 카카오가 대기와 처음·마지막 도보를 나눠 주지 않아 계산한 값 → '약', 빗금
 * 구간 시간이 빠진 응답이나 추정 모드는 나누지 않고 한 덩어리로 보여 준다.
 */
const props = defineProps({
  participant: { type: Object, required: true },
  estimatedMode: { type: Boolean, default: false },
  uid: { type: String, required: true },
})

const KINDS = {
  SUBWAY: { label: '지하철', color: MODE_STYLES.SUBWAY.color },
  BUS: { label: '버스', color: MODE_STYLES.BUS.color },
  TRANSFER_WALK: { label: '환승 도보', color: MODE_STYLES.WALKING.color },
  ACCESS_WALK: { label: '처음·끝 도보', color: '#a7acb4' },
  WALK: { label: '도보', color: MODE_STYLES.WALKING.color },
  WAIT: { label: '대기·기타', color: '#c9932e' },
  TRANSIT: { label: '대중교통', color: MODE_STYLES.BUS_AND_SUBWAY.color },
}

const segments = computed(() => {
  const p = props.participant
  const total = p.durationMinutes
  const legs = p.legs ?? []
  if (total <= 0) return []
  if (props.estimatedMode) {
    return [{ kind: 'TRANSIT', minutes: total, estimated: true, label: '대중교통 (추정)' }]
  }
  const walkOnly = legs.length > 0 && legs.every((l) => l.mode === 'WALKING') && p.transferCount === 0
  if (walkOnly) return [{ kind: 'WALK', minutes: total, estimated: !!p.walkingEstimated }]

  const rides = legs.filter((l) => l.mode !== 'WALKING')
  if (!rides.length || rides.some((l) => l.durationSeconds == null || l.mode === 'UNKNOWN' || l.mode === 'BUS_AND_SUBWAY')) {
    return [{ kind: 'TRANSIT', minutes: total, estimated: false, label: '대중교통 (구간 시간 미확인)' }]
  }
  const sum = (mode) => legs.filter((l) => l.mode === mode).reduce((a, l) => a + (l.durationSeconds ?? 0), 0) / 60
  const subway = sum('SUBWAY')
  const bus = sum('BUS')
  const transferWalk = sum('WALKING')
  let access = p.walkingMinutes != null ? Math.max(0, p.walkingMinutes - transferWalk) : 0
  let wait = total - subway - bus - transferWalk - access
  if (wait < 0) {
    // 처음·마지막 도보 추정이 길게 잡힌 경우: 총시간을 넘지 않게 추정 쪽을 줄인다
    access = Math.max(0, access + wait)
    wait = 0
  }
  const out = [
    { kind: 'SUBWAY', minutes: subway, estimated: false },
    { kind: 'BUS', minutes: bus, estimated: false },
    { kind: 'TRANSFER_WALK', minutes: transferWalk, estimated: false },
    { kind: 'ACCESS_WALK', minutes: access, estimated: true },
    { kind: 'WAIT', minutes: Math.max(0, total - subway - bus - transferWalk - access), estimated: true },
  ]
  return out.filter((s) => s.minutes >= 0.5)
})

/**
 * 수단별 비율(%). 반올림 합이 100 이 되도록 나머지가 큰 칸부터 1%씩 더한다 (최대 나머지 방식).
 * 사용자 요청: 각자 총 이동시간 중 어떤 수단이 몇 % 인지 보이게.
 */
function percents(minutes) {
  const total = minutes.reduce((a, m) => a + m, 0)
  if (total <= 0) return minutes.map(() => 0)
  const exact = minutes.map((m) => (m / total) * 100)
  const floor = exact.map(Math.floor)
  let left = 100 - floor.reduce((a, v) => a + v, 0)
  const order = exact.map((v, i) => [v - Math.floor(v), i]).sort((a, b) => b[0] - a[0])
  for (const [, i] of order) {
    if (left <= 0) break
    floor[i] += 1
    left -= 1
  }
  return floor
}

// W-9.6 (상윤 12-17: 흐름 그래프가 복잡함): 한 줄 막대를 수단별로 나누고, 아래에 칩으로 분 · % 를 보여 준다
const rows = computed(() => {
  const segs = segments.value
  const pct = percents(segs.map((s) => s.minutes))
  return segs.map((s, i) => ({ ...s, ...KINDS[s.kind], label: s.label ?? KINDS[s.kind].label, pct: pct[i] }))
})

const fmt = (m) => Math.max(1, Math.round(m))
const summary = computed(
  () =>
    `총 ${props.participant.durationMinutes}분: ` +
    rows.value
      .map((r) => `${r.label} ${r.estimated ? '약 ' : ''}${fmt(r.minutes)}분${rows.value.length > 1 ? `(${r.pct}%)` : ''}`)
      .join(', '),
)
</script>

<template>
  <figure v-if="rows.length" class="flow" :aria-label="summary">
    <div class="flow__head">
      <span class="muted">총 이동</span>
      <strong>{{ estimatedMode ? '약 ' : '' }}{{ participant.durationMinutes }}분</strong>
    </div>
    <div class="flow__bar" aria-hidden="true">
      <span v-for="r in rows" :key="r.kind" class="seg" :class="{ est: r.estimated }"
            :style="{ flexGrow: Math.max(r.minutes, 0.8), '--c': r.color }" :title="`${r.label} ${fmt(r.minutes)}분`"></span>
    </div>
    <ul class="flow__chips" aria-hidden="true">
      <li v-for="r in rows" :key="r.kind" :class="{ est: r.estimated }" :style="{ '--c': r.color }">
        <i></i>{{ r.label }} <b>{{ r.estimated ? '약 ' : '' }}{{ fmt(r.minutes) }}분</b><span v-if="rows.length > 1" class="muted"> · {{ r.pct }}%</span>
      </li>
    </ul>
    <figcaption v-if="rows.some((r) => r.estimated)" class="muted small">빗금은 추정값이에요 (처음 · 끝 도보, 대기).</figcaption>
  </figure>
</template>

<style scoped>
.flow { margin: 8px 0 0; grid-column: 1 / -1; display: grid; gap: 8px; }
.flow__head { display: flex; align-items: baseline; gap: 8px; font-size: 13px; }
.flow__head strong { font-size: 18px; letter-spacing: -0.02em; }
.flow__bar { display: flex; gap: 3px; height: 14px; border-radius: 999px; overflow: hidden; background: var(--color-fill); }
.seg { flex-basis: 0; background: var(--c); min-width: 6px; }
.seg.est { background: repeating-linear-gradient(45deg, var(--c) 0 4px, color-mix(in srgb, var(--c) 45%, transparent) 4px 8px); }
.flow__chips { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: 6px; }
.flow__chips li { display: inline-flex; align-items: center; gap: 6px; padding: 5px 10px; border-radius: 999px; background: var(--color-fill); font-size: 12px; }
.flow__chips i { width: 8px; height: 8px; border-radius: 50%; background: var(--c); }
.flow__chips li.est i { background: repeating-linear-gradient(45deg, var(--c) 0 2px, transparent 2px 4px); outline: 1px solid var(--c); }
.flow__chips b { font-weight: 700; }
.muted { color: var(--color-text-muted); }
.small { font-size: 12px; }
</style>
