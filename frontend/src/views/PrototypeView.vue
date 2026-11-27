<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { usePrototypeStore, MAX_PARTICIPANTS } from '@/stores/prototype'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'
import OriginInput from '@/components/prototype/OriginInput.vue'
import PurposePicker from '@/components/prototype/PurposePicker.vue'
import RecommendationResults from '@/components/prototype/RecommendationResults.vue'
import ComparisonEvaluation from '@/components/prototype/ComparisonEvaluation.vue'
import RecommendationProgress from '@/components/prototype/RecommendationProgress.vue'

/**
 * 1단계 선택 가능성 프로토타입 (명세서 v2.5 3.5, 21.2).
 * 모임 목적과 참여자(이름·출발지·최대 이동시간)를 받아 후보 최대 3곳을 카드로 보여 준다.
 */
const store = usePrototypeStore()
const triedSubmit = ref(false)
const resultsEl = ref(null)
const selectedGroup = ref(0)
const revealComparison = ref(false)

onMounted(() => store.loadOptions())

const LIMIT_OPTIONS = [30, 40, 45, 50, 60, 75, 90, 120].map((m) => ({ value: m, label: `${m}분` }))
const TRANSFER_OPTIONS = [
  { value: null, label: '상관없음' },
  { value: 0, label: '없이' },
  { value: 1, label: '1회까지' },
  { value: 2, label: '2회까지' },
]
const WALK_OPTIONS = [
  { value: null, label: '상관없음' },
  { value: 10, label: '10분까지' },
  { value: 15, label: '15분까지' },
  { value: 20, label: '20분까지' },
]
const PREFERENCE_OPTIONS = [
  { value: 'OPTIMAL', label: '최적' },
  { value: 'SUBWAY_FIRST', label: '지하철 우선' },
  { value: 'BUS_FIRST', label: '버스 우선' },
  { value: 'MIN_TRANSFER', label: '최소 환승' },
]
const groupOptions = computed(() =>
  store.comparison.map((_, i) => ({
    value: i,
    label: `결과 ${i + 1}` + (revealComparison.value
      ? ` · ${i === store.midpointGroup ? '지도상 중간 역' : '목적에 맞는 추천'}` : ''),
  })),
)

const showProblems = computed(() => triedSubmit.value && store.problems.length > 0)
const comparisonGroup = computed(() => store.comparison[selectedGroup.value])
const result = computed(() => comparisonGroup.value?.value ?? store.result)
const error = computed(() => comparisonGroup.value?.reason ?? store.error)
const cards = computed(() => result.value?.recommendations ?? [])
const estimatedWarning = computed(() => result.value?.warnings?.find((w) => w.code === 'TRAVEL_ESTIMATED'))
const otherWarnings = computed(() =>
  (result.value?.warnings ?? []).filter((w) => w.code !== 'TRAVEL_ESTIMATED' && w.code !== 'KEYWORD_PLACE_NOT_FOUND'),
)
// 직접 입력 검색어로 가게를 못 찾은 후보 (D-40): 해석 안내 아래에 보인다
const keywordMisses = computed(() =>
  (result.value?.warnings ?? []).filter((w) => w.code === 'KEYWORD_PLACE_NOT_FOUND'),
)
const purposeLabel = computed(() => {
  const label = store.purposes.find((p) => p.code === (result.value?.subpurposeCode ?? store.purpose))?.label ?? ''
  const theme = result.value?.customPurpose?.themeLabel
  return theme ? `${theme} · ${label}` : label
})
const customPurpose = computed(() => result.value?.customPurpose ?? null)

async function submit(compare = false) {
  triedSubmit.value = true
  if (store.problems.length) return
  selectedGroup.value = 0
  revealComparison.value = false
  const run = store.recommend(compare)
  await nextTick()
  resultsEl.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })   // 진행 화면으로
  await run
  await nextTick()
  resultsEl.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
</script>

<template>
  <PageHeader eyebrow="1단계 프로토타입 · 수도권" title="각자 갈 만한 거리 안에서, 이번 모임에 맞는 곳">
    <p>모임 목적과 참여자별 출발지, 최대 이동시간을 알려 주세요. 모두의 제한을 지키는 곳 중 목적에 맞는 곳을 최대 3곳 골라 드려요.</p>
  </PageHeader>

  <BaseAlert v-if="store.optionsError" tone="error" title="백엔드에 연결하지 못했어요." class="gap-below">
    {{ store.optionsError.message }} ({{ store.optionsError.code }})
    <template #actions>
      <BaseButton variant="link" @click="store.loadOptions()">다시 시도</BaseButton>
    </template>
  </BaseAlert>

  <BasePanel as="form" padding="lg" novalidate @submit.prevent="submit()">
    <fieldset>
      <legend>모임 목적</legend>
      <PurposePicker v-model="store.purpose" :purposes="store.purposes" />
      <FormField
        class="custom-purpose"
        label="직접 입력 (선택)"
        for="custom-purpose"
        hint="입력하면 위 선택보다 먼저 봐요. 글은 목적을 알아내는 데만 쓰고 저장하지 않아요. 사전에 없는 말은 AI가 해석해요."
      >
        <input
          id="custom-purpose"
          v-model="store.customPurposeText"
          type="text"
          maxlength="40"
          autocomplete="off"
          placeholder="예: 삼겹살, 회식, 조용한 와인바, 소개팅"
        />
      </FormField>
    </fieldset>

    <fieldset>
      <legend>참여자 <span class="muted">({{ store.participants.length }}/{{ MAX_PARTICIPANTS }}명)</span></legend>
      <ol class="people">
        <li v-for="(p, i) in store.participants" :key="i" class="person">
          <FormField class="name" label="이름" :for="'name-' + i">
            <input :id="'name-' + i" v-model="p.nickname" type="text" maxlength="20" />
          </FormField>
          <FormField class="origin" label="출발지" :for="'origin-' + i">
            <OriginInput v-model="p.origin" :input-id="'origin-' + i" />
          </FormField>
          <FormField class="limit" label="최대 이동" :for="'limit-' + i">
            <BaseSelect :id="'limit-' + i" v-model="p.maxTravelMinutes" :options="LIMIT_OPTIONS" />
          </FormField>
          <FormField class="transfers" label="환승" :for="'tr-' + i">
            <BaseSelect :id="'tr-' + i" v-model="p.maxTransfers" :options="TRANSFER_OPTIONS" />
          </FormField>
          <FormField class="walking" label="도보" :for="'walk-' + i">
            <BaseSelect :id="'walk-' + i" v-model="p.maxWalkingMinutes" :options="WALK_OPTIONS" />
          </FormField>
          <FormField class="preference" label="선호" :for="'pref-' + i">
            <BaseSelect :id="'pref-' + i" v-model="p.preference" :options="PREFERENCE_OPTIONS" />
          </FormField>
          <BaseButton
            variant="icon"
            class="remove"
            :disabled="!store.canRemove"
            :aria-label="(p.nickname || '참여자') + ' 빼기'"
            @click="store.removeParticipant(i)"
          >
            ×
          </BaseButton>
        </li>
      </ol>
      <BaseButton variant="ghost" :disabled="!store.canAdd" @click="store.addParticipant()">+ 참여자 추가</BaseButton>
      <p class="muted small privacy">
        출발지는 역으로 고르는 걸 권해요. 장소·주소 좌표는 추천 계산에만 쓰고 저장하지 않아요. 다른 사람에게는 "○○역 근처"로만 보여요.
      </p>
    </fieldset>

    <BaseAlert v-if="showProblems" tone="error">
      <ul class="problems">
        <li v-for="m in store.problems" :key="m">{{ m }}</li>
      </ul>
    </BaseAlert>

    <BaseButton type="submit" variant="primary" block :disabled="store.loading || store.optionsLoading">
      {{ store.loading ? '추천을 준비하는 중…' : '추천 받기' }}
    </BaseButton>
    <BaseButton variant="ghost" class="compare" :disabled="store.loading || store.optionsLoading" @click="submit(true)">
      평가용 후보 비교
    </BaseButton>
  </BasePanel>

  <section ref="resultsEl" class="results" aria-live="polite">
    <RecommendationProgress v-if="store.loading && store.progress.length" :items="store.progressView" :started-at="store.startedAt" />
    <ToggleGroup v-if="store.comparison.length" v-model="selectedGroup" label="비교 결과" :options="groupOptions" />

    <BaseAlert v-if="error" tone="error" title="추천을 받지 못했어요.">
      {{ error.message }} <span class="soft">({{ error.code }})</span>
    </BaseAlert>

    <template v-if="result">
      <BaseAlert v-if="estimatedWarning" tone="warning">{{ estimatedWarning.message }}</BaseAlert>
      <p v-if="customPurpose" class="interpretation" role="status">
        <span class="interpretation__tag">{{ customPurpose.source === 'LLM' ? 'AI 해석' : customPurpose.source === 'DICTIONARY' ? '입력 해석' : '해석 못 함' }}</span>
        {{ customPurpose.message }}
        <span v-if="customPurpose.themeLabel && !customPurpose.storeBasis" class="muted">
          ({{ customPurpose.themeLabel }}은 공공 상가 분류로 셀 수 없어 순위에는 반영하지 않았어요.)
        </span>
      </p>
      <ul v-if="customPurpose && keywordMisses.length" class="keyword-misses muted small">
        <li v-for="w in keywordMisses" :key="w.candidateAreaId">{{ w.message }}</li>
      </ul>

      <BaseAlert v-if="result.noCandidateWithinLimits" tone="error" :title="result.noCandidateWithinLimits.message">
        <span v-if="!store.comparison.length" class="soft">최대 이동시간을 바꿀지는 참여자끼리 정해 주세요.</span>
      </BaseAlert>

      <p v-if="store.excluded.length && !store.comparison.length" class="excluded muted small">
        뺀 후보: {{ store.excluded.map((x) => x.name).join(', ') }}
        <BaseButton variant="link" :disabled="store.loading" @click="store.includeAll()">다시 포함해서 추천</BaseButton>
      </p>
      <!-- 평가용 비교(22.9)에서는 "가까운 곳" 보기를 숨긴다: 한쪽(중간 역)에만 없으면 방식이 드러난다 -->
      <RecommendationResults v-if="cards.length" :key="selectedGroup" :cards="cards"
        :nearby-cards="store.comparison.length ? null : result.nearbyRecommendations"
        :purpose="purposeLabel" :data-as-of="result.versions.dataAsOf" :common-summary="result.commonSummary"
        :origins="store.submittedOrigins" :can-exclude="!store.comparison.length && !store.loading"
        @exclude="store.excludeAndRetry($event)" @others="store.showOthers()" />

      <BaseDisclosure v-if="otherWarnings.length" :summary="`확인하지 못한 후보 ${otherWarnings.length}건`">
        <ul class="warnings">
          <li v-for="(w, i) in otherWarnings" :key="i">{{ w.message }}</li>
        </ul>
      </BaseDisclosure>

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
.gap-below {
  margin-bottom: var(--space-4);
}
fieldset {
  border: 0;
  margin: 0;
  padding: 0;
  min-width: 0;
}
legend {
  font-weight: 700;
  margin-bottom: var(--space-2);
  padding: 0;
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
  grid-template-columns: minmax(0, 1fr) minmax(0, 2fr) repeat(4, minmax(0, 0.85fr)) var(--control-height);
  gap: var(--space-2);
  align-items: end;
}
.privacy {
  margin: var(--space-2) 0 0;
}
.custom-purpose {
  margin-top: var(--space-3);
  max-width: 560px;
}
.interpretation {
  margin: 0;
  font-size: var(--font-sm);
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  align-items: baseline;
}
.keyword-misses {
  margin: 0;
  padding-left: 18px;
}
.interpretation__tag {
  font-size: var(--font-xs);
  font-weight: 800;
  color: var(--color-accent-text);
  border: 1px solid currentColor;
  border-radius: 999px;
  padding: 0 var(--space-2);
}
.compare {
  align-self: flex-start;
}
.problems {
  margin: 0;
  padding-left: 18px;
}
.soft {
  opacity: 0.85;
}
.results {
  margin-top: var(--space-6);
  scroll-margin-top: var(--space-4);
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.warnings {
  margin: 0;
  padding-left: 18px;
}
.excluded {
  margin: 0;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}
.footnote {
  margin: var(--space-1) 0 0;
}

/* 중간 폭: 한 줄 배치는 본문이 최대 폭(뷰포트 960px 이상)일 때만 선택 상자(약 107px)에 "지하철 우선"·"상관없음"이
   다 들어간다. 그보다 좁으면 이름·출발지 / 선택 상자 4개 두 줄로 나눈다. */
@media (max-width: 959px) {
  .person {
    grid-template-columns: repeat(4, minmax(0, 1fr)) var(--control-height);
  }
  .person .name {
    grid-column: 1;
    grid-row: 1;
  }
  .person .origin {
    grid-column: 2 / 5;
    grid-row: 1;
  }
  .person .remove {
    grid-column: 5;
    grid-row: 1;
  }
  .person .limit,
  .person .transfers,
  .person .walking,
  .person .preference {
    grid-row: 2;
  }
}

/* 좁은 화면: 선택 상자를 두 칸씩 같은 폭으로 둔다. 세 칸이면 칸당 약 86px 이라
   네이티브 화살표를 빼고 "상관없음"(환승·도보 기본값)이 잘린다. 오른쪽 칸(빼기 버튼 폭)은 이름 줄에서만 쓴다. */
@media (max-width: 720px) {
  .person {
    grid-template-columns: repeat(2, minmax(0, 1fr)) var(--control-height);
    padding-bottom: 10px;
    border-bottom: 1px solid var(--color-border);
  }
  .person .origin {
    grid-column: 1 / -1;
    grid-row: 2;
  }
  .person .name {
    grid-column: 1 / 3;
  }
  .person .remove {
    grid-column: 3;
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
    grid-row: 4;
    grid-column: 1;
  }
  .person .preference {
    grid-row: 4;
    grid-column: 2;
  }
}

/* 아주 좁은 화면(320px 등): 두 칸이면 "지하철 우선"·"최소 환승"이 잘려 도보·선호를 한 줄씩 둔다. */
@media (max-width: 359px) {
  .person .walking {
    grid-column: 1 / 3;
  }
  .person .preference {
    grid-row: 5;
    grid-column: 1 / 3;
  }
}
</style>
