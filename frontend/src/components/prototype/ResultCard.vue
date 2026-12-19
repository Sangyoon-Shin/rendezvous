<script setup>
import DotSpinner from '@/components/app/DotSpinner.vue'
import { fetchAreaStory } from '@/api/prototypeApi'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed, ref, watch } from 'vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import { directionsUrl, stationLabel } from '@/config/kakaoLinks'
import { arrivalNote } from './arrival'
import { clockLabel } from '@/utils/departure'
import NearbySearch from './NearbySearch.vue'
import PlaceItem from './PlaceItem.vue'

/**
 * 추천 카드 (명세서 3.5): 지역 이름 → 이동 요약(한 줄) → 모임 목적과 맞는 정도(D-41) → 이 상권은
 * → 장소 특징(이곳을 선택하면·가볼 만한 곳·근처 검색) → 투표·길찾기 → 상세 보기(접힘).
 * D-60: 사람별 이동 수단·경로는 결과 맨 위 지도 패널이 맡고, 카드는 장소 특징 위주로 둔다.
 * 사람별 환승·도보 같은 세부 이동 정보와 점수·백분위는 상세 보기에만 둔다.
 */
// 12-19: "이 상권은" 문장을 LLM 이 친구에게 소개하듯 다시 쓰고 테마 태그를 붙인다 (서버가 역 · 목적마다 한 번만 만듦)
const story = ref(null)
const storyLoading = ref(false)
const props = defineProps({
  card: { type: Object, required: true },
  /** 모임 목적 이름 (상권 소개글을 목적에 맞춰 쓰는 데만) */
  purpose: { type: String, default: '' },
  dataAsOf: { type: String, default: '' },
  /**
   * 모임 투표·확정 (D-54). 없으면(빠른 추천) 표시하지 않는다.
   * { votes, voters[], mine, confirmed, canVote, canConfirm, busy }
   */
  pick: { type: Object, default: null },
  /** D-57: "이 후보 빼고 다시" 버튼을 보일지 (빠른 추천, 모임 주최자) */
  canExclude: { type: Boolean, default: false },
})
defineEmits(['places', 'route', 'vote', 'unvote', 'confirm', 'unconfirm', 'exclude'])

const UNVERIFIED_LABEL = { openingHours: '영업시간', reservation: '예약' }
const PREFERENCE_LABEL = { SUBWAY_FIRST: '지하철 우선', BUS_FIRST: '버스 우선', MIN_TRANSFER: '최소 환승' }
const BENEFIT_LABEL = {
  MENU_CHOICE: '메뉴 선택',
  CAFE_AFTER: '식사 후 카페',
  SECOND_ROUND: '2차',
  NEAR_EXIT: '역에서 가까움',
  ONE_RIDE_FOR_ALL: '환승 없음',
  CAFE_STAY: '카페 선택지',
  KARAOKE_CHOICE: '노래방 선택지',
  STUDY_CHOICE: '스터디카페 선택지',
  SPORTS_CHOICE: '실내 스포츠 선택지',
  GAME_CHOICE: '보드게임·방탈출 선택지',
}
const FIT_TONE = { GOOD: 'good', OK: 'accent', WEAK: 'warning' }
const FIT_LABEL = { GOOD: '잘 맞음', OK: '무난', WEAK: '아쉬움' }
const unverifiedText = (list) => (list || []).map((k) => UNVERIFIED_LABEL[k] || k).join('·')

const walkCourse = computed(() => props.card.arrivalPoint?.walkCourse)
const courseShape = { LOOP: '한 바퀴', OUT_AND_BACK: '왕복', ONE_WAY: '편도' }
const fromLabel = computed(() => (props.card.arrivalPoint?.kind === 'AREA' ? '상권 중심에서' : '역에서'))
const usesParkData = computed(() => (props.card.metrics || []).some((m) => m.code === 'facility.count.theme.walk'))
const maxMinutes = computed(() => Math.max(...props.card.participants.map((p) => p.durationMinutes)))
const minMinutes = computed(() => Math.min(...props.card.participants.map((p) => p.durationMinutes)))
const approx = computed(() => (props.card.travel.estimated ? '약 ' : ''))
const hasPhone = computed(() => props.card.visitCandidates.some((v) => v.phone))

/**
 * 카드 머리의 각자 시간 요약 (D-53): 후보를 고를 때 가장 먼저 보는 "나는 몇 분?"을 맨 위에.
 * 4명까지는 사람별, 5명 이상은 가장 긴·짧은 시간만 (머리가 여러 줄로 늘지 않게).
 */
const GLANCE_MAX_PEOPLE = 4
const glance = computed(() => {
  const ps = props.card.participants
  if (ps.length <= GLANCE_MAX_PEOPLE) {
    return ps.map((p) => ({ key: p.nickname, label: p.nickname, minutes: p.durationMinutes,
      far: ps.length > 1 && p.durationMinutes === maxMinutes.value }))
  }
  return [
    { key: 'max', label: '가장 긴 사람', minutes: maxMinutes.value, far: true },
    { key: 'min', label: '가장 짧은 사람', minutes: minMinutes.value, far: false },
  ]
})
/** 카드에서 바로 보여야 하는 이동 주의점 (조건 초과·도보·시간 차이). 나머지 이동 정보는 지도 패널에. */
const tripWarnings = computed(() => {
  const out = []
  const over = props.card.participants.filter((p) => !p.withinLimit).map((p) => p.nickname)
  if (over.length) out.push(`${over.join(', ')}: 설정한 이동 조건 초과`)
  for (const p of props.card.participants) if (p.walkNote) out.push(`${p.nickname}: ${p.walkNote}`)
  if (props.card.travel.spreadNote) out.push(props.card.travel.spreadNote)
  // 약속 시간이 확정된 모임: 귀가 마감을 못 지키는 사람 (006-departure-time, 표시만 · 순위 그대로)
  const late = props.card.participants.filter((p) => p.timing?.homeStatus === 'LATE')
  if (late.length) {
    out.push(`귀가 마감 못 지키는 사람 ${late.length}명: ` + late.map((p) => `${p.nickname}(${p.timing.lateMinutes}분 늦음)`).join(', '))
  }
  return out
})
/** 각자 이동 줄의 출발 · 도착 (약속 시간이 확정된 모임만) */
const timingText = (t) => {
  if (!t) return ''
  const arrive = clockLabel(t.homeArrival) + ' 도착'
  return `${clockLabel(t.leaveBy)} 출발 · ${arrive}` + (t.homeStatus === 'LATE' ? ` (마감 ${t.homeBy}보다 ${t.lateMinutes}분 늦음)` : '')
}
const fmt = (v) => (v === null || v === undefined ? '—' : Number.isInteger(v) ? v : v.toFixed(1))

watch(() => [props.card?.candidateAreaId, props.purpose], async ([areaId]) => {
  story.value = null
  if (!props.card?.district || !areaId) return
  storyLoading.value = true
  story.value = await fetchAreaStory(areaId, props.purpose || undefined)
  storyLoading.value = false
}, { immediate: true })
</script>

<template>
  <BasePanel as="article" padding="lg" class="card">
    <header class="card__head">
      <span class="rank" :aria-label="card.rank + '순위'">{{ card.rank }}</span>
      <div class="card__title">
        <p class="lines">{{ card.lines.join(' · ') }}</p>
        <h3>{{ card.displayName }}</h3>
        <p v-if="arrivalNote(card)" class="arrival-note">{{ arrivalNote(card) }}</p>
      </div>
      <BaseBadge v-if="pick?.confirmed" tone="good">만날 곳으로 확정</BaseBadge>
    </header>

    <div class="trip">
    <p class="glance" :aria-label="`각자 이동시간 요약${card.travel.estimated ? ' (추정)' : ''}`">
      <span class="trip__label" aria-hidden="true">이동</span>
      <span v-for="g in glance" :key="g.key" class="glance__item" :class="{ 'glance__item--far': g.far }">
        <span class="glance__who">{{ g.label }}</span>
        <strong>{{ approx }}{{ g.minutes }}분</strong>
      </span>
      <span v-if="card.participants.length > 1" class="glance__item glance__spread"
            :class="{ 'glance__spread--big': card.travel.spreadNote }">
        <span class="glance__who">차이</span>
        <strong>{{ card.travel.spreadMinutes }}분</strong>
      </span>
      <BaseBadge v-if="card.travel.estimated" tone="warning">추정</BaseBadge>
    </p>
    <ul v-if="tripWarnings.length" class="trip__warn">
      <li v-for="w in tripWarnings" :key="w">{{ w }}</li>
    </ul>
    </div>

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
      <div v-if="storyLoading" class="district-loading">
        <DotSpinner :size="34" label="동네 소개를 쓰는 중" />
        <span>랑이가 동네 소개를 쓰고 있어요…</span>
      </div>
      <template v-else>
        <p class="district-text">{{ story?.story ?? card.district.description }}</p>
        <p class="district-tags">
          <span v-for="t in (story?.tags?.length ? story.tags : card.district.purposes ?? [])" :key="t" class="tag">#{{ t }}</span>
        </p>
      </template>
    </section>

    <section v-if="walkCourse" class="place" aria-label="산책 코스">
      <h4 class="place__title">모인 뒤 걷는 코스</h4>
      <p>{{ courseShape[walkCourse.shape] }}<template v-if="walkCourse.distanceMeters">
        · {{ walkCourse.distanceMeters / 1000 }}km</template><template v-if="walkCourse.minutes">
        · 약 {{ walkCourse.minutes }}분</template><template v-else> · 소요시간 미확인</template></p>
      <a :href="walkCourse.guideUrl" target="_blank" rel="noopener noreferrer">공식 코스 안내</a>
    </section>
    <div v-else class="place">
    <h4 class="place__title">장소 특징</h4>

    <section v-if="card.selectionBenefits.length" class="benefits" aria-label="이곳을 선택하면">
      <h5>이곳을 선택하면</h5>
      <ul>
        <li v-for="b in card.selectionBenefits" :key="b.code">
          <strong>{{ b.text }}</strong>
          <span class="detail">{{ b.detail }}</span>
        </li>
      </ul>
    </section>

    <section class="visits" aria-label="가볼 만한 곳">
      <h5>가볼 만한 곳</h5>
      <ul v-if="card.visitCandidates.length">
        <PlaceItem v-for="v in card.visitCandidates" :key="v.placeId" :place="v" :from="fromLabel" />
      </ul>
      <p v-else class="muted">가게 정보를 불러오지 못했어요.</p>
      <NearbySearch :area-id="card.candidateAreaId" :area-name="card.displayName" :from="fromLabel"
        @results="$emit('places', $event)" @show-map="$emit('route')" />
    </section>

    </div>

    <section v-if="pick" class="pick" :aria-label="card.displayName + ' 투표'">
      <p class="pick__count" role="status">
        <strong>{{ pick.votes }}표</strong>
        <span v-if="pick.voters.length" class="muted"> · {{ pick.voters.join(', ') }}</span>
      </p>
      <div class="pick__actions">
        <BaseButton v-if="pick.canVote" :pressed="pick.mine" :disabled="pick.busy"
          :aria-label="pick.mine ? card.displayName + ' 투표 취소' : card.displayName + '에 투표'"
          @click="$emit(pick.mine ? 'unvote' : 'vote')">
          <RdvIcon :name="pick.mine ? 'check' : 'heart'" :size="16" /> {{ pick.mine ? '내가 고른 곳' : '여기 좋아요' }}
        </BaseButton>
        <template v-if="pick.canConfirm">
          <BaseButton v-if="!pick.confirmed" variant="primary" :disabled="pick.busy" @click="$emit('confirm')">
            이곳으로 확정
          </BaseButton>
          <BaseButton v-else variant="ghost" :disabled="pick.busy" @click="$emit('unconfirm')">확정 취소</BaseButton>
        </template>
      </div>
    </section>

    <div v-if="card.arrivalPoint" class="route-actions">
      <BaseButton class="route-button" :aria-label="card.displayName + ' 경로 보기'"
        @click="$emit('route')"><RdvIcon name="route" :size="16" /> 경로 보기</BaseButton>
      <a class="directions" :href="directionsUrl(walkCourse?.meetingPoint ?? card.displayName, card.arrivalPoint.lat, card.arrivalPoint.lng, !walkCourse)"
         target="_blank" rel="noopener noreferrer"
         :aria-label="(walkCourse?.meetingPoint ?? stationLabel(card.displayName)) + ' 카카오맵 길찾기 (새 창)'">카카오맵 길찾기</a>
      <BaseButton v-if="canExclude" variant="link" class="exclude" @click="$emit('exclude')">
        이 후보 빼고 다시
      </BaseButton>
    </div>

    <BaseDisclosure summary="상세 보기" class="more">
      <h5>각자 이동 <span class="muted">(참고)</span></h5>
      <ul class="travel">
        <li v-for="p in card.participants" :key="p.nickname">
          <span class="who">{{ p.nickname }}<span v-if="p.originNear" class="from">{{ p.originNear }}</span></span>
          <span class="time">{{ approx }}{{ p.durationMinutes }}분</span>
          <span class="meta">
            환승 {{ p.transferCount }}회<template v-if="p.walkingMinutes != null"> · 도보 {{ p.walkingEstimated ? '약 ' : '' }}{{ p.walkingMinutes }}분</template><template v-if="PREFERENCE_LABEL[p.preference]"> · {{ PREFERENCE_LABEL[p.preference] }}</template>
          </span>
          <span v-if="p.timing" class="meta" :class="{ 'meta--late': p.timing.homeStatus === 'LATE' }">{{ timingText(p.timing) }}</span>
        </li>
      </ul>
      <h5>점수·근거</h5>
      <dl>
        <div>
          <dt>목적 적합도</dt>
          <dd>{{ fmt(card.scores.activity) }}점<span v-if="card.purposeFit?.topPercent" class="muted">
            · 추천 범위 역 중 상위 {{ card.purposeFit.topPercent }}%</span></dd>
        </div>
        <div v-for="m in card.metrics" :key="m.code">
          <dt>{{ m.label }}</dt>
          <dd>{{ m.status === 'MISSING' ? '데이터 없음' : `${fmt(m.rawValue)}${m.unit}` }}
            <span v-if="m.score != null" class="muted">({{ fmt(m.score) }}점)</span></dd>
        </div>
        <div v-for="b in card.selectionBenefits" :key="'basis-' + b.code">
          <dt>근거 · {{ BENEFIT_LABEL[b.code] || b.code }}</dt>
          <dd>{{ fmt(b.basis.value) }}{{ b.basis.unit }}
            <span v-if="b.basis.comparedTo !== null" class="muted">· 다른 후보 최대 {{ fmt(b.basis.comparedTo) }}{{ b.basis.unit }}</span>
            <span class="muted">· {{ b.basis.quality === 'ESTIMATED' ? '추정' : '확인' }}</span></dd>
        </div>
      </dl>
    </BaseDisclosure>
  </BasePanel>
</template>

<style scoped>
.card {
  gap: var(--space-4);
}
.card__head { display: flex; flex-wrap: wrap; gap: 8px 12px; align-items: flex-start; }
.card__title { flex: 1; min-width: 0; }
/* 순위 배지 (9355b1f 에 있던 것) */
.rank {
  flex: none;
  width: 28px;
  height: 28px;
  margin-top: 2px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  font-weight: 700;
  font-size: 14px;
  background: var(--color-accent);
  color: var(--color-on-accent);
}
.pick {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
  padding-top: var(--space-3);
  border-top: 1px solid var(--color-border);
}
.pick__count { margin: 0; font-size: var(--font-sm); }
.pick__actions { display: flex; flex-wrap: wrap; gap: var(--space-2); }
.pick__actions :deep(.btn) { min-height: 44px; }
.trip { display: grid; gap: 6px; margin-top: calc(-1 * var(--space-2)); }
.trip__label { align-self: center; font-size: 12px; font-weight: 700; color: var(--color-text-muted); margin-right: 2px; }
.trip__warn { display: grid; gap: 2px; font-size: 12px; color: var(--color-warn); }
.trip__warn li::before { content: '! '; font-weight: 700; }
.place {
  display: grid;
  gap: var(--space-3);
  padding-top: var(--space-3);
  border-top: 1px solid var(--color-border);
}
.place__title { margin: 0; font-size: 14px; color: var(--color-text); }
h5 { margin: 0 0 6px; font-size: 13px; font-weight: 600; color: var(--color-text-muted); }
.more h5 { margin: var(--space-2) 0 4px; }
.glance {
  margin: 0;
  align-items: center;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.glance__item {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 4px 10px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  font-size: var(--font-sm);
  max-width: 100%;
}
.glance__who {
  color: var(--color-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 9em;
}
.glance__item--far { border-color: var(--color-accent); }
.glance__spread { background: var(--color-bg); }
.glance__spread--big { border-color: var(--color-accent); color: var(--color-accent-text); }
.route-actions { display: flex; flex-wrap: wrap; align-items: center; gap: var(--space-2) var(--space-4); }
.route-button { min-height: 44px; color: var(--color-accent-text); }
.exclude { min-height: 44px; margin-left: auto; color: var(--color-text-muted); }
.directions {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  font-weight: 600;
  color: var(--color-accent-text);
}
h3 {
  margin: 0;
  font: 700 clamp(24px, 3vw, 34px)/1.2 var(--font-heading);
  letter-spacing: var(--tracking-heading);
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
  padding: 16px 18px;
  border-radius: 18px;
  background: linear-gradient(135deg, rgb(255 79 154 / .06), rgb(124 58 237 / .07));
}
.district h4 { margin: 0 0 8px; }
.district-loading { display: flex; align-items: center; gap: 12px; min-height: 48px; font-size: 14px; color: var(--color-text-muted); }
.district-tags { display: flex; flex-wrap: wrap; gap: 6px; margin: 10px 0 0; }
.tag { padding: 4px 10px; border-radius: 999px; background: var(--color-surface); color: #7c3aed; font-size: 13px; font-weight: 700; box-shadow: 0 1px 0 rgb(124 58 237 / .12); }
:root[data-theme='dark'] .tag { color: #c4b5fd; }
.district-name {
  font-weight: 500;
  color: var(--color-text-muted);
}
.district-name::before {
  content: '· ';
}
.district-text {
  margin: 0;
  font-size: 15px;
  line-height: 1.7;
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
.benefits h5 {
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
.meta {
  font-size: 13px;
  color: var(--color-text-muted);
}
.visit-extra {
  flex-basis: 100%;
  display: flex;
  flex-wrap: wrap;
  gap: 2px 10px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.visits .phone {
  font-weight: 400;
  color: var(--color-accent-text);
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
.meta--late { color: var(--color-bad); font-weight: 700; }
.who { min-width: 0; }
.from {
  margin-left: 4px;
  font-size: 12px;
  color: var(--color-text-muted);
}
.time {
  font-variant-numeric: tabular-nums;
  font-weight: 600;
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
