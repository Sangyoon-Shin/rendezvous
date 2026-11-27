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

// ---- 배치 (SVG 좌표)
const W = 340
const LEFT_W = 72
const RIGHT_X = 156
const ROW_MIN = 30
const GAP = 6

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

const layout = computed(() => {
  const segs = segments.value
  const total = segs.reduce((a, s) => a + s.minutes, 0) || 1
  const pct = percents(segs.map((s) => s.minutes))
  const height = Math.max(ROW_MIN * segs.length + GAP * (segs.length - 1), 64)
  const usable = height - GAP * (segs.length - 1)
  // 오른쪽 블록: 비율대로 하되 글자가 들어가게 최소 높이를 보장한다
  const raw = segs.map((s) => (s.minutes / total) * usable)
  const short = raw.reduce((a, h) => a + Math.max(0, ROW_MIN - h), 0)
  const tall = raw.filter((h) => h > ROW_MIN).reduce((a, h) => a + h, 0) || 1
  const heights = raw.map((h) => (h < ROW_MIN ? ROW_MIN : h - (short * h) / tall))
  let ry = 0
  let ly = 0
  return {
    height,
    rows: segs.map((s, i) => {
      const lh = (s.minutes / total) * height
      const row = { ...s, ...KINDS[s.kind], label: s.label ?? KINDS[s.kind].label, ly, lh, ry, rh: heights[i], pct: pct[i] }
      ly += lh
      ry += heights[i] + GAP
      return row
    }),
  }
})

function band(r) {
  const x0 = LEFT_W
  const x1 = RIGHT_X
  const mx = (x0 + x1) / 2
  const t0 = r.ly
  const b0 = r.ly + r.lh
  const t1 = r.ry
  const b1 = r.ry + r.rh
  return `M${x0},${t0} C${mx},${t0} ${mx},${t1} ${x1},${t1} L${x1},${b1} C${mx},${b1} ${mx},${b0} ${x0},${b0} Z`
}

const fmt = (m) => Math.max(1, Math.round(m))
const summary = computed(
  () =>
    `총 ${props.participant.durationMinutes}분: ` +
    layout.value.rows
      .map((r) => `${r.label} ${r.estimated ? '약 ' : ''}${fmt(r.minutes)}분${layout.value.rows.length > 1 ? `(${r.pct}%)` : ''}`)
      .join(', '),
)
</script>

<template>
  <figure v-if="layout.rows.length" class="flow">
    <svg :viewBox="`0 0 ${W} ${layout.height}`" role="img" :aria-label="summary">
      <defs>
        <pattern :id="uid + '-hatch'" width="6" height="6" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
          <rect width="6" height="6" fill="currentColor" opacity="0.12" />
          <line x1="0" y1="0" x2="0" y2="6" stroke="currentColor" stroke-width="2" opacity="0.28" />
        </pattern>
      </defs>

      <g v-for="r in layout.rows" :key="'band-' + r.kind">
        <path :d="band(r)" :fill="r.color" opacity="0.32" />
        <path v-if="r.estimated" :d="band(r)" :fill="`url(#${uid}-hatch)`" />
      </g>

      <rect class="total" x="0" y="0" :width="LEFT_W" :height="layout.height" rx="10" />
      <text class="total-label" :x="LEFT_W / 2" :y="layout.height / 2 - 7" text-anchor="middle">총</text>
      <text class="total-value" :x="LEFT_W / 2" :y="layout.height / 2 + 12" text-anchor="middle">
        {{ estimatedMode ? '약 ' : '' }}{{ participant.durationMinutes }}분
      </text>

      <g v-for="r in layout.rows" :key="'box-' + r.kind">
        <rect :x="RIGHT_X" :y="r.ry" :width="W - RIGHT_X" :height="r.rh" rx="8" :fill="r.color" opacity="0.9" />
        <rect v-if="r.estimated" :x="RIGHT_X" :y="r.ry" :width="W - RIGHT_X" :height="r.rh" rx="8"
              :fill="`url(#${uid}-hatch)`" />
        <text class="seg-label" :x="RIGHT_X + 10" :y="r.ry + r.rh / 2 + 4">{{ r.label }}</text>
        <text class="seg-value" :x="W - 10" :y="r.ry + r.rh / 2 + 4" text-anchor="end">
          {{ r.estimated ? '약 ' : '' }}{{ fmt(r.minutes) }}분<template v-if="layout.rows.length > 1"> · {{ r.pct }}%</template>
        </text>
      </g>
    </svg>
  </figure>
</template>

<style scoped>
.flow {
  margin: 4px 0 0;
  grid-column: 1 / -1;
  color: var(--color-text);
}
svg {
  display: block;
  width: 100%;
  height: auto;
  max-width: 460px;
  overflow: visible;
}
.total {
  fill: var(--color-neutral-bg);
  stroke: var(--color-border);
}
.total-label {
  font-size: 11px;
  fill: var(--color-text-muted);
}
.total-value {
  font-size: 15px;
  font-weight: 700;
  fill: var(--color-text);
}
.seg-label,
.seg-value {
  font-size: 12px;
  fill: #ffffff;
  paint-order: stroke;
  stroke: rgb(0 0 0 / 0.25);
  stroke-width: 2px;
}
.seg-value {
  font-weight: 700;
}
</style>
