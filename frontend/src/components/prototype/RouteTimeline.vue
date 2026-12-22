<script setup>
/**
 * 한 사람의 이동을 세로 줄로 (12-19 개편, 상윤: 카카오맵 길찾기처럼).
 * 출발 → (도보) → 승차(노선색 원 · 노선 이름) → 하차 → … → 도착. 도보는 회색 점선, 탈것 구간은 그 노선색 실선.
 * legs: [{ mode, lineNames[], durationSeconds, boardingStop, alightingStop }]
 * 집 근처 도보를 숨긴 사람(partial)은 출발을 "○○역 근처"로 보여 준다.
 */
import { computed } from 'vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import LineBadges from '@/components/app/LineBadges.vue'
import { parseLines } from '@/utils/subwayLines'

const props = defineProps({
  legs: { type: Array, required: true },
  startLabel: { type: String, default: '출발지' },
  endLabel: { type: String, required: true },
  totalMinutes: { type: Number, default: null },
  transferCount: { type: Number, default: 0 },
  color: { type: String, default: '#8b5cf6' },
})

const BUS = '#3d6af2'
const min = (sec) => (sec == null ? null : Math.max(1, Math.round(sec / 60)))

/** 구간 → 줄 */
const rows = computed(() => props.legs.map((leg, i) => {
  const next = props.legs[i + 1]
  if (leg.mode === 'WALKING') {
    const to = next?.boardingStop ? `${next.boardingStop}${next.mode === 'BUS' ? ' 정류장' : '역'}` : props.endLabel
    return { kind: 'walk', title: `${to}까지 도보로 이동`, minutes: min(leg.durationSeconds) }
  }
  const bus = leg.mode === 'BUS'
  const line = bus ? null : parseLines((leg.lineNames ?? []).join(', '))[0]
  return {
    kind: bus ? 'bus' : 'ride',
    color: bus ? BUS : line?.color ?? props.color,
    badge: bus ? null : line?.short,
    board: leg.boardingStop ? `${leg.boardingStop}${bus ? ' 정류장' : '역'} 승차` : '승차',
    line: bus ? `버스 ${(leg.lineNames ?? []).join(', ')}`.trim() : '',
    // 숫자 노선 하나면 왼쪽 원이 곧 노선 로고다. 이름이 긴 노선 · 여러 노선만 로고를 따로 보여 준다
    lines: !bus && !(line?.round && leg.lineNames.length === 1) ? leg.lineNames ?? [] : [],
    lineName: bus ? '' : (leg.lineNames ?? []).join(', ') || '지하철',
    alight: leg.alightingStop ? `${leg.alightingStop}${bus ? ' 정류장' : '역'} ${next && next.mode !== 'WALKING' ? '환승' : '하차'}` : '하차',
    minutes: min(leg.durationSeconds),
  }
}))
const walkMinutes = computed(() => props.legs.filter((l) => l.mode === 'WALKING')
  .reduce((sum, l) => sum + (min(l.durationSeconds) ?? 0), 0))
</script>

<template>
  <div class="tl">
    <p class="tl__sum">
      <b v-if="totalMinutes != null">{{ totalMinutes >= 60 ? `${Math.floor(totalMinutes / 60)}시간 ${totalMinutes % 60}분` : `${totalMinutes}분` }}</b>
      <span v-if="walkMinutes">도보 {{ walkMinutes }}분</span>
      <span>환승 {{ transferCount }}회</span>
    </p>
    <ol class="tl__list">
      <li class="tl__row tl__row--end">
        <span class="tl__node tl__node--pin" :style="{ background: color }">출발</span>
        <div class="tl__text"><strong>{{ startLabel }}</strong></div>
      </li>
      <template v-for="(r, i) in rows" :key="i">
        <li v-if="r.kind === 'walk'" class="tl__row tl__row--walk">
          <span class="tl__node tl__node--walk"><RdvIcon name="walk" :size="16" :stroke="2" /></span>
          <div class="tl__text"><strong>{{ r.title }}</strong><span v-if="r.minutes">{{ r.minutes }}분</span></div>
        </li>
        <template v-else>
          <li class="tl__row tl__row--ride" :style="{ '--c': r.color }">
            <span class="tl__node tl__node--ride" :style="{ background: r.color }" :role="r.lineName ? 'img' : null" :aria-label="r.lineName || null">
              <span v-if="r.badge" :class="{ 'tl__badge--long': r.badge.length > 2 }">{{ r.badge.length > 2 ? r.badge.slice(0, 2) : r.badge }}</span>
              <RdvIcon v-else :name="r.kind === 'bus' ? 'bus' : 'train'" :size="16" :stroke="2" />
            </span>
            <div class="tl__text"><strong>{{ r.board }}</strong><span v-if="r.line" class="tl__line">{{ r.line }}</span><LineBadges v-if="r.lines.length" :lines="r.lines" /><span v-if="r.minutes">{{ r.minutes }}분</span></div>
          </li>
          <li class="tl__row tl__row--alight" :style="{ '--c': r.color }">
            <span class="tl__node tl__node--small" :style="{ background: r.color }">{{ r.alight.endsWith('환승') ? '환승' : '하차' }}</span>
            <div class="tl__text"><strong>{{ r.alight }}</strong></div>
          </li>
        </template>
      </template>
      <li class="tl__row tl__row--end">
        <span class="tl__node tl__node--pin tl__node--arrive">도착</span>
        <div class="tl__text"><strong>{{ endLabel }}</strong></div>
      </li>
    </ol>
  </div>
</template>

<style scoped>
.tl { display: grid; gap: 10px; }
.tl__sum { margin: 0; display: flex; align-items: baseline; gap: 10px; flex-wrap: wrap; font-size: 14px; color: var(--color-text-muted); }
.tl__sum b { font-size: 22px; font-weight: 800; color: var(--color-text); letter-spacing: -0.02em; }
.tl__sum span + span::before { content: ''; display: inline-block; width: 1px; height: 11px; margin-right: 10px; background: var(--color-border-strong); }
.tl__list { list-style: none; margin: 0; padding: 0; }
/* 줄마다 왼쪽 원 + 아래로 이어지는 선 (다음 줄의 종류에 맞춰 점선 · 실선) */
.tl__row { position: relative; display: grid; grid-template-columns: 40px 1fr; gap: 12px; align-items: start; padding: 10px 0 14px; border-top: 1px solid var(--color-border); }
.tl__row:first-child { border-top: 0; }
.tl__row::before { content: ''; position: absolute; left: 19px; top: 40px; bottom: -10px; width: 3px; border-radius: 2px; }
.tl__row:last-child::before { display: none; }
.tl__row--end::before, .tl__row--walk::before, .tl__row--alight::before { background: repeating-linear-gradient(to bottom, #c4c4c0 0 3px, transparent 3px 7px); width: 3px; }
.tl__row--ride::before { background: var(--c); width: 4px; left: 18px; }
.tl__node { position: relative; z-index: 1; width: 36px; height: 36px; margin: 0 2px; border-radius: 50%; display: grid; place-items: center; color: #fff; font-size: 13px; font-weight: 800; line-height: 1; }
.tl__node--walk { background: #8e8e8a; }
.tl__node--small { width: 30px; height: 30px; margin: 3px 5px; font-size: 10px; }
.tl__node--pin { font-size: 11px; box-shadow: 0 0 0 4px var(--color-surface), 0 0 0 5px var(--color-border); }
.tl__node--arrive { background: var(--color-primary); }
.tl__text { display: grid; gap: 2px; padding-top: 6px; min-width: 0; }
.tl__text strong { font-size: 16px; font-weight: 700; }
.tl__text > span:not(.lines) { font-size: 13px; color: var(--color-text-muted); }
.tl__line { font-weight: 700; }
.tl__badge--long { font-size: 11px; letter-spacing: -0.04em; }
</style>
