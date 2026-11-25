<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  deleteMeeting,
  fetchMeeting,
  fetchMeetingRecommendation,
  joinMeeting,
  removeParticipant,
  startMeetingRecommendation,
  updateMeeting,
  updateParticipant,
} from '@/api/meetingApi'
import { fetchPurposes, interpretPurpose } from '@/api/prototypeApi'
import { forgetMeeting, loadTokens, saveTokens, takeHostTokenFromHash } from '@/stores/meetingTokens'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import ChoiceCards from '@/components/base/ChoiceCards.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import OriginInput from '@/components/prototype/OriginInput.vue'
import RecommendationProgress from '@/components/prototype/RecommendationProgress.vue'
import RecommendationResults from '@/components/prototype/RecommendationResults.vue'

/**
 * 모임 페이지 (명세서 3.1): 참여 → 각자 출발지·제한 입력 → 주최자가 추천 실행 → 모두 결과 확인.
 * 기능 확인용 화면 (본격 디자인은 프론트 단계에서). 좌표는 서버에 보내기만 하고 저장하지 않는다.
 */
const route = useRoute()
const router = useRouter()
const share = route.params.shareToken
const tokens = ref(loadTokens(share))
const meeting = ref(null)
const error = ref(null)
const busy = ref(false)
const job = ref(null)
const startedAt = ref(null)
let pollTimer = null
let jobRequest = 0

const LIMIT_OPTIONS = [30, 40, 45, 50, 60, 75, 90, 120].map((m) => ({ value: m, label: `${m}분` }))
const TRANSFER_OPTIONS = [null, 0, 1, 2].map((v) => ({ value: v, label: v === null ? '상관없음' : v === 0 ? '없이' : `${v}회까지` }))
const WALK_OPTIONS = [null, 10, 15, 20].map((v) => ({ value: v, label: v === null ? '상관없음' : `${v}분까지` }))
const PREFERENCE_OPTIONS = [
  { value: 'OPTIMAL', label: '최적' },
  { value: 'SUBWAY_FIRST', label: '지하철 우선' },
  { value: 'BUS_FIRST', label: '버스 우선' },
  { value: 'MIN_TRANSFER', label: '최소 환승' },
]
const PREF_LABEL = Object.fromEntries(PREFERENCE_OPTIONS.map((o) => [o.value, o.label]))

const isHost = computed(() => Boolean(tokens.value.hostToken))
const me = computed(() => meeting.value?.participants.find((p) => p.me) ?? null)
const editing = ref(false)
const form = ref(emptyForm())

function emptyForm() {
  return { nickname: '', origin: null, maxTravelMinutes: 60, maxTransfers: null, maxWalkingMinutes: null, preference: 'OPTIMAL',
    shareRoute: false }
}

async function load() {
  error.value = null
  try {
    meeting.value = await fetchMeeting(share, tokens.value.participantToken)
    if (tokens.value.participantToken && !meeting.value.myParticipantId) {
      // 다른 사람이 나를 뺐거나 모임이 바뀜: 이 브라우저의 참여자 토큰은 더 이상 쓸 수 없다
      tokens.value = saveTokens(share, { participantToken: null, participantId: null })
      clearJob()
    }
    if (meeting.value.latestRecommendationId && job.value?.jobId !== meeting.value.latestRecommendationId) {
      await refreshJob(meeting.value.latestRecommendationId)
    }
  } catch (e) {
    error.value = e
  }
}

async function refreshJob(id) {
  const request = ++jobRequest
  try {
    // 참여자 토큰이 없으면 주최자 토큰으로: 경로 공개에 동의한 참여자의 경로를 볼 수 있다 (D-35)
    const result = await fetchMeetingRecommendation(id, share, tokens.value.participantToken ?? tokens.value.hostToken)
    if (request !== jobRequest) return
    job.value = result
    if (!job.value.finishedAt) schedulePoll(id)
  } catch (e) {
    if (request === jobRequest) error.value = e
  }
}

function clearJob() {
  clearTimeout(pollTimer)
  jobRequest++
  job.value = null
}

function schedulePoll(id) {
  clearTimeout(pollTimer)
  pollTimer = setTimeout(() => refreshJob(id), 1000)   // 명세서 14장: 1초 간격
}

async function act(fn) {
  busy.value = true
  error.value = null
  try {
    await fn()
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}

function payload(f, forUpdate) {
  const body = {
    nickname: f.nickname.trim() || undefined,
    maxTravelMinutes: f.maxTravelMinutes,
    maxTransfers: f.maxTransfers,
    maxWalkingMinutes: f.maxWalkingMinutes,
    preference: f.preference,
  }
  if (f.origin) body.origin = { label: f.origin.label, lat: f.origin.lat, lng: f.origin.lng }
  if (forUpdate) {
    body.clearMaxTransfers = f.maxTransfers === null
    body.clearMaxWalkingMinutes = f.maxWalkingMinutes === null
  } else {
    body.shareRoute = f.shareRoute
  }
  return body
}

/** 경로 공개만 바꾼다. 추천 입력이 아니라 기존 결과는 그대로 쓰고, 다른 참여자에게 보이는 범위만 바뀐다 (D-35). */
const toggleShareRoute = () =>
  act(async () => {
    await updateParticipant(me.value.id, tokens.value.participantToken, { shareRoute: !me.value.shareRoute })
    await load()
  })

const join = () =>
  act(async () => {
    if (!form.value.nickname.trim() || !form.value.origin) throw new Error('이름과 출발지를 적어 주세요.')
    const r = await joinMeeting(share, payload(form.value, false))
    tokens.value = saveTokens(share, { participantToken: r.participantToken, participantId: r.participant.id })
    clearJob()
    form.value = emptyForm()
    await load()
  })

function startEdit() {
  const p = me.value
  form.value = { nickname: p.nickname, origin: null, maxTravelMinutes: p.maxTravelMinutes, maxTransfers: p.maxTransfers,
    maxWalkingMinutes: p.maxWalkingMinutes, preference: p.preference }
  editing.value = true
}

const saveEdit = () =>
  act(async () => {
    await updateParticipant(me.value.id, tokens.value.participantToken, payload(form.value, true))
    clearJob()
    editing.value = false
    form.value = emptyForm()
    await load()
  })

const leave = () =>
  act(async () => {
    await removeParticipant(me.value.id, tokens.value.participantToken)
    clearJob()
    tokens.value = saveTokens(share, { participantToken: null, participantId: null })
    await load()
  })

const kick = (p) =>
  act(async () => {
    await removeParticipant(p.id, tokens.value.hostToken)
    await load()
  })

const recommend = () =>
  act(async () => {
    startedAt.value = Date.now()
    const started = await startMeetingRecommendation(share, tokens.value.hostToken)
    await refreshJob(started.jobId)
    await load()
  })

// 모임 목적 바꾸기 (주최자, R-39). 직접 입력 원문은 서버에 보내지 않고 해석 결과만 보낸다 (D-40)
const purposeEditing = ref(false)
const purposes = ref([])
const purposeForm = ref({ purpose: 'DINING_MEAL', text: '', dropCustom: false })

async function startPurposeEdit() {
  purposeForm.value = { purpose: meeting.value.subpurposeCode, text: '', dropCustom: false }
  purposeEditing.value = true
  if (!purposes.value.length) {
    try {
      purposes.value = (await fetchPurposes()).map((p) => ({ value: p.code, label: p.label }))
    } catch (e) {
      error.value = e
    }
  }
}

const savePurpose = () =>
  act(async () => {
    const f = purposeForm.value
    const text = f.text.trim()
    const current = meeting.value.customPurpose
    let subpurposeCode = f.purpose
    let customPurpose = null
    if (text) {
      const i = await interpretPurpose(text, f.purpose)
      subpurposeCode = i.purpose ?? f.purpose
      customPurpose = { themeCode: i.themeCode, keyword: i.keyword, source: i.source }
    } else if (current && !f.dropCustom) {
      // 비워 두면 지금 해석을 그대로 둔다
      customPurpose = { themeCode: current.themeCode, keyword: current.keyword, source: current.source }
    }
    meeting.value = await updateMeeting(share, tokens.value.hostToken, { subpurposeCode, customPurpose })
    purposeEditing.value = false
    await load()
  })

/** 마지막 추천이 지금 모임 목적과 다른 목적으로 계산됐는지 */
const purposeChanged = computed(() => {
  const r = job.value?.result
  const m = meeting.value
  if (!r || !m) return false
  const a = r.customPurpose ?? {}
  const b = m.customPurpose ?? {}
  return r.subpurposeCode !== m.subpurposeCode || (a.themeCode ?? null) !== (b.themeCode ?? null)
    || (a.keyword ?? null) !== (b.keyword ?? null)
})

const removeMeeting = () =>
  act(async () => {
    if (!confirm('모임과 참여자 정보, 출발지를 모두 지울까요? 되돌릴 수 없어요.')) return
    await deleteMeeting(share, tokens.value.hostToken)
    forgetMeeting(share)
    router.push('/meetings/new')
  })

const progressItems = computed(() =>
  job.value && !job.value.finishedAt
    ? [{ label: '추천', status: job.value.status, stage: job.value.progress?.stage, routesDone: job.value.progress?.routesDone,
        routesTotal: job.value.progress?.routesTotal }]
    : [],
)
const cards = computed(() => job.value?.result?.recommendations ?? [])

onMounted(() => {
  if (takeHostTokenFromHash(share)) tokens.value = loadTokens(share)
  load()
})
onBeforeUnmount(clearJob)

// 직접 입력 목적 (D-40): "고깃집 · 식사"처럼 업종을 앞에
const purposeText = computed(() => {
  const m = meeting.value
  if (!m) return ''
  return m.customPurpose?.themeLabel ? `${m.customPurpose.themeLabel} · ${m.purposeLabel}` : m.purposeLabel
})
</script>

<template>
  <PageHeader :eyebrow="meeting ? purposeText + ' 모임' : '모임'" :title="meeting?.title || '모임'">
    <p v-if="meeting?.customPurpose" class="interpretation">{{ meeting.customPurpose.message }}</p>
    <p v-if="meeting">
      출발지는 {{ new Date(meeting.locationsDeleteAt).toLocaleDateString('ko-KR') }}에 자동으로 지워져요.
      다른 사람에게는 "○○역 근처"로만 보여요.
    </p>
  </PageHeader>

  <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />

  <template v-if="meeting">
    <BasePanel :title="`참여자 ${meeting.participants.length}명`" class="gap">
      <template v-if="isHost" #actions><BaseBadge tone="accent">주최자</BaseBadge></template>
      <ul class="people">
        <li v-for="p in meeting.participants" :key="p.id">
          <strong>{{ p.nickname }}</strong>
          <BaseBadge v-if="p.me" tone="accent">나</BaseBadge>
          <BaseBadge v-if="p.shareRoute">경로 공개</BaseBadge>
          <span class="muted">{{ p.hasLocation ? p.displayLocation : '출발지 없음' }} · 최대 {{ p.maxTravelMinutes }}분
            <template v-if="p.preference !== 'OPTIMAL'"> · {{ PREF_LABEL[p.preference] }}</template></span>
          <BaseButton v-if="isHost && !p.me" variant="link" class="kick" :disabled="busy" @click="kick(p)">빼기</BaseButton>
        </li>
        <li v-if="!meeting.participants.length" class="muted">아직 아무도 참여하지 않았어요.</li>
      </ul>
    </BasePanel>

    <BasePanel v-if="!me || editing" as="form" :title="editing ? '내 정보 고치기' : '참여하기'" class="gap"
               @submit.prevent="editing ? saveEdit() : join()">
      <div class="form-grid">
        <FormField label="이름" for="m-name">
          <input id="m-name" v-model="form.nickname" type="text" maxlength="20" />
        </FormField>
        <FormField class="wide" :label="editing ? '출발지 (바꿀 때만)' : '출발지'" for="m-origin">
          <OriginInput v-model="form.origin" input-id="m-origin" />
        </FormField>
        <FormField label="최대 이동" for="m-limit"><BaseSelect id="m-limit" v-model="form.maxTravelMinutes" :options="LIMIT_OPTIONS" /></FormField>
        <FormField label="환승" for="m-tr"><BaseSelect id="m-tr" v-model="form.maxTransfers" :options="TRANSFER_OPTIONS" /></FormField>
        <FormField label="도보" for="m-walk"><BaseSelect id="m-walk" v-model="form.maxWalkingMinutes" :options="WALK_OPTIONS" /></FormField>
        <FormField label="선호" for="m-pref"><BaseSelect id="m-pref" v-model="form.preference" :options="PREFERENCE_OPTIONS" /></FormField>
      </div>
      <label v-if="!editing" class="consent">
        <input v-model="form.shareRoute" type="checkbox" />
        <span>
          내 이동 경로를 다른 참여자에게 보여 주기
          <span class="muted small">경로 선이 출발지 근처에서 시작해 대략적인 출발 위치가 드러날 수 있어요. 나중에 끌 수 있어요.</span>
        </span>
      </label>
      <div class="row">
        <BaseButton type="submit" variant="primary" :disabled="busy">{{ editing ? '저장' : '참여하기' }}</BaseButton>
        <BaseButton v-if="editing" variant="ghost" @click="editing = false">취소</BaseButton>
      </div>
    </BasePanel>
    <div v-else class="row gap">
      <BaseButton variant="ghost" @click="startEdit">내 정보 고치기</BaseButton>
      <BaseButton variant="ghost" :disabled="busy" :aria-pressed="me.shareRoute" @click="toggleShareRoute">
        {{ me.shareRoute ? '내 경로 공개 끄기' : '내 경로 다른 참여자에게 공개' }}
      </BaseButton>
      <BaseButton variant="ghost" :disabled="busy" @click="leave">모임에서 나가기</BaseButton>
    </div>

    <BasePanel v-if="isHost" title="주최자" class="gap">
      <div class="row">
        <BaseButton variant="primary" :disabled="busy || meeting.participants.length < 2" @click="recommend">
          {{ job && !job.finishedAt ? '추천 진행 중…' : '추천 받기' }}
        </BaseButton>
        <BaseButton v-if="!purposeEditing" variant="ghost" :disabled="busy" @click="startPurposeEdit">모임 목적 바꾸기</BaseButton>
        <BaseButton variant="ghost" :disabled="busy" @click="removeMeeting">모임 지우기</BaseButton>
      </div>
      <p v-if="meeting.participants.length < 2" class="muted small plain">참여자가 2명 이상이어야 추천할 수 있어요.</p>

      <form v-if="purposeEditing" class="purpose-edit" aria-label="모임 목적 바꾸기" @submit.prevent="savePurpose">
        <fieldset>
          <legend>모임 목적</legend>
          <ChoiceCards v-model="purposeForm.purpose" name="edit-purpose" :options="purposes" />
        </fieldset>
        <FormField
          label="직접 입력 (선택)"
          for="edit-custom-purpose"
          :hint="meeting.customPurpose
            ? `지금은 '${meeting.customPurpose.themeLabel || meeting.customPurpose.keyword}' 기준이에요. 비워 두면 그대로 둬요.`
            : '입력하면 위 선택보다 먼저 봐요. 모임에는 해석 결과만 저장해요.'"
        >
          <input id="edit-custom-purpose" v-model="purposeForm.text" type="text" maxlength="40" autocomplete="off"
                 placeholder="예: 삼겹살, 코인노래방, 조용한 와인바, 방탈출" />
        </FormField>
        <label v-if="meeting.customPurpose && !purposeForm.text.trim()" class="consent">
          <input v-model="purposeForm.dropCustom" type="checkbox" />
          <span>직접 입력 기준 빼고 고른 목적만 쓰기</span>
        </label>
        <div class="row">
          <BaseButton type="submit" variant="primary" :disabled="busy">{{ busy ? '저장 중…' : '목적 저장' }}</BaseButton>
          <BaseButton variant="ghost" :disabled="busy" @click="purposeEditing = false">취소</BaseButton>
        </div>
      </form>
    </BasePanel>

    <section class="results">
      <RecommendationProgress v-if="progressItems.length" :items="progressItems" :started-at="startedAt" />
      <BaseAlert v-if="job?.finishedAt && purposeChanged" tone="warning" title="모임 목적이 바뀌었어요.">
        {{ isHost ? '아래 결과는 바꾸기 전 목적으로 찾은 거예요. 다시 추천받으면 바뀐 목적으로 찾아요.'
          : '아래 결과는 바꾸기 전 목적으로 찾은 거예요. 주최자가 다시 추천받으면 바뀐 목적으로 찾아요.' }}
      </BaseAlert>
      <BaseAlert v-if="job?.stale" tone="warning" title="참여자 정보가 바뀌었어요.">
        {{ isHost ? '다시 추천받으면 바뀐 정보로 계산해요.' : '주최자가 다시 추천받으면 바뀐 정보로 계산해요.' }}
      </BaseAlert>
      <BaseAlert v-if="job?.error" tone="error" :title="job.error.message" />
      <BaseAlert v-if="job?.notice" tone="neutral">{{ job.notice }}</BaseAlert>
      <BaseAlert v-if="job?.result?.noCandidateWithinLimits" tone="error" :title="job.result.noCandidateWithinLimits.message" />
      <RecommendationResults v-if="cards.length" :key="job.jobId" :cards="cards"
        :nearby-cards="job.result.nearbyRecommendations"
        :purpose="purposeText" :data-as-of="job.result.versions?.dataAsOf"
        :common-summary="job.result.commonSummary" shared-meeting :viewer-nickname="me?.nickname ?? null" />
      <ul v-else-if="job?.history?.candidates?.length" class="history">
        <li v-for="c in job.history.candidates.filter((x) => x.rank)" :key="c.stationGroupId">{{ c.rank }}. {{ c.name }}</li>
      </ul>
    </section>
  </template>
</template>

<style scoped>
.gap {
  margin-bottom: var(--space-4);
}
.people {
  list-style: none;
  margin: 0;
  padding: 0;
}
.people li {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
  padding: 6px 0;
  border-top: 1px solid var(--color-border);
}
.people li:first-child {
  border-top: 0;
}
.kick {
  margin-left: auto;
}
.form-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-2);
}
.form-grid .wide {
  grid-column: span 3;
}
.consent {
  display: flex;
  gap: var(--space-2);
  align-items: flex-start;
  margin: var(--space-3) 0;
  cursor: pointer;
}
.consent input {
  margin-top: 4px;
}
.consent .muted {
  display: block;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}
.plain {
  margin: 0;
}
.purpose-edit {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  margin-top: var(--space-4);
  padding-top: var(--space-4);
  border-top: 1px solid var(--color-border);
}
.purpose-edit fieldset {
  border: 0;
  margin: 0;
  padding: 0;
}
.purpose-edit legend {
  font-weight: 700;
  margin-bottom: var(--space-2);
}
.results {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
@media (max-width: 720px) {
  .form-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .form-grid .wide {
    grid-column: 1 / -1;
  }
}
</style>
