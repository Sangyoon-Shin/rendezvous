<script setup>
import FirstTip from '@/components/app/FirstTip.vue'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import CandidateRouteMap from './CandidateRouteMap.vue'
import { balancedReason } from './balanced.js'
import ResultCard from './ResultCard.vue'

const props = defineProps({
  cards: { type: Array, required: true },
  balanced: Boolean,
  purpose: { type: String, default: '' },
  /** 목적 코드 — 지도에 주변 가게 핀을 찾을 때 쓴다 */
  purposeCode: { type: String, default: '' },
  dataAsOf: { type: String, default: '' },
  origins: { type: Object, default: () => ({}) },
  sharedMeeting: { type: Boolean, default: false },
  viewerNickname: { type: String, default: null },
  commonSummary: { type: String, default: '' },
  /**
   * 모임 투표·확정 (D-54). null 이면 표시하지 않는다.
   * { tallies[{stationGroupId,count,voters}], myVote, confirmedId, canVote, canConfirm, busy }
   */
  decision: { type: Object, default: null },
  /** D-57: 후보 빼고 다시 받기 (빠른 추천, 모임 주최자). 다시 받으면 경로 조회를 새로 쓴다 */
  canExclude: { type: Boolean, default: false },
})

const emit = defineEmits(['vote', 'unvote', 'confirm', 'unconfirm', 'exclude', 'others'])

function pickFor(card) {
  const d = props.decision
  if (!d) return null
  const tally = d.tallies.find((t) => t.stationGroupId === card.candidateAreaId)
  return {
    votes: tally?.count ?? 0,
    voters: tally?.voters ?? [],
    mine: d.myVote === card.candidateAreaId,
    confirmed: d.confirmedId === card.candidateAreaId,
    canVote: d.canVote,
    canConfirm: d.canConfirm,
    busy: d.busy,
  }
}

// 결과가 처음 뜰 때 랑이가 폴짝 뛰며 "찾았어요!" 한 번, 그다음은 조용히 서 있다 (12-19 개편)
const cheering = ref(true)
let cheerTimer
onMounted(() => { cheerTimer = setTimeout(() => { cheering.value = false }, 2600) })
onBeforeUnmount(() => clearTimeout(cheerTimer))

const id = useId()
// 후보 비교만 펼치는 패널. 지도·경로·이동수단 그래프는 결과 맨 위에 항상 보인다 (D-60)
const view = ref(null)
const heading = ref(null)
const mapPanel = ref(null)
const selected = ref(null)
// 카드에서 근처 검색한 결과 (R-44). 가장 최근 검색 하나만 지도에 번호로 보인다
const placeSearch = ref(null)
// 세로 카드 최대 5장을 한 줄에 놓고 좌우로 넘긴다. 앞에 놓인 카드가 위 지도의 후보가 된다
const shown = computed(() => props.cards)
const track = ref(null)
const active = ref(0)
const allWithin = computed(() => props.cards.every((card) => card.travel.allWithinLimits))
const mapCard = computed(() => shown.value.find((card) => card.candidateAreaId === selected.value) ?? shown.value[0])
const shortestMax = computed(() => Math.min(...shown.value.map((card) => card.travel.maxMinutes)))
const lead = computed(() => props.balanced
  ? '첫 두 자리에는 목적 적합도 60%, 평균 이동시간 25%, 이동시간 차이 15%를 반영해요. 이후에는 이동과 상권을 따로 고려해요.'
  : props.commonSummary || '장소마다 모임에 좋은 점을 보고, 각자의 이동도 확인해 보세요.')

const mapPlaces = computed(() => (placeSearch.value?.areaId === mapCard.value?.candidateAreaId ? placeSearch.value : null))
function onPlaces(areaId, search) {
  if (search) {
    placeSearch.value = search
    selected.value = areaId
  } else if (placeSearch.value?.areaId === areaId) {
    placeSearch.value = null
  }
}
watch(() => props.cards.map(c => c.candidateAreaId).join(), () => {
  selected.value = null
  placeSearch.value = null
  active.value = 0
  track.value?.scrollTo({ left: 0 })
})

function cardAt(index) {
  return track.value?.children[index]
}
/** 슬라이드를 넘기면 가장 앞(왼쪽)에 걸린 카드를 지도 후보로 */
let scrollFrame = 0
function onTrackScroll() {
  cancelAnimationFrame(scrollFrame)
  scrollFrame = requestAnimationFrame(() => {
    const el = track.value
    if (!el) return
    const left = el.scrollLeft
    let best = 0
    for (let i = 0; i < el.children.length; i++) {
      if (Math.abs(el.children[i].offsetLeft - left) < Math.abs(el.children[best].offsetLeft - left)) best = i
    }
    // 끝까지 넘기면 마지막 카드
    if (left + el.clientWidth >= el.scrollWidth - 4) best = el.children.length - 1
    if (best !== active.value) {
      active.value = best
      const id = shown.value[best]?.candidateAreaId
      if (id && id !== mapCard.value?.candidateAreaId) {
        selected.value = id
        placeSearch.value = null
      }
    }
  })
}
onBeforeUnmount(() => cancelAnimationFrame(scrollFrame))
function goTo(index) {
  const i = Math.max(0, Math.min(shown.value.length - 1, index))
  const el = cardAt(i)
  if (!el || !track.value) return
  track.value.scrollTo({ left: el.offsetLeft, behavior: 'smooth' })
}
// 지도 위 후보 버튼으로 바꾸면 그 카드로 넘긴다
watch(selected, (id) => {
  const i = shown.value.findIndex((card) => card.candidateAreaId === id)
  if (i >= 0 && i !== active.value) {
    active.value = i
    goTo(i)
  }
})
const sections = [
  { key: 'benefit', label: '이곳을 선택하면' },
  { key: 'evidence', label: '추천 근거' },
  { key: 'caveat', label: '고려할 점' },
  { key: 'travel', label: '각자 이동시간' },
]

function metricEvidence(card) {
  const metric = card.metrics.find((item) => item.status !== 'MISSING' && item.rawValue != null)
  return metric ? `${metric.label} ${metric.rawValue}${metric.unit}` : '확인된 목적 지표가 없어요.'
}

function caveats(card) {
  const notes = []
  if (!card.travel.allWithinLimits) {
    const names = card.travel.blockedBy
    notes.push(names?.length ? `${names.join(', ')}의 이동 조건을 넘어요.` : '일부 참여자의 이동 조건을 넘어요.')
  }
  if (card.travel.spreadNote) notes.push(card.travel.spreadNote)
  const extra = card.travel.maxMinutes - shortestMax.value
  if (extra > 0) notes.push(`최장 이동시간이 가장 짧은 후보보다 ${extra}분 길어요.`)
  if (card.travel.estimated) notes.push('이동시간은 그래프 추정값이에요.')
  if (!card.arrivalPoint?.walkCourse && !card.visitCandidates.length) notes.push('방문 후보 정보를 확인하지 못했어요.')
  return notes
}

async function openPanel(next) {
  view.value = next
  await nextTick()
  heading.value?.focus()
}

/** 카드의 "경로 보기": 위 지도를 그 후보로 바꾸고 지도로 스크롤 */
async function showRoute(candidateId) {
  selected.value = candidateId
  await nextTick()
  mapPanel.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
</script>

<template>
  <section class="result-guide" :aria-labelledby="id + '-title'">
    <header class="guide-header">
      <div class="found" :class="{ 'found--cheer': cheering }">
        <RdvMascot :mood="cheering ? 'cheer' : 'idle'" :size="cheering ? 84 : 56" />
        <span class="found__bubble">{{ cheering ? '찾았어요!' : `${cards.length}곳 골라 왔어요` }}</span>
      </div>
      <div>
        <p class="guide-purpose">{{ purpose || '모임' }} · 추천 후보 {{ cards.length }}곳</p>
        <h2 :id="id + '-title'">이번 모임, 어디에서 만날까요?</h2>
        <p>{{ lead }}</p>
        <p v-if="allWithin" class="guide-note">모두 각자의 최대 이동시간 안에 있어요.</p>
      </div>
      <div class="guide-actions">
        <!-- 12-21 상윤: "후보 비교(후보별 차이)" 버튼은 뺐다 — 카드마다 같은 내용이 이미 있음 -->
        <BaseButton v-if="canExclude" variant="ghost" @click="emit('others', shown)">다른 후보 보기</BaseButton>
      </div>
    </header>

    <!-- 지도·참여자별 경로·이동수단 비율 그래프: 결과 맨 위에 항상 (D-60) -->
    <section v-if="mapCard?.arrivalPoint" ref="mapPanel" class="guide-panel map-panel" :aria-labelledby="id + '-map'">
      <h3 :id="id + '-map'" class="visually-hidden">모두의 이동 경로</h3>
      <CandidateRouteMap :card="mapCard" :cards="shown.filter((card) => card.arrivalPoint)"
        :origins="origins" :shared-meeting="sharedMeeting" :viewer-nickname="viewerNickname" :places="mapPlaces"
        :purpose-code="purposeCode" @select="selected = $event">
        <!-- 12-21 상윤: 후보 카드 슬라이더(천익)를 지도 바로 아래에 — 넘기면 지도도 그 후보로 바뀐다 -->
        <template #below-map>
          <header class="cards-head">
            <div>
              <h3 :id="id + '-cards'">장소별 특징</h3>
              <p>좌우로 넘겨 {{ shown.length }}곳을 모두 볼 수 있어요. 앞에 놓인 후보의 경로가 위 지도에 보여요.</p>
            </div>
            <div v-if="shown.length > 1" class="slide-nav">
              <button type="button" class="slide-nav__arrow" aria-label="이전 후보" :disabled="active === 0" @click="goTo(active - 1)">‹</button>
              <span class="slide-nav__count" aria-live="polite">{{ active + 1 }} / {{ shown.length }}</span>
              <button type="button" class="slide-nav__arrow" aria-label="다음 후보" :disabled="active >= shown.length - 1" @click="goTo(active + 1)">›</button>
            </div>
          </header>
          <FirstTip v-if="decision?.canVote" tip="vote" mood="cheer">마음에 드는 곳에 "여기 좋아요"를 눌러 투표해요. 방장이 한 곳으로 확정하면 약속 카드가 생겨요.</FirstTip>
          <div ref="track" class="guide-cards" role="region" :aria-labelledby="id + '-cards'" tabindex="0" @scroll.passive="onTrackScroll">
            <ResultCard v-for="card in shown" :key="card.candidateAreaId" :card="card" :data-as-of="dataAsOf" :purpose="purpose"
              :reason="balanced ? balancedReason(card) : ''" :pick="pickFor(card)" :can-exclude="canExclude" @exclude="emit('exclude', card)"
              @places="onPlaces(card.candidateAreaId, $event)" @route="showRoute(card.candidateAreaId)"
              @vote="emit('vote', card.candidateAreaId)" @unvote="emit('unvote')"
              @confirm="emit('confirm', card.candidateAreaId)" @unconfirm="emit('unconfirm')" />
          </div>
        </template>
      </CandidateRouteMap>
    </section>

    <section v-if="view === 'compare'" class="guide-panel" :aria-labelledby="id + '-panel'">
      <h3 :id="id + '-panel'" ref="heading" tabindex="-1">후보별 차이</h3>
      <template v-if="view === 'compare'">
        <section v-for="section in sections" :key="section.key" class="comparison-group">
          <h4>{{ section.label }}</h4>
          <ul class="comparison-items">
            <li v-for="card in shown" :key="card.candidateAreaId">
              <h5>{{ card.displayName }}</h5>
              <template v-if="card.arrivalPoint?.walkCourse && section.key === 'benefit'">
                <p>{{ card.arrivalPoint.walkCourse.meetingPoint }}에서 만나기</p>
              </template>
              <template v-else-if="card.arrivalPoint?.walkCourse && section.key === 'evidence'">
                <p v-if="card.arrivalPoint.walkCourse.minutes">산책 약 {{ card.arrivalPoint.walkCourse.minutes }}분</p>
                <p v-else>산책 소요시간 미확인</p>
              </template>
              <template v-else-if="section.key === 'benefit'">
                <p v-for="item in card.selectionBenefits" :key="item.code">{{ item.text }}</p>
                <p v-if="!card.selectionBenefits.length">다른 후보와 구분되는 장점이 확인되지 않았어요.</p>
              </template>
              <template v-else-if="section.key === 'evidence'">
                <p v-for="item in card.selectionBenefits" :key="item.code">{{ item.detail }}</p>
                <p v-if="!card.selectionBenefits.length">{{ metricEvidence(card) }}</p>
              </template>
              <template v-else-if="section.key === 'caveat'">
                <p v-for="note in caveats(card)" :key="note">{{ note }}</p>
                <p v-if="!caveats(card).length">모두 설정한 이동 조건 안에 있어요.</p>
              </template>
              <dl v-else class="comparison-times">
                <div v-for="participant in card.participants" :key="participant.nickname">
                  <dt>{{ participant.nickname }}</dt>
                  <dd>{{ card.travel.estimated ? '약 ' : '' }}{{ participant.durationMinutes }}분 · 환승 {{ participant.transferCount }}회</dd>
                </div>
              </dl>
            </li>
          </ul>
        </section>
      </template>
    </section>

    <!-- 지도에 표시할 좌표가 없을 때만: 슬라이더 없이 카드 목록 -->
    <div v-if="!mapCard?.arrivalPoint" class="guide-cards guide-cards--plain">
      <ResultCard v-for="card in shown" :key="card.candidateAreaId" :card="card" :data-as-of="dataAsOf" :purpose="purpose"
        :reason="balanced ? balancedReason(card) : ''" :pick="pickFor(card)" :can-exclude="canExclude" @exclude="emit('exclude', card)"
        @places="onPlaces(card.candidateAreaId, $event)"
        @vote="emit('vote', card.candidateAreaId)" @unvote="emit('unvote')"
        @confirm="emit('confirm', card.candidateAreaId)" @unconfirm="emit('unconfirm')" />
    </div>
  </section>
</template>

<style scoped>
.result-guide { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--space-4); }
.guide-header {
  display: flex; align-items: end; justify-content: space-between; flex-wrap: wrap;
  gap: 16px; padding: clamp(18px, 3vw, 28px);
  border: 1px solid var(--color-border); border-radius: var(--radius-lg);
  background: var(--color-surface);
}
.found { flex-basis: 100%; display: flex; align-items: flex-end; gap: 10px; min-height: 64px; }
.found__bubble { margin-bottom: 14px; padding: 7px 14px; border-radius: 16px 16px 16px 4px; background: var(--color-fill); font-size: 14px; font-weight: 700; }
.found--cheer .found__bubble { background: var(--color-accent); color: var(--color-on-accent); animation: bubble .45s .2s both cubic-bezier(.3,1.6,.5,1); }
@keyframes bubble { from { transform: scale(.3); opacity: 0; } to { transform: none; opacity: 1; } }
.guide-header h2 { margin: 3px 0 8px; font: 800 clamp(24px, 4vw, 38px)/1.2 var(--font-heading); letter-spacing: var(--tracking-heading); }
.guide-header p { margin: 0; color: var(--color-text-muted); }
.guide-header .guide-purpose { color: var(--color-accent-text); font-size: var(--font-sm); font-weight: 800; }
.guide-header .guide-note { margin-top: 4px; font-size: var(--font-sm); }
.map-panel { scroll-margin-top: 16px; padding: 0 !important; border: 0 !important; background: none !important; }
.cards-head { margin-top: var(--space-2); display: flex; align-items: end; justify-content: space-between; gap: 12px; }
.cards-head h3 { margin: 0; font: 700 23px/1.3 var(--font-heading); }
.cards-head p { margin: 4px 0 0; color: var(--color-text-muted); font-size: var(--font-sm); }
.guide-actions { display: flex; gap: 8px; flex-wrap: wrap; }
.guide-actions :deep(button) { min-height: 44px; }
.guide-actions :deep([aria-pressed='true']) { color: var(--color-on-accent); background: var(--color-accent); border-color: var(--color-accent); }
.guide-cards {
  /* position: relative — 카드 안 절대 위치 요소(사진 · 효과)도 이 틀 안에서 잘리게 (없으면 페이지가 옆으로 늘어남) */
  position: relative; display: flex; gap: 12px; align-items: start; overflow-x: auto; overscroll-behavior-x: contain;
  min-width: 0; max-width: 100%;
  scroll-snap-type: x mandatory; scroll-behavior: smooth; padding-bottom: 6px; scrollbar-width: thin;
}
/* 세로 카드 그대로, 웹은 약 3장 + 다음 카드가 살짝, 폰은 한 장 + 다음 카드가 살짝 */
.guide-cards--plain { flex-wrap: wrap; }
.guide-cards > * { flex: 0 0 min(340px, 86%); scroll-snap-align: start; }
.guide-cards:focus-visible { outline: 2px solid var(--color-accent); outline-offset: 4px; }
.slide-nav { flex: none; display: flex; align-items: center; gap: 6px; }
.slide-nav__arrow {
  width: 40px; height: 40px; border-radius: 50%; border: 1px solid var(--color-border);
  background: var(--color-surface); color: var(--color-text); font-size: 22px; line-height: 1; cursor: pointer;
}
.slide-nav__arrow:disabled { opacity: .35; cursor: default; }
.slide-nav__count { min-width: 44px; text-align: center; font-size: var(--font-sm); font-weight: 700; color: var(--color-text-muted); }
@media (prefers-reduced-motion: reduce) { .guide-cards { scroll-behavior: auto; } }
.guide-panel { background: var(--color-surface); border: 1px solid var(--color-border); padding: clamp(12px, 2.5vw, 20px); border-radius: var(--radius-lg); }
.guide-panel > h3 { margin: 0 0 12px; font: 700 23px/1.3 var(--font-heading); scroll-margin-top: 16px; }
.comparison-group + .comparison-group { margin-top: 14px; }
.comparison-group h4 { margin: 0 0 6px; color: var(--color-accent-text); }
.comparison-items {
  list-style: none; margin: 0; padding: 0; display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 190px), 1fr)); gap: 8px;
}
.comparison-items > li { min-width: 0; padding: 9px 10px; background: var(--color-bg); border-radius: var(--radius-sm); }
.comparison-items h5 { margin: 0; font-size: var(--font-sm); }
.comparison-items p { margin: 4px 0 0; color: var(--color-text-muted); font-size: var(--font-sm); }
.comparison-times { margin: 4px 0 0; font-size: var(--font-sm); }
.comparison-times dd { margin: 0; color: var(--color-text-muted); }
.comparison-times > div + div { margin-top: 4px; }
@media (max-width: 600px) {
  .comparison-items { grid-template-columns: 1fr; }
  .comparison-items > li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 2.3fr); gap: 2px 8px; }
  .comparison-items > li > :not(h5) { grid-column: 2; }
  .comparison-items p, .comparison-times { margin-top: 0; }
}
</style>
