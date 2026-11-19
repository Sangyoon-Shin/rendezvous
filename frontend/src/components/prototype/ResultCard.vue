<script setup>
import { computed } from 'vue'

/**
 * 추천 카드 (명세서 3.5): 지역 이름 → 이곳을 선택하면 → 실제 방문 후보 → 각자 이동시간(참고) → 상세 보기(접힘).
 * 점수·백분위 같은 내부 수치는 상세 보기에만 둔다.
 */
const props = defineProps({
  card: { type: Object, required: true },
  dataAsOf: { type: String, default: '' },
})

const UNVERIFIED_LABEL = { openingHours: '영업시간', reservation: '예약' }
const BENEFIT_LABEL = {
  MENU_CHOICE: '메뉴 선택',
  CAFE_AFTER: '식사 후 카페',
  SECOND_ROUND: '2차',
  NEAR_EXIT: '역에서 가까움',
  ONE_RIDE_FOR_ALL: '환승 없음',
  CAFE_STAY: '카페 선택지',
}
const unverifiedText = (list) => (list || []).map((k) => UNVERIFIED_LABEL[k] || k).join('·')

const maxMinutes = computed(() => Math.max(...props.card.participants.map((p) => p.durationMinutes)))
const fmt = (v) => (v === null || v === undefined ? '—' : Number.isInteger(v) ? v : v.toFixed(1))
</script>

<template>
  <article class="card">
    <header class="card__head">
      <span class="rank">{{ card.rank }}</span>
      <div>
        <h3>{{ card.displayName }}</h3>
        <p class="lines">{{ card.lines.join(' · ') }}</p>
      </div>
    </header>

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
          <span class="meta">{{ v.category }} · 역에서 도보 {{ v.walkEstimated ? '약 ' : '' }}{{ v.walkMinutes }}분</span>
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
        <span v-if="card.travel.estimated" class="badge warn">추정</span>
      </h4>
      <ul>
        <li v-for="p in card.participants" :key="p.nickname" :class="{ far: p.durationMinutes === maxMinutes }">
          <span class="who">
            {{ p.nickname }}
            <span v-if="p.originNear" class="from">{{ p.originNear }}</span>
          </span>
          <span class="time">{{ card.travel.estimated ? '약 ' : '' }}{{ p.durationMinutes }}분</span>
          <span class="meta">
            환승 {{ p.transferCount }}회<template v-if="p.walkingMinutes != null"> · 도보 {{ p.walkingEstimated ? '약 ' : '' }}{{ p.walkingMinutes }}분</template>
          </span>
          <span v-if="!p.withinLimit" class="badge warn row-note">설정한 이동 조건 초과</span>
          <span v-if="p.walkNote" class="walk-note row-note">{{ p.walkNote }}</span>
        </li>
      </ul>
      <p v-if="card.travel.spreadNote" class="spread">{{ card.travel.spreadNote }}</p>
    </section>

    <details class="more">
      <summary>상세 보기</summary>
      <dl>
        <div>
          <dt>목적 적합도</dt>
          <dd>{{ fmt(card.scores.activity) }}점</dd>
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
      <p class="muted small">상가정보 기준 {{ dataAsOf }} · 반경 500m · 도보는 직선거리로 추정</p>
    </details>
  </article>
</template>

<style scoped>
.card {
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-surface);
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}
.card__head {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}
.rank {
  flex: none;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-weight: 700;
  font-size: 14px;
  background: var(--color-accent);
  color: var(--color-on-accent);
}
h3 {
  margin: 0;
  font-size: 20px;
  line-height: 1.3;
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
ul {
  margin: 0;
  padding: 0;
  list-style: none;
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
  grid-template-columns: 1fr auto auto;
  gap: 10px;
  padding: 3px 0;
  align-items: baseline;
}
.who {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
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
  margin: 6px 0 0;
  font-size: 13px;
  padding: 6px 10px;
  border-radius: 8px;
  background: var(--color-warn-bg);
  color: var(--color-warn);
}
.badge {
  font-size: 11px;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: 999px;
}
.badge.warn {
  background: var(--color-warn-bg);
  color: var(--color-warn);
}
.more summary {
  cursor: pointer;
  font-size: 13px;
  color: var(--color-text-muted);
}
.more dl {
  margin: 8px 0 0;
  font-size: 13px;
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
.muted {
  color: var(--color-text-muted);
}
.small {
  font-size: 12px;
  margin: 8px 0 0;
}
</style>
