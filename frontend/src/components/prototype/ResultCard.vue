<script setup>
import DotSpinner from '@/components/app/DotSpinner.vue'
import { fetchAreaStory } from '@/api/prototypeApi'
import LineBadges from '@/components/app/LineBadges.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import { computed, ref, watch } from 'vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import { directionsUrl, stationLabel } from '@/config/kakaoLinks'
import { arrivalNote } from './arrival'
import { activityLevel } from './activity'
import ActivityMark from './ActivityMark.vue'
import NearbySearch from './NearbySearch.vue'
import PlaceItem from './PlaceItem.vue'

/**
 * 추천 카드 (명세서 3.5): 지역 이름 → 이동 요약(한 줄) → 모임 목적과 맞는 정도(D-41) → 이 상권은
 * → 장소 특징(이곳을 선택하면·가볼 만한 곳·근처 검색) → 투표·길찾기.
 * D-60: 사람별 이동 수단·경로는 결과 맨 위 지도 패널이 맡고, 카드는 장소 특징 위주로 둔다.
 * 12-22 상윤: 상세 보기(점수 · 백분위 · 사람별 환승)는 없앴다. 사람별 이동은 지도 아래 목록에서 본다.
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

const activity = computed(() => activityLevel(props.card.purposeFit?.activityTopPercent))
const walkCourse = computed(() => props.card.arrivalPoint?.walkCourse)
const courseShape = { LOOP: '한 바퀴', OUT_AND_BACK: '왕복', ONE_WAY: '편도' }
const maxMinutes = computed(() => Math.max(...props.card.participants.map((p) => p.durationMinutes)))
const minMinutes = computed(() => Math.min(...props.card.participants.map((p) => p.durationMinutes)))
const approx = computed(() => (props.card.travel.estimated ? '약 ' : ''))

/**
 * 카드 머리의 각자 시간 요약 (D-53): 후보를 고를 때 가장 먼저 보는 "나는 몇 분?"을 맨 위에.
 * 4명까지는 사람별, 5명 이상은 가장 긴·짧은 시간만 (머리가 여러 줄로 늘지 않게).
 */
const GLANCE_MAX_PEOPLE = 4
/** 가장 빠른 사람과 가장 오래 걸리는 사람에게 번개 · 시계 아이콘 (모두 같으면 없음) */
function markOf(minutes) {
  if (maxMinutes.value === minMinutes.value) return null
  return minutes === minMinutes.value ? 'fast' : minutes === maxMinutes.value ? 'slow' : null
}
const glance = computed(() => {
  const ps = props.card.participants
  if (ps.length <= GLANCE_MAX_PEOPLE) {
    return ps.map((p) => ({ key: p.nickname, label: p.nickname, minutes: p.durationMinutes,
      mark: markOf(p.durationMinutes) }))
  }
  return [
    { key: 'max', label: '가장 긴 사람', minutes: maxMinutes.value, mark: markOf(maxMinutes.value) },
    { key: 'min', label: '가장 짧은 사람', minutes: minMinutes.value, mark: markOf(minMinutes.value) },
  ]
})
/** 카드에서 바로 보여야 하는 이동 주의점 (조건 초과·도보·시간 차이). 나머지 이동 정보는 지도 패널에. */
const tripWarnings = computed(() => {
  const out = []
  const over = props.card.participants.filter((p) => !p.withinLimit).map((p) => p.nickname)
  if (over.length) out.push(`${over.join(', ')}: 설정한 이동 조건 초과`)
  for (const p of props.card.participants) if (p.walkNote) out.push(`${p.nickname}: ${p.walkNote}`)
  if (props.card.travel.spreadNote) out.push(props.card.travel.spreadNote)
  return out
})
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
        <LineBadges :lines="card.lines" />
        <h3>{{ card.displayName }}</h3>
        <p v-if="arrivalNote(card)" class="arrival-note">{{ arrivalNote(card) }}</p>
      </div>
      <p v-if="pick?.confirmed" class="here"><RdvMascot holding="yes" :size="44" />여기서 만나요</p>
    </header>

    <div class="trip">
    <p class="glance" :aria-label="`각자 이동시간 요약${card.travel.estimated ? ' (추정)' : ''}`">
      <span v-for="g in glance" :key="g.key" class="glance__item">
        <RdvIcon v-if="g.mark" class="glance__mark" :class="'glance__mark--' + g.mark" :name="g.mark === 'fast' ? 'bolt' : 'clock'"
          :size="15" :stroke="2.2" :label="g.mark === 'fast' ? '가장 빨라요' : '가장 오래 걸려요'" />
        <span class="glance__who">{{ g.label }}</span>
        <strong>{{ approx }}{{ g.minutes }}분</strong>
      </span>
      <span v-if="card.participants.length > 1" class="glance__item glance__spread">
        <span class="glance__who">시간 차이</span>
        <strong>{{ card.travel.spreadMinutes }}분</strong>
      </span>
      <BaseBadge v-if="card.travel.estimated" tone="warning">추정</BaseBadge>
    </p>
    <ul v-if="tripWarnings.length" class="trip__warn">
      <li v-for="w in tripWarnings" :key="w">{{ w }}</li>
    </ul>
    </div>

    <section v-if="card.purposeFit" class="fit" :class="'fit--' + card.purposeFit.level" aria-label="모임 목적과 맞는 정도">
      <p class="fit-headline">{{ card.purposeFit.headline }}</p>
      <ul v-if="card.purposeFit.reasons?.length" class="fit-reasons">
        <li v-for="r in card.purposeFit.reasons" :key="r">{{ r }}</li>
      </ul>
      <div v-if="activity" class="activity">
        <ActivityMark class="activity__mark" :level="activity.level" />
        <p class="activity__text"><strong>상권이 {{ activity.label }}</strong>
          <span>수도권 역 중 가게 수 상위&nbsp;{{ card.purposeFit.activityTopPercent }}%</span></p>
      </div>
    </section>

    <section v-if="card.district" class="district" aria-label="이 상권은">
      <h4>{{ card.district.name }}</h4>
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
      <p>{{ courseShape[walkCourse.shape] }}<template v-if="walkCourse.distanceMeters">, {{ walkCourse.distanceMeters / 1000 }}km</template><template v-if="walkCourse.minutes">, 약 {{ walkCourse.minutes }}분</template><template v-else>, 소요시간 미확인</template></p>
      <a :href="walkCourse.guideUrl" target="_blank" rel="noopener noreferrer">공식 코스 안내</a>
    </section>
    <div v-else class="place">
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
        <PlaceItem v-for="v in card.visitCandidates" :key="v.placeId" :place="v" :area="card.displayName" />
      </ul>
      <p v-else class="muted">가게 정보를 불러오지 못했어요.</p>
      <NearbySearch :area-id="card.candidateAreaId" :area-name="card.displayName"
        @results="$emit('places', $event)" @show-map="$emit('route')" />
    </section>

    </div>

    <section v-if="pick" class="pick" :aria-label="card.displayName + ' 투표'">
      <p class="pick__count" role="status">
        <strong>{{ pick.votes }}표</strong>
        <span v-if="pick.voters.length" class="muted"> {{ pick.voters.join(', ') }}</span>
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

  </BasePanel>
</template>

<style scoped>
.card {
  gap: var(--space-4);
}
.card__head { display: flex; flex-wrap: wrap; gap: 8px 12px; align-items: flex-start; }
.card__title { flex: 1; min-width: 0; }
/* 후보 번호: 배경 없이 굵은 숫자만 (노선 로고와 헷갈리지 않게) */
.rank {
  flex: none;
  font: 900 26px/26px var(--font-heading);
  color: var(--color-text);
}
.here { flex: none; display: grid; justify-items: center; gap: 2px; margin: -8px 0 0; font-size: 14px; font-weight: 800; color: var(--color-accent-text); }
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
.pick__count .muted { margin-left: 6px; }
@media (max-width: 767px) { .card { padding: 16px; } }
.pick__actions { display: flex; flex-wrap: wrap; gap: var(--space-2); }
.pick__actions :deep(.btn) { min-height: 44px; }
.trip { display: grid; gap: 6px; margin-top: calc(-1 * var(--space-2)); }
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
  border-radius: 8px;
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
.glance__mark { flex: none; align-self: center; }
.glance__mark--fast { color: var(--color-brand-text); }
.glance__mark--slow { color: var(--color-gap-text); }
/* 사람이 아니라 "차이"라서 혼자 다른 색 */
.glance__spread { border-color: transparent; background: var(--color-gap-bg); color: var(--color-gap-text); font-weight: 600; }
.glance__spread .glance__who { color: inherit; }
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
  font: 800 22px/1.3 var(--font-heading);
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
.activity { display: flex; align-items: center; gap: 12px; margin-top: 12px; }
.activity__mark { flex: none; }
.activity__text { margin: 0; font-size: 13px; line-height: 1.45; }
.activity__text strong { display: block; font-size: 14px; }
.district {
  padding: 14px 16px;
  border-radius: var(--radius-md);
  background: var(--color-fill);
}
.district h4 { margin: 0 0 8px; }
.district-loading { display: flex; align-items: center; gap: 12px; min-height: 48px; font-size: 14px; color: var(--color-text-muted); }
.district-tags { display: flex; flex-wrap: wrap; gap: 6px; margin: 10px 0 0; }
.tag { padding: 4px 10px; border-radius: 8px; background: var(--color-surface); color: var(--color-accent-text); font-size: 13px; font-weight: 700; }
.district-text {
  margin: 0;
  font-size: 15px;
  line-height: 1.7;
}
.benefits {
  background: var(--color-accent-bg);
  border-radius: var(--radius-md);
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
</style>
