<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import BasePanel from '@/components/base/BasePanel.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'

/**
 * 추천 진행 화면 (명세서 14장 "진행률 표시").
 * 단계: 대기 → 후보 역 고르기(지하철 그래프 추정) → 실제 경로 확인(n/전체) → 가게·이점 정리 → 끝.
 * items: [{ label, status, stage, routesDone, routesTotal }] — 비교 모드는 스토어에서 하나로 합쳐 온다 (블라인드 유지)
 */
const props = defineProps({
  items: { type: Array, required: true },
  startedAt: { type: Number, default: null },
})

const STEPS = [
  { stage: 'ESTIMATING', label: '후보 역 고르기', hint: '각자 갈 수 있는 범위 안의 역을 지하철 노선으로 추려요' },
  { stage: 'ROUTING', label: '실제 경로 확인', hint: '후보 역마다 참여자별 대중교통 경로를 조회해요' },
  { stage: 'PLACES', label: '가게·장점 정리', hint: '가볼 만한 가게를 찾고 "이곳을 선택하면" 문구를 만들어요' },
]
const ORDER = ['QUEUED', 'ESTIMATING', 'ROUTING', 'PLACES', 'DONE']

const now = ref(Date.now())
let timer
onMounted(() => (timer = setInterval(() => (now.value = Date.now()), 1000)))
onBeforeUnmount(() => clearInterval(timer))

const elapsed = computed(() => (props.startedAt ? Math.max(0, Math.floor((now.value - props.startedAt) / 1000)) : 0))

function stepState(item, step) {
  const at = ORDER.indexOf(item.stage ?? 'QUEUED')
  const mine = ORDER.indexOf(step.stage)
  return at > mine ? 'done' : at === mine ? 'current' : 'todo'
}

/** 대략적인 진행률 (%): 추정 10, 경로 확인 10→85 (조회 수 비율), 정리 85→100 */
function percent(item) {
  switch (item.stage) {
    case 'ESTIMATING':
      return 5
    case 'ROUTING':
      return 10 + (item.routesTotal ? (75 * (item.routesDone ?? 0)) / item.routesTotal : 0)
    case 'PLACES':
      return 90
    case 'DONE':
      return 100
    default:
      return 0
  }
}

/** 랑이 말풍선: 지금 단계를 쉬운 말로 (12-19 개편) */
const say = computed(() => {
  const stage = props.items[0]?.stage
  if (stage === 'ROUTING') return '친구들 경로를 하나씩 타 보는 중…'
  if (stage === 'PLACES') return '갈 만한 가게를 고르는 중…'
  if (stage === 'DONE') return '찾았어요!'
  return '지하철 노선 따라 가운데를 찾는 중…'
})

function statusText(item) {
  if (item.stage === 'ROUTING' && item.routesTotal) return `경로 ${item.routesDone ?? 0}/${item.routesTotal}`
  if (item.stage === 'DONE') return '끝'
  if (!item.stage || item.stage === 'QUEUED') return '대기 중'
  return STEPS.find((s) => s.stage === item.stage)?.label ?? ''
}
</script>

<template>
  <BasePanel class="progress" aria-live="polite">
    <div class="hunt">
      <RdvMascot mood="search" :size="88" />
      <div class="hunt__bubble">
        <strong>{{ say }}</strong>
        <span class="muted elapsed">{{ elapsed }}초 지남 · 보통 10~30초 걸려요</span>
      </div>
    </div>

    <div class="jobs" :class="{ 'jobs--two': items.length > 1 }">
      <section v-for="(item, i) in items" :key="i" class="job" :aria-label="item.label + ' 진행'">
        <div class="job__head">
          <strong>{{ item.label }}</strong>
          <span class="muted">{{ statusText(item) }}</span>
        </div>
        <div
          class="bar"
          role="progressbar"
          :aria-label="item.label + ' 진행률'"
          aria-valuemin="0"
          aria-valuemax="100"
          :aria-valuenow="Math.round(percent(item))"
          :aria-valuetext="statusText(item)"
        >
          <span class="bar__fill" :style="{ width: percent(item) + '%' }"></span>
        </div>
        <ol class="steps">
          <li v-for="step in STEPS" :key="step.stage" class="step" :data-state="stepState(item, step)">
            <span class="step__mark" aria-hidden="true"></span>
            <span class="step__text">
              <span class="step__label">
                {{ step.label }}
                <template v-if="step.stage === 'ROUTING' && item.routesTotal"> · {{ item.routesDone ?? 0 }}/{{ item.routesTotal }}</template>
                <span class="visually-hidden">
                  ({{ stepState(item, step) === 'done' ? '완료' : stepState(item, step) === 'current' ? '진행 중' : '대기' }})
                </span>
              </span>
              <span v-if="stepState(item, step) === 'current'" class="step__hint">{{ step.hint }}</span>
            </span>
          </li>
        </ol>
      </section>
    </div>
  </BasePanel>
</template>

<style scoped>
.hunt { display: flex; align-items: center; gap: 14px; }
.hunt__bubble { position: relative; display: grid; gap: 2px; padding: 12px 16px; border-radius: 18px; background: var(--color-fill); }
.hunt__bubble::before { content: ''; position: absolute; left: -7px; top: 50%; width: 14px; height: 14px; background: inherit; transform: translateY(-50%) rotate(45deg); border-radius: 3px; }
.hunt__bubble strong { position: relative; font-size: 16px; }
.elapsed {
  position: relative;
  font-size: var(--font-sm);
}
.jobs {
  display: grid;
  gap: var(--space-4);
}
.jobs--two {
  grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr));
}
.job {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  min-width: 0;
}
.job__head {
  display: flex;
  justify-content: space-between;
  gap: var(--space-2);
  font-size: 14px;
}
.bar {
  height: 8px;
  border-radius: 999px;
  background: var(--color-neutral-bg);
  overflow: hidden;
}
.bar__fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--color-accent);
  transition: width 0.6s ease;
}
.steps {
  list-style: none;
  margin: var(--space-1) 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}
.step {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  font-size: 14px;
}
.step__mark {
  flex: none;
  width: 16px;
  height: 16px;
  margin-top: 3px;
  border-radius: 50%;
  border: 2px solid var(--color-border);
  box-sizing: border-box;
}
.step[data-state='done'] .step__mark {
  border-color: var(--color-accent);
  background: var(--color-accent);
  box-shadow: inset 0 0 0 3px var(--color-surface);
}
.step[data-state='current'] .step__mark {
  border-color: var(--color-accent);
  border-top-color: transparent;
  animation: spin 0.9s linear infinite;
}
.step[data-state='todo'] {
  color: var(--color-text-muted);
}
.step__text {
  display: flex;
  flex-direction: column;
}
.step[data-state='current'] .step__label {
  font-weight: 600;
}
.step__hint {
  font-size: var(--font-xs);
  color: var(--color-text-muted);
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
@media (prefers-reduced-motion: reduce) {
  .step[data-state='current'] .step__mark {
    animation: none;
    border-top-color: var(--color-accent);
  }
  .bar__fill {
    transition: none;
  }
}
</style>
