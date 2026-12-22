<script setup>
import { computed, ref, watch } from 'vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import AvailabilityForm from './AvailabilityForm.vue'
import AvailabilityHeatmap from './AvailabilityHeatmap.vue'
import ScheduleSetup from './ScheduleSetup.vue'
import {
  confirmTime, fetchSchedule, saveAttendance, saveAvailability, unconfirmTime, updateSchedule,
} from '@/api/scheduleApi'
import { addDays, dateLabel, dateLong, rangeLabel, todaySeoul, topTimeCandidates } from '@/utils/schedule'
import RdvIcon from '@/components/app/RdvIcon.vue'

/**
 * 모임 화면의 시간 조율 칸 (specs/003-schedule US2 ~ US5). 모임 정보(meeting)가 바뀔 때마다(자동 갱신 포함)
 * 일정을 다시 읽는다 (research R6). 시간 넣기 · 날짜 바꾸기는 다른 입력처럼 창에서 한다 (12-22). 저장 · 확정 뒤에는 changed 를 보내 모임 정보(약속 요약 · 추천 버튼)를 갱신한다.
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
// 12-21 상윤: 가장 많이 겹치는 후보 3개 — 방장은 카드 하나를 눌러 고르고 확정 (표에서 다시 끌지 않아도 됨)
const candidates = computed(() => topTimeCandidates(schedule.value))
const nameOf = (id) => schedule.value?.participants.find((p) => p.id === id)?.nickname ?? ''
const isPicked = (c) => picked.value && picked.value.date === c.date && picked.value.start === c.start && picked.value.end === c.end
const showGrid = ref(true)   // 처음부터 펼쳐 둔다. 접기는 버튼으로
const painting = ref(false)
/** 응답 현황은 숫자 대신 누구를 기다리는지로 */
const waiting = computed(() => (schedule.value?.participants ?? []).filter((p) => !p.responded).map((p) => p.nickname))
const progress = computed(() => {
  const total = schedule.value?.participants.length ?? 0
  if (!total) return ''
  if (!waiting.value.length) return total > 1 ? `${total}명 모두 시간을 넣었어요.` : '친구들이 들어오면 겹치는 시간을 찾아 드려요.'
  const rest = waiting.value.length - 2
  return `${waiting.value.slice(0, 2).join(', ')}님${rest > 0 ? ` 외 ${rest}명` : ''}의 시간을 기다리고 있어요.`
})
const attendanceText = computed(() => {
  const a = schedule.value?.attendance
  if (!a) return ''
  return [a.yes.length && `${names(a.yes)}님은 올 수 있어요`, a.no.length && `${names(a.no)}님은 못 와요`,
    a.noResponse.length && `${names(a.noResponse)}님은 아직 답이 없어요`].filter(Boolean).join(' · ')
})
defineExpose({ openPaint: () => { painting.value = true } })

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
  painting.value = false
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

const ATTEND = { YES: '갈 수 있어요', NO: '못 가요' }
const attendanceOf = (id) => {
  const a = schedule.value?.attendance
  if (!a) return null
  return a.yes.some((x) => x.id === id) ? 'YES' : a.no.some((x) => x.id === id) ? 'NO' : null
}
const names = (list) => list.map((x) => x.nickname).join(', ')
</script>

<template>
  <BasePanel v-if="schedule?.mode" title="만날 시간" class="schedule">
    <template v-if="schedule.mode === 'POLL' && !confirmed && progress" #subtitle>
      <p class="muted">{{ progress }}</p>
    </template>

    <BaseAlert v-if="error && !painting && !editingSetup" tone="error" :title="error.message" />

    <!-- 확정된 시간: 이 칸의 주인공. 정하는 동안의 후보는 치운다 -->
    <div v-if="confirmed" class="settled" role="status">
      <RdvIcon name="check" :size="22" :stroke="2.6" class="settled__check" />
      <div class="settled__text">
        <p class="settled__state">{{ schedule.mode === 'HOST' ? '방장이 시간을 정했어요' : '시간이 확정됐어요' }}</p>
        <p class="settled__when">{{ dateLong(confirmed.date) }}<br />{{ rangeLabel(confirmed) }}</p>
      </div>
    </div>

    <template v-if="schedule.mode === 'POLL'">
      <BaseAlert v-if="!confirmed && !schedule.editable" tone="warning" title="후보 날짜가 지났어요.">
        {{ isHost ? '아래에서 새 날짜를 골라 주세요.' : '방장이 새 날짜를 고를 수 있어요.' }}
      </BaseAlert>
      <p v-else-if="!confirmed && !answerable.length && !isHost" class="muted">참여하면 되는 시간을 넣을 수 있어요.</p>

      <fieldset v-if="!confirmed && candidates.length" class="cands">
        <legend>겹치는 시간</legend>
        <component :is="isHost ? 'label' : 'div'" v-for="c in candidates" :key="c.date + c.start" class="cand">
          <input v-if="isHost" type="radio" name="time-candidate" :checked="Boolean(isPicked(c))" @change="pickBlock(c)" />
          <span class="cand__when">{{ dateLabel(c.date) }} {{ rangeLabel(c) }}</span>
          <span class="cand__who">{{ c.count === c.total ? '모두 돼요' : `${c.missing.map(nameOf).join(', ')}님은 안 돼요` }}</span>
        </component>
      </fieldset>

      <AvailabilityHeatmap v-if="showGrid && responded" :schedule="schedule" :selectable="isHost && !confirmed" @pick="picked = $event" />
      <p v-if="picked && !candidates.some(isPicked)" class="custom">직접 고른 시간: {{ dateLabel(picked.date) }} {{ rangeLabel(picked) }}</p>
      <BaseButton v-if="isHost && !confirmed && responded" variant="primary" block :disabled="busy || !picked" @click="confirm">
        {{ picked ? '이 시간으로 확정하기' : '확정할 시간을 골라 주세요' }}
      </BaseButton>
      <BaseButton v-if="schedule.editable && answerable.length && !schedule.myAvailability" :variant="isHost && responded ? 'secondary' : 'primary'"
        block @click="painting = true">되는 시간 칠하기</BaseButton>
    </template>

    <!-- 방장이 정한 시간: 올 수 있는지 -->
    <template v-else-if="schedule.attendance">
      <div v-for="p in answerable" :key="p.id" class="attend">
        <span>{{ p.me ? '이 시간에 올 수 있나요?' : `${p.nickname}님은 올 수 있나요?` }}</span>
        <span class="row">
          <BaseButton v-for="(label, v) in ATTEND" :key="v" variant="ghost" :pressed="attendanceOf(p.id) === v"
            :disabled="busy" @click="mark(p, v)">{{ label }}</BaseButton>
        </span>
      </div>
      <p v-if="attendanceText" class="muted">{{ attendanceText }}</p>
    </template>

    <!-- 보조 행동은 한 줄에, 같은 모양으로 -->
    <div class="row">
      <template v-if="schedule.mode === 'POLL'">
        <BaseButton v-if="schedule.editable && answerable.length && schedule.myAvailability" variant="ghost" @click="painting = true">내 시간 수정</BaseButton>
        <BaseButton v-if="responded" variant="ghost" :aria-expanded="String(showGrid)" @click="showGrid = !showGrid">
          {{ showGrid ? '시간표 접기' : '모두의 시간표 보기' }}</BaseButton>
        <BaseButton v-if="isHost && confirmed" variant="ghost" :disabled="busy" @click="unconfirm">확정 취소</BaseButton>
      </template>
      <BaseButton v-if="isHost && !(schedule.mode === 'POLL' && confirmed)" variant="ghost" @click="startSetup">
        {{ schedule.mode === 'POLL' ? '후보 날짜 바꾸기' : '시간 바꾸기' }}</BaseButton>
    </div>

    <BaseModal :open="painting" :title="answerPerson && !answerPerson.me ? `${answerPerson.nickname}님이 되는 시간` : '언제 만날 수 있나요?'"
      @close="painting = false">
      <BaseAlert v-if="error" tone="error" :title="error.message" class="modal-gap" />
      <BaseSelect v-if="answerOptions.length > 1" class="modal-gap" :model-value="answerFor" :options="answerOptions"
        aria-label="누구의 시간을 넣을까요" @update:model-value="answerFor = $event" />
      <AvailabilityForm :candidate-dates="schedule.candidateDates" :initial="answerInitial" :busy="busy"
        :who="answerPerson && !answerPerson.me ? answerPerson.nickname : ''" @save="saveAnswer" />
    </BaseModal>

    <BaseModal :open="editingSetup" :title="schedule.mode === 'POLL' ? '후보 날짜 바꾸기' : '시간 바꾸기'" @close="editingSetup = false">
      <form class="setup" @submit.prevent="saveSetup">
        <BaseAlert v-if="error" tone="error" :title="error.message" />
        <ScheduleSetup v-model="setup" id-prefix="edit" />
        <BaseButton type="submit" variant="primary" block :disabled="busy">저장하기</BaseButton>
      </form>
    </BaseModal>
  </BasePanel>
</template>

<style scoped>
.muted { margin: 4px 0 0; color: var(--color-text-muted); font-size: 14px; line-height: 1.5; }
.row { display: flex; flex-wrap: wrap; gap: var(--space-2); }
.row:empty { display: none; }

/* 확정: 이 화면에서 유일하게 색 테두리를 두른다 */
.settled { display: flex; gap: 14px; padding: 20px; border: 2px solid var(--color-primary); border-radius: var(--radius-md);
  background: color-mix(in srgb, var(--color-primary) 6%, var(--color-surface)); }
.settled__check { flex: none; margin-top: 1px; color: var(--color-primary); }
.settled p { margin: 0; }
.settled__state { font-size: 14px; font-weight: 600; color: var(--color-brand-text); line-height: 24px; }
.settled__when { margin-top: 4px !important; font-size: 22px; font-weight: 700; line-height: 1.4; letter-spacing: -0.02em; }

/* 후보: 상자 안에 상자를 겹치지 않고 줄로 */
.cands { margin: 0; padding: 0; border: 0; min-width: 0; }
.cands legend { padding: 0; margin-bottom: 4px; font-size: 15px; font-weight: 600; }
.cand { display: flex; align-items: center; gap: 12px; min-height: 56px; padding: 8px 0; border-bottom: 1px solid var(--color-border); }
.cand:last-child { border-bottom: 0; }
label.cand { cursor: pointer; }
.cand input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--color-primary); }
.cand__when { flex: 1; min-width: 0; font-size: 16px; font-weight: 600; font-variant-numeric: tabular-nums; }
.cand__who { font-size: 14px; color: var(--color-text-muted); }
@media (max-width: 600px) {
  .cand { flex-wrap: wrap; gap: 2px 12px; padding: 12px 0; }
  label.cand .cand__when { flex-basis: calc(100% - 32px); }
  .cand__who { flex-basis: 100%; }
  label.cand .cand__who { padding-left: 32px; }
}

.custom { margin: 0; font-weight: 600; }
.attend { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px; font-weight: 600; }
.setup { display: grid; gap: var(--space-4); }
.modal-gap { margin-bottom: 12px; }
</style>
