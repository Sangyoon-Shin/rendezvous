<script setup>
import { computed, ref, watch } from 'vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import { fetchDepartures } from '@/api/departureApi'
import { clockText } from '@/utils/departure'

/**
 * 출발 시각 (specs/006-departure-time US1). 12-21 상윤: 귀가 마감 입력 · 표시는 뺐다 (서버 기능은 남아 있음).
 * 원래: 출발 · 귀가 (US1 · US2). 귀가 마감 입력(본인 + 방장이면 방장이 넣은 참여자)과,
 * 지금은 시간 · 장소가 확정되면 사람별 "늦어도 출발"만 보인다. 값은 서버가 볼 때마다 계산한다.
 * 자동 갱신(5초)마다 부르지 않고, 확정 시간 · 장소 · 참여자가 바뀌었거나 15초가 지났을 때만 다시 부른다(경로 조회 비용).
 */
const props = defineProps({
  shareToken: { type: String, required: true },
  meeting: { type: Object, required: true },
  isHost: { type: Boolean, default: false },
  tokens: { type: Object, required: true },
  placeName: { type: String, default: '' },
})

const REFRESH_MS = 15000
const data = ref(null)
const error = ref(null)
const busy = ref(false)
let lastKey = ''
let lastAt = 0

const people = computed(() => props.meeting.participants)
const readToken = computed(() => props.tokens.participantToken || props.tokens.hostToken)
const visible = computed(() => Boolean(props.meeting.schedule?.mode) && (Boolean(props.meeting.myParticipantId) || props.isHost))

async function load(force = false) {
  const key = JSON.stringify([props.meeting.schedule?.confirmedTime, props.placeName,
    people.value.map((p) => [p.id, p.nickname, p.displayLocation, p.hasLocation])])
  if (!force && key === lastKey && Date.now() - lastAt < REFRESH_MS) return
  lastKey = key
  lastAt = Date.now()
  try {
    data.value = await fetchDepartures(props.shareToken, readToken.value)
    error.value = null
  } catch (e) {
    if (e?.status === 403) data.value = null
    else error.value = e
  }
}
watch(() => props.meeting, () => {
  if (visible.value && !busy.value) load()
}, { immediate: true })

const rows = computed(() => data.value?.rows ?? [])
const estimated = computed(() => rows.value.some((r) => r.status === 'OK' && r.estimated))
</script>

<template>
  <BasePanel v-if="visible && (error || data?.ready)" title="늦어도 이때 출발하세요" class="departure">
    <BaseAlert v-if="error" tone="error" :title="error.message" />

    <ul v-if="data?.ready" class="rows">
      <li v-for="r in rows" :key="r.participantId" :class="{ me: r.me, absent: r.attendance === 'NO' }">
        <span class="who">
          <strong>{{ r.nickname }}</strong>
          <BaseBadge v-if="r.me" tone="accent">나</BaseBadge>
          <BaseBadge v-if="r.attendance === 'NO'" tone="neutral">안 돼요</BaseBadge>
        </span>
        <template v-if="r.status === 'OK'">
          <strong class="leave">{{ clockText(r.leaveBy) }}</strong>
          <span class="travel">{{ r.estimated ? '약 ' : '' }}{{ r.travelMinutes }}분 걸려요</span>
        </template>
        <span v-else class="unknown">
          {{ r.status === 'NO_ORIGIN' ? '출발지를 넣으면 알려 드려요' : '이동 시간을 확인하지 못했어요' }}
        </span>
      </li>
    </ul>
    <!-- 추정은 실제보다 짧을 수 있어 늦지 않게 알린다 (D-109) -->
    <p v-if="data?.ready && estimated" class="muted small">'약'은 노선 정보로 계산한 예상 시간이라 실제보다 짧을 수 있어요. 조금 더 일찍 출발해 주세요.</p>
  </BasePanel>
</template>

<style scoped>
.departure {
  display: grid;
  gap: var(--space-3);
}
/* 이름, 출발 시각, 이동 시간을 표처럼 세로로 맞춘다. 가장 중요한 출발 시각을 가장 크게 */
.rows {
  display: grid;
  grid-template-columns: fit-content(42%) minmax(0, 1fr) auto;
  column-gap: 24px;
  list-style: none;
  margin: 0;
  padding: 0;
}
.rows li {
  display: grid;
  grid-column: 1 / -1;
  grid-template-columns: subgrid;
  align-items: center;
  padding: 12px 14px;
}
.rows li + li { border-top: 1px solid var(--color-border); }
.rows li.me { border-radius: var(--radius-sm); background: var(--color-pick-band); }
.rows li.me + li { border-top-color: transparent; }
.rows li.absent { opacity: 0.55; }
.who { display: flex; flex-wrap: wrap; gap: 4px 8px; align-items: center; min-width: 0; font-size: 16px; overflow-wrap: anywhere; }
.leave { font-size: 22px; font-weight: 800; line-height: 1.3; letter-spacing: -0.03em; font-variant-numeric: tabular-nums; color: var(--color-accent-text); }
.travel { font-size: 15px; font-weight: 600; white-space: nowrap; }
.unknown { grid-column: 2 / -1; font-size: 15px; font-weight: 600; }
@media (max-width: 600px) {
  /* 폰: 세 칸이면 시각이 세 줄로 꺾인다. 왼쪽에 이름과 이동 시간, 오른쪽에 출발 시각 */
  .rows { grid-template-columns: minmax(0, 1fr) auto; column-gap: 12px; }
  .rows li { padding: 12px 10px; }
  .who { grid-column: 1; }
  .leave { grid-column: 2; grid-row: 1 / span 2; font-size: 20px; white-space: nowrap; }
  .travel { grid-column: 1; grid-row: 2; font-size: 14px; font-weight: 500; }
  .unknown { grid-column: 1 / -1; font-size: 14px; }
}
</style>
