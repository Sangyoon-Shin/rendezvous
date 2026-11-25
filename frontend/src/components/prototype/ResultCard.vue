<script setup>
import { computed } from 'vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import { arrivalNote } from './arrival'

/**
 * 추천 카드 (명세서 3.5): 지역 이름 → 모임 목적과 맞는 정도(D-41) → 이 상권은 → 이곳을 선택하면 → 실제 방문 후보
 * → 각자 이동시간(참고) → 상세 보기(접힘).
 * 점수·백분위 같은 내부 수치는 상세 보기에만 둔다.
 */
const props = defineProps({
  card: { type: Object, required: true },
  dataAsOf: { type: String, default: '' },
})

defineEmits(['route'])

const UNVERIFIED_LABEL = { openingHours: '영업시간', reservation: '예약' }
const PREFERENCE_LABEL = { SUBWAY_FIRST: '지하철 우선', BUS_FIRST: '버스 우선', MIN_TRANSFER: '최소 환승' }
const BENEFIT_LABEL = {
  MENU_CHOICE: '메뉴 선택',
  CAFE_AFTER: '식사 후 카페',
  SECOND_ROUND: '2차',
  NEAR_EXIT: '역에서 가까움',
  ONE_RIDE_FOR_ALL: '환승 없음',
  CAFE_STAY: '카페 선택지',
}
const FIT_TONE = { GOOD: 'good', OK: 'accent', WEAK: 'warning' }
const FIT_LABEL = { GOOD: '잘 맞음', OK: '무난', WEAK: '아쉬움' }
const unverifiedText = (list) => (list || []).map((k) => UNVERIFIED_LABEL[k] || k).join('·')

const maxMinutes = computed(() => Math.max(...props.card.participants.map((p) => p.durationMinutes)))
const fmt = (v) => (v === null || v === undefined ? '—' : Number.isInteger(v) ? v : v.toFixed(1))
</script>

<template>
  <BasePanel as="article" padding="lg" class="card">
    <header class="card__head">
      <div>
        <p class="lines">{{ card.lines.join(' · ') }}</p>
        <h3>{{ card.displayName }}</h3>
        <p v-if="arrivalNote(card)" class="arrival-note">{{ arrivalNote(card) }}</p>
      </div>
      <span class="card-max">최대 {{ card.travel.estimated ? '약 ' : '' }}{{ card.travel.maxMinutes }}분</span>
    </header>

    <section v-if="card.purposeFit" class="fit" :class="'fit--' + card.purposeFit.level" aria-label="모임 목적과 맞는 정도">
      <h4>
        모임 목적과 맞는 정도
        <BaseBadge :tone="FIT_TONE[card.purposeFit.level] || 'neutral'">{{ FIT_LABEL[card.purposeFit.level] }}</BaseBadge>
      </h4>
      <p class="fit-headline">{{ card.purposeFit.headline }}</p>
      <ul v-if="card.purposeFit.reasons?.length" class="fit-reasons">
        <li v-for="r in card.purposeFit.reasons" :key="r">{{ r }}</li>
      </ul>
    </section>

    <section v-if="card.district" class="district" aria-label="이 상권은">
      <h4>
        이 상권은
        <span class="district-name">{{ card.district.name }}</span>
      </h4>
      <p class="district-text">{{ card.district.description }}</p>
      <p v-if="card.district.purposes?.length" class="district-fit">
        <BaseBadge v-for="p in card.district.purposes" :key="p" tone="accent">{{ p }} 추천</BaseBadge>
      </p>
    </section>

    <section v-if="card.selectionBenefits.length" class="benefits" aria-label="이곳을 선택하면">
      <h4>이곳을 선택하면</h4>
      <ul>
        <li v-for="b in card.selectionBenefits" :key="b.code">
          <strong>{{ b.text }}</strong>
          <span class="detail">{{ b.detail }}</span>
        </li>
      </ul>
    </section>

    <section class="visits" aria-label="가볼 만한 곳">
      <h4>가볼 만한 곳</h4>
      <ul v-if="card.visitCandidates.length">
        <li v-for="v in card.visitCandidates" :key="v.placeId">
          <a v-if="v.placeUrl" :href="v.placeUrl" target="_blank" rel="noopener noreferrer">{{ v.name }}</a>
          <span v-else>{{ v.name }}</span>
          <span class="meta">{{ v.category }} · {{ card.arrivalPoint?.kind === 'AREA' ? '상권 중심에서' : '역에서' }} 도보 {{ v.walkEstimated ? '약 ' : '' }}{{ v.walkMinutes }}분</span>
        </li>
      </ul>
      <p v-else class="muted">가게 정보를 불러오지 못했어요.</p>
      <p v-if="card.visitCandidates.length" class="note">
        {{ unverifiedText(card.visitCandidates[0].unverified) }} 미확인 — 방문 전에 확인해 주세요.
      </p>
    </section>

    <section class="travel" aria-label="각자 이동시간">
      <h4>
        각자 이동시간 <span class="muted">(참고)</span>
        <BaseBadge v-if="card.travel.estimated" tone="warning">추정</BaseBadge>
      </h4>
      <ul>
        <li v-for="p in card.participants" :key="p.nickname" :class="{ far: p.durationMinutes === maxMinutes }">
          <span class="who">
            {{ p.nickname }}
            <span v-if="p.originNear" class="from">{{ p.originNear }}</span>
          </span>
          <span class="time">{{ card.travel.estimated ? '약 ' : '' }}{{ p.durationMinutes }}분</span>
          <span class="meta">
            환승 {{ p.transferCount }}회<template v-if="p.walkingMinutes != null"> · 도보 {{ p.walkingEstimated ? '약 ' : '' }}{{ p.walkingMinutes }}분</template><template v-if="PREFERENCE_LABEL[p.preference]"> · {{ PREFERENCE_LABEL[p.preference] }}</template>
          </span>
          <BaseBadge v-if="!p.withinLimit" tone="warning" class="row-note">설정한 이동 조건 초과</BaseBadge>
          <span v-if="p.walkNote" class="walk-note row-note">{{ p.walkNote }}</span>
        </li>
      </ul>
      <BaseAlert v-if="card.travel.spreadNote" tone="warning" class="spread">{{ card.travel.spreadNote }}</BaseAlert>
    </section>

    <BaseButton v-if="card.arrivalPoint" class="route-button" :aria-label="card.displayName + ' 경로 보기'"
      @click="$emit('route')">경로 보기 <span aria-hidden="true">↗</span></BaseButton>

    <BaseDisclosure summary="상세 보기" class="more">
      <dl>
        <div>
          <dt>목적 적합도</dt>
          <dd>{{ fmt(card.scores.activity) }}점<span v-if="card.purposeFit?.topPercent" class="muted">
            · 추천 범위 역 중 상위 {{ card.purposeFit.topPercent }}%</span></dd>
        </div>
        <div v-for="m in card.metrics" :key="m.code">
          <dt>{{ m.label }}</dt>
          <dd>{{ m.status === 'MISSING' ? '데이터 없음' : `${fmt(m.rawValue)}${m.unit}` }}
            <span class="muted">({{ fmt(m.score) }}점)</span></dd>
        </div>
        <div v-for="b in card.selectionBenefits" :key="'basis-' + b.code">
          <dt>근거 · {{ BENEFIT_LABEL[b.code] || b.code }}</dt>
          <dd>{{ fmt(b.basis.value) }}{{ b.basis.unit }}
            <span v-if="b.basis.comparedTo !== null" class="muted">· 다른 후보 최대 {{ fmt(b.basis.comparedTo) }}{{ b.basis.unit }}</span>
            <span class="muted">· {{ b.basis.quality === 'ESTIMATED' ? '추정' : '확인' }}</span></dd>
        </div>
      </dl>
      <p class="muted small basis-note">상가정보 기준 {{ dataAsOf }} · 반경 500m · 도보는 직선거리로 추정</p>
      <p v-if="card.district" class="muted small basis-note">상권 설명은 공공 상가정보로 수도권 상권들과 비교해 만든 문장이에요.</p>
    </BaseDisclosure>
  </BasePanel>
</template>

<style scoped>
.card {
  gap: var(--space-4);
  border-top: 3px solid var(--color-accent);
}
.card__head { display: flex; flex-wrap: wrap; gap: 8px; align-items: end; justify-content: space-between; }
.card-max { color: var(--color-text-muted); font-size: var(--font-sm); }
.route-button { align-self: flex-start; min-height: 44px; color: var(--color-accent-text); }
h3 {
  margin: 0;
  font: 700 clamp(24px, 3vw, 34px)/1.2 var(--font-editorial);
  letter-spacing: -.055em;
}
h4 {
  margin: 0 0 6px;
  font-size: 13px;
  color: var(--color-text-muted);
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 6px;
}
.lines {
  margin: 2px 0 0;
  font-size: 13px;
  color: var(--color-text-muted);
}
.arrival-note {
  margin: 2px 0 0;
  font-size: 13px;
  color: var(--color-text-muted);
}
ul {
  margin: 0;
  padding: 0;
  list-style: none;
}
.fit-headline {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
}
.fit-reasons {
  margin-top: 6px;
  font-size: 13px;
  color: var(--color-text-muted);
}
.fit-reasons li::before {
  content: '· ';
}
.district {
  border-left: 3px solid var(--color-border);
  padding: 2px 0 2px 12px;
}
.district-name {
  font-weight: 500;
  color: var(--color-text-muted);
}
.district-name::before {
  content: '· ';
}
.district-text {
  margin: 0;
  font-size: 14px;
  line-height: 1.6;
}
.district-fit {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 8px 0 0;
}
.benefits {
  background: var(--color-accent-bg);
  border-radius: 10px;
  padding: 12px 14px;
}
.benefits h4 {
  color: var(--color-accent-text);
}
.benefits li + li {
  margin-top: 8px;
}
.benefits strong {
  display: block;
  font-size: 16px;
}
.detail {
  font-size: 13px;
  color: var(--color-text-muted);
}
.visits li {
  display: flex;
  flex-wrap: wrap;
  column-gap: 8px;
  padding: 5px 0;
  border-top: 1px solid var(--color-border);
}
.visits li:first-child {
  border-top: 0;
}
.visits a {
  font-weight: 600;
  text-decoration: none;
}
.visits a:hover {
  text-decoration: underline;
}
.meta {
  font-size: 13px;
  color: var(--color-text-muted);
}
.note {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
.travel li {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 0 8px;
  padding: 3px 0;
  align-items: baseline;
}
.travel li > .meta { grid-column: 1 / -1; }
.who { min-width: 0; }
.from {
  margin-left: 4px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.row-note {
  grid-column: 1 / -1;
  justify-self: start;
}
.walk-note {
  font-size: 12px;
  color: var(--color-warn);
}
.time {
  font-variant-numeric: tabular-nums;
  font-weight: 600;
}
.travel li.far .time {
  color: var(--color-text);
}
.spread {
  margin-top: 6px;
  padding: 6px 10px;
  font-size: var(--font-sm);
}
.more dl {
  margin: 0;
}
.more dl div {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 3px 0;
  border-top: 1px solid var(--color-border);
}
.more dt {
  color: var(--color-text-muted);
}
.more dd {
  margin: 0;
  text-align: right;
}
.basis-note {
  margin: var(--space-2) 0 0;
}
</style>
