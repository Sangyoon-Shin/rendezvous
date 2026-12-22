<script setup>
import { computed, ref, watch } from 'vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import AvailabilityForm from './AvailabilityForm.vue'
import AvailabilityHeatmap from './AvailabilityHeatmap.vue'
import ScheduleSetup from './ScheduleSetup.vue'
import {
  confirmTime, fetchSchedule, saveAttendance, saveAvailability, unconfirmTime, updateSchedule,
} from '@/api/scheduleApi'
import { addDays, dateLabel, rangeLabel, timeLabel, todaySeoul, topTimeCandidates } from '@/utils/schedule'
import RdvIcon from '@/components/app/RdvIcon.vue'

/**
 * 모임 화면의 시간 조율 칸 (specs/003-schedule US2 ~ US5). 모임 정보(meeting)가 바뀔 때마다(자동 갱신 포함)
 * 일정을 다시 읽는다 (research R6). 저장 · 확정 뒤에는 changed 를 보내 모임 정보(약속 요약 · 추천 버튼)를 갱신한다.
 */
const props = defineProps({
  shareToken: { type: String, required: true },
  meeting: { type: Object, required: true },
  isHost: { type: Boolean, default: false },
  tokens: { type: Object, required: true },
})
const emit = defineEmits(['changed'])

const schedule = ref(null)
const busy = ref(false)
const error = ref(null)
const picked = ref(null)
const editingSetup = ref(false)
const setup = ref(null)

async function load() {
  try {
    schedule.value = await fetchSchedule(props.shareToken, props.tokens.participantToken)
  } catch {
    // 다음 갱신 때 다시
  }
}
watch(() => props.meeting, () => {
  if (!busy.value) load()
}, { immediate: true })

const people = computed(() => props.meeting.participants)
const me = computed(() => people.value.find((p) => p.me) ?? null)
/** 응답을 넣을 수 있는 사람: 나 + (방장이면) 방장이 직접 넣은 참여자 (FR-012) */
const answerable = computed(() => people.value.filter((p) => p.me || (props.isHost && p.addedByHost)))
const answerFor = ref(null)
watch(answerable, (list) => {
  if (!list.some((p) => p.id === answerFor.value)) answerFor.value = list[0]?.id ?? null
}, { immediate: true })
const answerOptions = computed(() => answerable.value.map((p) => ({ value: p.id, label: p.me ? `나 (${p.nickname})` : p.nickname })))
const answerPerson = computed(() => people.value.find((p) => p.id === answerFor.value) ?? null)
/** 이 사람의 저장된 응답: 나는 서버가 준 myAvailability, 다른 사람은 표에서 알 수 없으니 새로 넣는다 */
const answerInitial = computed(() => (answerPerson.value?.me ? schedule.value?.myAvailability : null))
const tokenFor = (p) => (p?.me ? props.tokens.participantToken : props.tokens.hostToken)

const responded = computed(() => schedule.value?.participants.filter((p) => p.responded).length ?? 0)
const confirmed = computed(() => schedule.value?.confirmedTime ?? null)
const allAvailable = computed(() => Boolean(schedule.value?.allAvailable?.length))
// 12-21 상윤: 가장 많이 겹치는 후보 3개 — 방장은 카드 하나를 눌러 고르고 확정 (표에서 다시 끌지 않아도 됨)
const candidates = computed(() => topTimeCandidates(schedule.value))
const nameOf = (id) => schedule.value?.participants.find((p) => p.id === id)?.nickname ?? ''
const isPicked = (c) => picked.value && picked.value.date === c.date && picked.value.start === c.start && picked.value.end === c.end
const showGrid = ref(true)   // 처음부터 펼쳐 둔다. 접기는 버튼으로

async function run(fn) {
  busy.value = true
  error.value = null
  try {
    await fn()
    emit('changed')
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}

/** 확인이 필요하면(applied: false) 내용을 보여 주고, 확인하면 confirm: true 로 다시 보낸다 (research R7) */
async function withConfirm(call) {
  let r = await call(false)
  if (!r.applied) {
    const c = r.confirmation
    const message = c.kind === 'UNAVAILABLE'
      ? `${c.unavailableNicknames.join(', ')}님이 안 되는 시간이에요. 그래도 확정할까요?`
      : `받은 응답 ${c.droppedResponses}개가 지워져요. 계속할까요?`
    if (!window.confirm(message)) return
    r = await call(true)
  }
  schedule.value = r.schedule
}

const saveAnswer = (days) => run(async () => {
  schedule.value = await saveAvailability(answerFor.value, tokenFor(answerPerson.value), days)
})

const mark = (p, answer) => run(async () => {
  schedule.value = await saveAttendance(p.id, tokenFor(p), answer)
})

function pickBlock(b) {
  picked.value = { date: b.date, start: b.start, end: b.end }
}

const confirm = () => run(() => withConfirm((ok) => confirmTime(props.shareToken, props.tokens.hostToken, picked.value, ok)))
  .then(() => { picked.value = null })

const unconfirm = () => run(async () => {
  if (!window.confirm('확정을 취소하면 참여자가 다시 시간을 수정할 수 있어요. 장소 추천 · 투표는 그대로예요. 취소할까요?')) return
  schedule.value = await unconfirmTime(props.shareToken, props.tokens.hostToken)
})

function startSetup() {
  const s = schedule.value
  const tomorrow = addDays(todaySeoul(), 1)
  setup.value = {
    mode: s.mode,
    candidateDates: [...s.candidateDates],
    time: s.confirmedTime ? { date: s.confirmedTime.date, start: s.confirmedTime.start, end: s.confirmedTime.end }
      : { date: s.candidateDates[0] ?? tomorrow, start: '18:00', end: '20:00' },
  }
  editingSetup.value = true
}

const saveSetup = () => run(async () => {
  const body = setup.value.mode === 'POLL'
    ? { mode: 'POLL', candidateDates: setup.value.candidateDates }
    : { mode: 'HOST', time: setup.value.time }
  await withConfirm((ok) => updateSchedule(props.shareToken, props.tokens.hostToken, body, ok))
  editingSetup.value = false
})

const ATTEND = { YES: '괜찮아요', NO: '안 돼요' }
const attendanceOf = (id) => {
  const a = schedule.value?.attendance
  if (!a) return null
  return a.yes.some((x) => x.id === id) ? 'YES' : a.no.some((x) => x.id === id) ? 'NO' : null
}
const names = (list) => list.map((x) => x.nickname).join(', ')
</script>

<template>
  <BasePanel v-if="schedule?.mode" title="만날 시간" class="schedule">
    <template #actions>
      <BaseBadge :tone="confirmed ? 'good' : 'neutral'">
        {{ confirmed ? '확정' : schedule.mode === 'POLL' ? `응답 ${responded}/${schedule.participants.length}명` : '' }}
      </BaseBadge>
    </template>

    <BaseAlert v-if="error" tone="error" :title="error.message" />

    <!-- 확정된 시간 -->
    <div v-if="confirmed" class="confirmed">
      <strong>{{ timeLabel(confirmed) }}</strong>
      <span class="muted">{{ schedule.mode === 'HOST' ? '방장이 정한 시간이에요.' : '방장이 확정했어요.' }}</span>
      <BaseButton v-if="isHost && schedule.mode === 'POLL'" variant="ghost" :disabled="busy" @click="unconfirm">확정 취소</BaseButton>
    </div>

    <!-- 참여자와 함께 정하기 -->
    <template v-if="schedule.mode === 'POLL'">
      <BaseAlert v-if="!confirmed && !schedule.editable" tone="warning" title="후보 날짜가 지났어요.">
        {{ isHost ? '아래에서 새 날짜를 골라 주세요.' : '방장이 새 날짜를 고를 수 있어요.' }}
      </BaseAlert>

      <BaseDisclosure v-if="schedule.editable && answerable.length"
        :summary="schedule.myAvailability ? '내 시간 수정' : '되는 시간 넣기'" :open="!schedule.myAvailability">
        <BaseSelect v-if="answerOptions.length > 1" :model-value="answerFor" :options="answerOptions"
          aria-label="누구의 시간을 넣을까요" @update:model-value="answerFor = $event" />
        <AvailabilityForm :candidate-dates="schedule.candidateDates" :initial="answerInitial" :busy="busy"
          :who="answerPerson && !answerPerson.me ? answerPerson.nickname : ''" @save="saveAnswer" />
      </BaseDisclosure>
      <p v-else-if="!confirmed && !answerable.length && !isHost" class="muted">참여하면 되는 시간을 넣을 수 있어요.</p>

      <template v-if="schedule.participants.length">
        <section v-if="candidates.length" class="cands" aria-label="추천 시간">
          <h4>{{ allAvailable ? '모두 만날 수 있는 시간이 있어요' : '가장 많이 겹치는 시간' }}</h4>
          <ul>
            <li v-for="(c, n) in candidates" :key="c.date + c.start">
              <component :is="isHost && !confirmed ? 'button' : 'div'" :type="isHost && !confirmed ? 'button' : undefined"
                class="cand" :class="{ 'is-picked': isPicked(c), 'is-all': c.count === c.total }"
                :aria-pressed="isHost && !confirmed ? String(Boolean(isPicked(c))) : undefined" @click="isHost && !confirmed && pickBlock(c)">
                <span class="cand__rank">{{ n + 1 }}</span>
                <span class="cand__main">
                  <strong>{{ dateLabel(c.date) }}</strong>
                  <span class="cand__time">{{ rangeLabel(c) }}</span>
                </span>
                <span v-if="c.count === c.total" class="cand__all"><RdvIcon name="check" :size="14" :stroke="2.6" /> 모두 가능</span>
                <span v-else class="cand__some">{{ c.count }}/{{ c.total }}명<small>{{ c.missing.map(nameOf).join(', ') }} 안 됨</small></span>
              </component>
            </li>
          </ul>
        </section>
        <p v-else-if="!responded" class="muted">아직 응답한 사람이 없어요.</p>
        <button v-if="responded" type="button" class="grid-toggle" :aria-expanded="String(showGrid)" @click="showGrid = !showGrid">
          {{ showGrid ? '전체 시간표 접기' : isHost && !confirmed ? '전체 시간표 보기 · 직접 고르기' : '전체 시간표 보기' }}
          <RdvIcon :name="showGrid ? 'chevron-down' : 'chevron'" :size="16" />
        </button>
        <AvailabilityHeatmap v-if="showGrid || !candidates.length" :schedule="schedule" :selectable="isHost && !confirmed" @pick="picked = $event" />
      </template>

      <div v-if="isHost && !confirmed" class="confirm-bar">
        <span>{{ picked ? `${dateLabel(picked.date)} ${rangeLabel(picked)}` : '위 후보에서 시간을 골라 주세요.' }}</span>
        <BaseButton variant="primary" :disabled="busy || !picked" @click="confirm">이 시간으로 확정</BaseButton>
      </div>
    </template>

    <!-- 방장이 정하기: 참석 표시 -->
    <template v-else-if="schedule.attendance">
      <p class="muted">
        괜찮아요 {{ schedule.attendance.yes.length }} · 안 돼요 {{ schedule.attendance.no.length }}
        · 응답 안 함 {{ schedule.attendance.noResponse.length }}
      </p>
      <p v-if="schedule.attendance.no.length" class="bad">안 돼요: {{ names(schedule.attendance.no) }}</p>
      <ul v-if="answerable.length" class="attend">
        <li v-for="p in answerable" :key="p.id">
          <span>{{ p.me ? '나' : p.nickname }}</span>
          <BaseButton v-for="(label, v) in ATTEND" :key="v" variant="ghost" :pressed="attendanceOf(p.id) === v"
            :disabled="busy" @click="mark(p, v)">{{ label }}</BaseButton>
        </li>
      </ul>
    </template>

    <!-- 방장: 방식 · 후보 · 시간 바꾸기 -->
    <template v-if="isHost && !(schedule.mode === 'POLL' && confirmed)">
      <BaseButton v-if="!editingSetup" variant="link" @click="startSetup">
        {{ schedule.mode === 'POLL' ? '후보 날짜 · 방식 바꾸기' : '시간 · 방식 바꾸기' }}
      </BaseButton>
      <form v-else class="setup" @submit.prevent="saveSetup">
        <ScheduleSetup v-model="setup" id-prefix="edit" />
        <div class="row">
          <BaseButton type="submit" variant="primary" :disabled="busy">저장</BaseButton>
          <BaseButton variant="ghost" @click="editingSetup = false">취소</BaseButton>
        </div>
      </form>
    </template>
  </BasePanel>
</template>

<style scoped>
.schedule :deep(.panel__head) {
  margin-bottom: var(--space-2);
}
.muted {
  margin: 0;
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}
.bad {
  margin: 0;
  color: var(--color-bad);
  font-size: var(--font-sm);
}
.confirmed {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2) var(--space-3);
  font-size: var(--font-lg);
}
.blocks h4 {
  margin: 0 0 var(--space-1);
  font-size: var(--font-sm);
}
.blocks ul,
.attend {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: var(--space-1);
}
.blocks li,
.attend li {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}
.attend li > span {
  min-width: 64px;
  font-weight: 700;
}
.confirm-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--color-neutral-bg);
  font-weight: 700;
}
.setup {
  display: grid;
  gap: var(--space-3);
  padding-top: var(--space-2);
  border-top: 1px solid var(--color-border);
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}
.schedule > * + * {
  margin-top: var(--space-3);
}
/* 12-21: 후보 시간 카드 */
.cands h4 { margin: 0 0 10px; font-size: 15px; font-weight: 700; }
.cands ul { list-style: none; margin: 0; padding: 0; display: grid; gap: 8px; }
.cand { width: 100%; display: flex; align-items: center; gap: 14px; padding: 14px 16px; border: 1.5px solid var(--color-border); border-radius: 16px;
  background: var(--color-surface); text-align: left; color: var(--color-text); font: inherit; }
button.cand { cursor: pointer; transition: border-color .15s, background-color .15s; }
button.cand:hover { border-color: var(--color-border-strong); }
.cand.is-picked { border-color: var(--color-primary); background: color-mix(in srgb, var(--color-primary) 6%, var(--color-surface)); }
.cand__rank { flex: none; width: 26px; height: 26px; border-radius: 50%; display: grid; place-items: center; background: var(--color-fill); font-size: 13px; font-weight: 800; color: var(--color-text-muted); }
.cand.is-picked .cand__rank { background: var(--color-primary); color: #fff; }
.cand__main { flex: 1; display: grid; gap: 2px; min-width: 0; }
.cand__main strong { font-size: 15px; }
.cand__time { font-size: 17px; font-weight: 700; letter-spacing: -0.01em; }
.cand__all { flex: none; display: inline-flex; align-items: center; gap: 4px; padding: 5px 10px; border-radius: 999px; background: var(--color-good-bg); color: var(--color-good); font-size: 13px; font-weight: 800; }
.cand__some { flex: none; display: grid; justify-items: end; font-size: 14px; font-weight: 700; color: var(--color-text-muted); }
.cand__some small { font-size: 12px; font-weight: 500; color: var(--color-text-subtle); }
.grid-toggle { justify-self: start; display: inline-flex; align-items: center; gap: 4px; border: 0; background: none; padding: 4px 0; min-height: 36px; font-size: 14px; font-weight: 600; color: var(--color-text-muted); }
.grid-toggle:hover { color: var(--color-text); }
</style>
