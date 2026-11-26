<script setup>
import { computed, nextTick, ref, useId, watch } from 'vue'
import BaseButton from '@/components/base/BaseButton.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'
import CandidateRouteMap from './CandidateRouteMap.vue'
import ResultCard from './ResultCard.vue'

/**
 * 추천 결과 안내. 두 보기를 버튼으로 바꾼다 (D-38):
 * - 큰 번화가: 목적 적합도 우선 3곳 (cards)
 * - 가까운 곳: 가장 오래 걸리는 사람의 시간이 짧은 순 3곳 (nearbyCards, 비교 버전에는 없음)
 * 지도·경로는 결과가 나오면 바로 보인다 (따로 여는 버튼 없음). 후보는 지도 위 이름 버튼으로 바꾼다.
 */
const props = defineProps({
  cards: { type: Array, required: true },
  nearbyCards: { type: Array, default: null },
  purpose: { type: String, default: '' },
  dataAsOf: { type: String, default: '' },
  origins: { type: Object, default: () => ({}) },
  sharedMeeting: { type: Boolean, default: false },
  viewerNickname: { type: String, default: null },
  commonSummary: { type: String, default: '' },
})

const MODES = [
  { value: 'busy', label: '큰 번화가 위주' },
  { value: 'nearby', label: '가까운 곳 위주' },
]
const id = useId()
const mode = ref('busy')
const view = ref(null)
const heading = ref(null)
const selected = ref(null)
const mapSection = ref(null)
// 카드에서 근처 검색한 결과 (R-44). 가장 최근 검색 하나만 지도에 번호로 보인다
const placeSearch = ref(null)
const hasNearby = computed(() => Boolean(props.nearbyCards?.length))
const shown = computed(() => (mode.value === 'nearby' && hasNearby.value ? props.nearbyCards : props.cards))
const mapCard = computed(() => shown.value.find((card) => card.candidateAreaId === selected.value) ?? shown.value[0])
const shortestMax = computed(() => Math.min(...shown.value.map((card) => card.travel.maxMinutes)))
const lead = computed(() => mode.value === 'nearby' && hasNearby.value
  ? '가장 오래 걸리는 사람의 이동시간이 짧은 순이에요. 가게가 거의 없는 곳은 뺐어요.'
  : props.commonSummary || '장소마다 모임에 좋은 점을 보고, 각자의 이동도 확인해 보세요.')

watch(mode, () => {
  selected.value = null
  placeSearch.value = null
})
const mapPlaces = computed(() => (placeSearch.value?.areaId === mapCard.value?.candidateAreaId ? placeSearch.value : null))
function onPlaces(areaId, search) {
  if (search) {
    placeSearch.value = search
    selected.value = areaId
  } else if (placeSearch.value?.areaId === areaId) {
    placeSearch.value = null
  }
}
function showMap(areaId) {
  selected.value = areaId
  mapSection.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
watch(() => props.cards, () => { mode.value = 'busy' })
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
  if (!card.visitCandidates.length) notes.push('방문 후보 정보를 확인하지 못했어요.')
  return notes
}

async function openPanel(next, candidateId) {
  if (candidateId) selected.value = candidateId
  view.value = next
  await nextTick()
  heading.value?.focus()
}
</script>

<template>
  <section class="result-guide" :aria-labelledby="id + '-title'">
    <header class="guide-header">
      <div>
        <p class="guide-purpose">{{ purpose || '모임' }} · 추천 후보 {{ shown.length }}곳</p>
        <h2 :id="id + '-title'">이번 모임, 어디에서 만날까요?</h2>
        <p>{{ lead }}</p>
        <ToggleGroup v-if="hasNearby" v-model="mode" class="mode-toggle" label="추천 기준" :options="MODES" />
      </div>
      <div class="guide-actions">
        <BaseButton v-if="shown.length > 1" :pressed="view === 'compare'"
          @click="openPanel(view === 'compare' ? null : 'compare')">후보 비교</BaseButton>
      </div>
    </header>

    <section v-if="view" class="guide-panel" :aria-labelledby="id + '-panel'">
      <h3 :id="id + '-panel'" ref="heading" tabindex="-1">후보별 차이</h3>
      <template v-if="view === 'compare'">
        <section v-for="section in sections" :key="section.key" class="comparison-group">
          <h4>{{ section.label }}</h4>
          <ul class="comparison-items" :style="{ '--candidate-count': shown.length }">
            <li v-for="card in shown" :key="card.candidateAreaId">
              <h5>{{ card.displayName }}</h5>
              <template v-if="section.key === 'benefit'">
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

    <section v-if="mapCard?.arrivalPoint" ref="mapSection" class="guide-panel map-section" aria-label="지도에서 이동 경로 보기">
      <CandidateRouteMap :card="mapCard" :cards="shown.filter((card) => card.arrivalPoint)"
        :origins="origins" :shared-meeting="sharedMeeting" :viewer-nickname="viewerNickname" :places="mapPlaces"
        @select="selected = $event" />
    </section>

    <div class="guide-cards">
      <ResultCard v-for="card in shown" :key="mode + card.candidateAreaId" :card="card" :data-as-of="dataAsOf"
        @places="onPlaces(card.candidateAreaId, $event)" @show-map="showMap(card.candidateAreaId)" />
    </div>
  </section>
</template>

<style scoped>
.result-guide { display: grid; gap: var(--space-4); }
.guide-header {
  display: flex; align-items: end; justify-content: space-between; flex-wrap: wrap;
  gap: 16px; padding: clamp(18px, 3vw, 28px);
  border: 1px solid var(--color-border); border-radius: var(--radius-lg);
  background: var(--color-accent-bg);
}
.guide-header h2 { margin: 3px 0 8px; font: 700 clamp(24px, 4vw, 38px)/1.2 var(--font-editorial); letter-spacing: -.06em; }
.guide-header p { margin: 0; color: var(--color-text-muted); }
.guide-header .guide-purpose { color: var(--color-accent-text); font-size: var(--font-sm); font-weight: 800; }
.guide-actions { display: flex; gap: 8px; flex-wrap: wrap; }
.mode-toggle { margin-top: 12px; }
.guide-actions :deep(button) { min-height: 44px; }
.guide-actions :deep([aria-pressed='true']) { color: var(--color-on-accent); background: var(--color-accent); border-color: var(--color-accent); }
.guide-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 255px), 1fr)); gap: 12px; align-items: start; }
.guide-panel { background: var(--color-surface); border: 1px solid var(--color-border); padding: clamp(12px, 2.5vw, 20px); border-radius: var(--radius-lg); }
.map-section { scroll-margin-top: 12px; }
.guide-panel > h3 { margin: 0 0 12px; font: 700 23px/1.3 var(--font-editorial); scroll-margin-top: 16px; }
.comparison-group + .comparison-group { margin-top: 14px; }
.comparison-group h4 { margin: 0 0 6px; color: var(--color-accent-text); }
.comparison-items {
  list-style: none; margin: 0; padding: 0; display: grid;
  grid-template-columns: repeat(var(--candidate-count), minmax(0, 1fr)); gap: 8px;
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
