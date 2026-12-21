<script setup>
import { computed, ref, watch } from 'vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import { fetchDepartures } from '@/api/departureApi'
import { clockLabel } from '@/utils/departure'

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
// "더 하고 싶은 말"로 귀가 마감이 바뀌면 모임 화면이 다시 읽게 한다 (W-7.2)
defineExpose({ reload: () => visible.value && load(true) })

const rows = computed(() => data.value?.rows ?? [])
const estimated = computed(() => rows.value.some((r) => r.estimated))
</script>

<template>
  <BasePanel v-if="visible" title="출발 시각" class="departure">
    <BaseAlert v-if="error" tone="error" :title="error.message" />

    <template v-if="data">
      <p v-if="data.reason === 'NO_TIME'" class="muted">시간이 정해지면 출발 시각을 알려 드려요.</p>
      <p v-else-if="data.reason === 'NO_PLACE'" class="muted">장소가 정해지면 출발 시각을 알려 드려요.</p>
      <template v-else-if="data.ready">
        <ul class="rows">
          <li v-for="r in rows" :key="r.participantId" :class="{ absent: r.attendance === 'NO' }">
            <span class="who">
              <strong>{{ r.nickname }}</strong>
              <BaseBadge v-if="r.me" tone="accent">나</BaseBadge>
              <BaseBadge v-if="r.attendance === 'NO'" tone="neutral">안 돼요</BaseBadge>
            </span>
            <template v-if="r.status === 'OK'">
              <span class="leave">늦어도 <strong>{{ clockLabel(r.leaveBy) }}</strong> 출발
                <span class="muted">· {{ r.estimated ? '약 ' : '' }}{{ r.travelMinutes }}분</span></span>
            </template>
            <span v-else class="muted">
              {{ r.status === 'NO_ORIGIN' ? '출발지를 넣으면 알려 드려요' : '이동 시간을 확인하지 못했어요' }}
            </span>
          </li>
        </ul>
      </template>
    </template>
  </BasePanel>
</template>

<style scoped>
.departure {
  display: grid;
  gap: var(--space-3);
}
.home-by {
  display: grid;
  gap: var(--space-1);
  max-width: 420px;
}
.home-by label {
  font-weight: 700;
  font-size: var(--font-sm);
}
.rows {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: var(--space-2);
}
.rows li {
  display: grid;
  gap: 2px;
  padding: var(--space-2) var(--space-3);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
}
.rows li.late {
  border-color: var(--color-bad);
}
.rows li.absent {
  opacity: 0.55;
}
.who {
  display: flex;
  gap: var(--space-2);
  align-items: center;
}
.warn,
.late .home {
  color: var(--color-bad);
  font-weight: 700;
}
.muted {
  color: var(--color-text-muted);
}
.small {
  font-size: var(--font-xs);
  margin: 0;
}
</style>
