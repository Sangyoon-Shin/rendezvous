<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { usePrototypeStore, MAX_PARTICIPANTS } from '@/stores/prototype'
import OriginInput from '@/components/prototype/OriginInput.vue'
import ResultCard from '@/components/prototype/ResultCard.vue'
import CandidateRouteMap from '@/components/prototype/CandidateRouteMap.vue'
import ComparisonEvaluation from '@/components/prototype/ComparisonEvaluation.vue'

/**
 * 1단계 선택 가능성 프로토타입 (명세서 v2.5 3.5, 21.2).
 * 모임 목적과 참여자(이름·출발지·최대 이동시간)를 받아 후보 최대 3곳을 카드로 보여 준다.
 */
const store = usePrototypeStore()
const triedSubmit = ref(false)
const resultsEl = ref(null)
const selectedGroup = ref(0)
const revealComparison = ref(false)
const selectedCandidate = ref(null)

onMounted(() => store.loadOptions())

const LIMITS = [30, 40, 45, 50, 60, 75, 90, 120]
const PURPOSE_HINT = {
  SOCIAL_GENERAL: '밥·술·카페 두루',
  DINING_MEAL: '식사가 중심',
  DRINKING_GENERAL: '술자리, 2차까지',
  CAFE_TALK: '카페에서 오래 이야기',
}

const showProblems = computed(() => triedSubmit.value && store.problems.length > 0)
const comparisonGroup = computed(() => store.comparison[selectedGroup.value])
const result = computed(() => comparisonGroup.value?.value ?? store.result)
const error = computed(() => comparisonGroup.value?.reason ?? store.error)
const cards = computed(() => result.value?.recommendations ?? [])
const mapCard = computed(() => cards.value.find((card) => card.candidateAreaId === selectedCandidate.value) ?? cards.value[0])
const estimatedWarning = computed(() => result.value?.warnings?.find((w) => w.code === 'TRAVEL_ESTIMATED'))
const otherWarnings = computed(() => (result.value?.warnings ?? []).filter((w) => w.code !== 'TRAVEL_ESTIMATED'))
const purposeLabel = computed(
  () => store.purposes.find((p) => p.code === (result.value?.subpurposeCode ?? store.purpose))?.label ?? '',
)

async function submit(compare = false) {
  triedSubmit.value = true
  if (store.problems.length) return
  selectedGroup.value = 0
  selectedCandidate.value = null
  revealComparison.value = false
  await store.recommend(compare)
  await nextTick()
  resultsEl.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
</script>

<template>
  <section class="intro">
    <p class="eyebrow">1단계 프로토타입 · 서울</p>
    <h1>각자 갈 만한 거리 안에서, 이번 모임에 맞는 곳</h1>
    <p class="muted">모임 목적과 참여자별 출발지, 최대 이동시간을 알려 주세요. 모두의 제한을 지키는 곳 중 목적에 맞는 곳을 최대 3곳 골라 드려요.</p>
  </section>

  <div v-if="store.optionsError" class="banner bad" role="alert">
    <strong>백엔드에 연결하지 못했어요.</strong>
    {{ store.optionsError.message }} ({{ store.optionsError.code }})
    <button type="button" class="link" @click="store.loadOptions()">다시 시도</button>
  </div>

  <form class="panel" novalidate @submit.prevent="submit()">
    <fieldset class="purposes">
      <legend>모임 목적</legend>
      <div class="purpose-grid">
        <label v-for="p in store.purposes" :key="p.code" class="purpose" :data-on="store.purpose === p.code">
          <input v-model="store.purpose" type="radio" name="purpose" :value="p.code" />
          <span class="purpose__label">{{ p.label }}</span>
          <span class="purpose__hint">{{ PURPOSE_HINT[p.code] }}</span>
        </label>
      </div>
    </fieldset>

    <fieldset>
      <legend>참여자 <span class="muted">({{ store.participants.length }}/{{ MAX_PARTICIPANTS }}명)</span></legend>
      <ol class="people">
        <li v-for="(p, i) in store.participants" :key="i" class="person">
          <div class="field name">
            <label :for="'name-' + i">이름</label>
            <input :id="'name-' + i" v-model="p.nickname" type="text" maxlength="20" />
          </div>
          <div class="field origin">
            <label :for="'origin-' + i">출발지</label>
            <OriginInput v-model="p.origin" :input-id="'origin-' + i" />
          </div>
          <div class="field limit">
            <label :for="'limit-' + i">최대 이동</label>
            <select :id="'limit-' + i" v-model.number="p.maxTravelMinutes">
              <option v-for="m in LIMITS" :key="m" :value="m">{{ m }}분</option>
            </select>
          </div>
          <div class="field transfers">
            <label :for="'tr-' + i">환승</label>
            <select :id="'tr-' + i" v-model="p.maxTransfers">
              <option :value="null">상관없음</option>
              <option :value="0">없이</option>
              <option :value="1">1회까지</option>
              <option :value="2">2회까지</option>
            </select>
          </div>
          <div class="field walking">
            <label :for="'walk-' + i">도보</label>
            <select :id="'walk-' + i" v-model="p.maxWalkingMinutes">
              <option :value="null">상관없음</option>
              <option :value="10">10분까지</option>
              <option :value="15">15분까지</option>
              <option :value="20">20분까지</option>
            </select>
          </div>
          <button
            type="button"
            class="remove"
            :disabled="!store.canRemove"
            :aria-label="(p.nickname || '참여자') + ' 빼기'"
            @click="store.removeParticipant(i)"
          >
            ×
          </button>
        </li>
      </ol>
      <button type="button" class="ghost" :disabled="!store.canAdd" @click="store.addParticipant()">+ 참여자 추가</button>
      <p class="muted small privacy">
        출발지는 역으로 고르는 걸 권해요. 장소·주소 좌표는 추천 계산에만 쓰고 저장하지 않아요. 다른 사람에게는 "○○역 근처"로만 보여요.
      </p>
    </fieldset>

    <ul v-if="showProblems" class="problems" role="alert">
      <li v-for="m in store.problems" :key="m">{{ m }}</li>
    </ul>

    <button type="submit" class="primary" :disabled="store.loading || store.optionsLoading">
      {{ store.loading ? '실제 경로를 확인하는 중…' : '추천 받기' }}
    </button>
    <button type="button" class="ghost" :disabled="store.loading || store.optionsLoading" @click="submit(true)">
      평가용 후보 비교
    </button>
    <p v-if="store.loading" class="muted small">후보 역마다 참여자별 대중교통 경로를 조회해요. 10~30초 정도 걸려요.</p>
  </form>

  <section ref="resultsEl" class="results" aria-live="polite">
    <div v-if="store.comparison.length" role="group" aria-label="비교 결과">
      <button
        v-for="(_, i) in store.comparison"
        :key="i"
        type="button"
        class="ghost"
        :aria-pressed="selectedGroup === i"
        @click="selectedGroup = i; selectedCandidate = null"
      >
        결과 {{ i + 1 }}
        <template v-if="revealComparison"> · {{ i === store.midpointGroup ? '지도상 중간 역' : '목적에 맞는 추천' }}</template>
      </button>

    </div>
    <div v-if="error" class="banner bad" role="alert">
      <strong>추천을 받지 못했어요.</strong> {{ error.message }}
      <span class="muted">({{ error.code }})</span>
    </div>

    <template v-if="result">
      <div v-if="estimatedWarning" class="banner warn">{{ estimatedWarning.message }}</div>

      <div v-if="result.noCandidateWithinLimits" class="banner bad">
        <strong>{{ result.noCandidateWithinLimits.message }}</strong>
        <span v-if="!store.comparison.length" class="muted">최대 이동시간을 바꿀지는 참여자끼리 정해 주세요.</span>
      </div>

      <template v-if="cards.length">
        <div class="results__head">
          <h2>{{ purposeLabel }} 모임 후보 {{ cards.length }}곳</h2>
          <p v-if="!store.comparison.length" class="muted">모두 각자의 최대 이동시간 안에 있어요. 목적에 맞는 순서예요.</p>
        </div>
        <p v-if="result.commonSummary" class="summary">{{ result.commonSummary }}</p>
        <CandidateRouteMap
          :key="selectedGroup"
          :card="mapCard"
          :cards="cards"
          :origins="store.submittedOrigins"
          @select="selectedCandidate = $event"
        />
        <div class="cards">
          <ResultCard v-for="c in cards" :key="c.candidateAreaId" :card="c" :data-as-of="result.versions.dataAsOf" />
        </div>
      </template>

      <details v-if="otherWarnings.length" class="warnings">
        <summary>확인하지 못한 후보 {{ otherWarnings.length }}건</summary>
        <ul>
          <li v-for="(w, i) in otherWarnings" :key="i">{{ w.message }}</li>
        </ul>
      </details>

      <p class="muted small footnote">
        경로 조회 {{ result.usage.routeCalls }}회 ({{ result.usage.transitProvider === 'kakao' ? '카카오' : '추정' }}) ·
        정책 {{ result.versions.policyVersion }} · 그래프 {{ result.versions.graphVersion }}
      </p>
    </template>
    <ComparisonEvaluation
      v-if="store.comparison.length && store.evaluationContext"
      :groups="store.comparison"
      :active-index="selectedGroup"
      :midpoint-index="store.midpointGroup"
      :context="store.evaluationContext"
      @reveal="revealComparison = true"
    />
  </section>
</template>

<style scoped>
.intro {
  margin-bottom: 20px;
}
.eyebrow {
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-accent-text);
}
.intro h1 {
  font-size: clamp(22px, 4.2vw, 30px);
  line-height: 1.3;
  margin: 0 0 8px;
  text-wrap: balance;
}
.intro p {
  margin: 0;
  max-width: 62ch;
}
.panel {
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-surface);
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}
fieldset {
  border: 0;
  margin: 0;
  padding: 0;
  min-width: 0;
}
legend {
  font-weight: 700;
  margin-bottom: 8px;
  padding: 0;
}
.purpose-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}
.purpose {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  padding: 10px 12px;
  cursor: pointer;
}
.purpose input {
  position: absolute;
  opacity: 0;
  pointer-events: none;
}
.purpose[data-on='true'] {
  border-color: var(--color-accent);
  background: var(--color-accent-bg);
}
.purpose:has(input:focus-visible) {
  outline: 2px solid var(--color-accent);
  outline-offset: 2px;
}
.purpose__label {
  font-weight: 700;
}
.purpose__hint {
  font-size: 12px;
  color: var(--color-text-muted);
}
.people {
  margin: 0 0 10px;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.person {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 2.2fr) repeat(3, minmax(0, 0.9fr)) 36px;
  gap: 8px;
  align-items: end;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.field label {
  font-size: 12px;
  color: var(--color-text-muted);
}
.privacy {
  margin: 8px 0 0;
}
.remove {
  height: 38px;
  font-size: 18px;
  line-height: 1;
  padding: 0;
}
.ghost {
  align-self: flex-start;
}
.primary {
  background: var(--color-accent);
  color: var(--color-on-accent);
  border-color: var(--color-accent);
  font-weight: 700;
  font-size: 16px;
  padding: 12px;
  border-radius: 10px;
}
.problems {
  margin: 0;
  padding: 10px 14px 10px 30px;
  border-radius: 10px;
  background: var(--color-bad-bg);
  color: var(--color-bad);
  font-size: 14px;
}
.results {
  margin-top: 28px;
  scroll-margin-top: 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.results__head h2 {
  margin: 0;
  font-size: 20px;
}
.results__head p {
  margin: 2px 0 0;
  font-size: 14px;
}
.summary {
  margin: 0;
  padding: 12px 14px;
  border-radius: 10px;
  background: var(--color-neutral-bg);
}
.cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
  gap: 14px;
  align-items: start;
}
.banner {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px 14px;
  border-radius: 10px;
}
.banner.bad {
  background: var(--color-bad-bg);
  color: var(--color-bad);
}
.banner.bad .muted {
  color: inherit;
  opacity: 0.85;
}
.banner.warn {
  background: var(--color-warn-bg);
  color: var(--color-warn);
}
.warnings summary {
  cursor: pointer;
  font-size: 13px;
  color: var(--color-text-muted);
}
.warnings ul {
  margin: 6px 0 0;
  font-size: 13px;
}
.link {
  align-self: flex-start;
  border: 0;
  background: none;
  padding: 0;
  color: inherit;
  text-decoration: underline;
}
.muted {
  color: var(--color-text-muted);
}
.small {
  font-size: 12px;
  margin: 0;
}
.footnote {
  margin-top: 4px;
}

@media (max-width: 720px) {
  .purpose-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .person {
    grid-template-columns: repeat(3, minmax(0, 1fr)) 36px;
    padding-bottom: 10px;
    border-bottom: 1px solid var(--color-border);
  }
  .person .origin {
    grid-column: 1 / -1;
    grid-row: 2;
  }
  .person .name {
    grid-column: 1 / 4;
  }
  .person .remove {
    grid-column: 4;
    grid-row: 1;
  }
  .person .limit {
    grid-row: 3;
    grid-column: 1;
  }
  .person .transfers {
    grid-row: 3;
    grid-column: 2;
  }
  .person .walking {
    grid-row: 3;
    grid-column: 3 / -1;
  }
}
</style>
