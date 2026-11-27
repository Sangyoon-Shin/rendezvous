<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  cancelConfirmation,
  confirmCandidate,
  deleteMeeting,
  fetchMeeting,
  fetchMeetingRecommendation,
  addParticipantByHost,
  joinMeeting,
  removeParticipant,
  startMeetingRecommendation,
  updateMeeting,
  updateParticipant,
  voteCandidate,
  withdrawVote,
} from '@/api/meetingApi'
import { fetchPurposes, interpretPurpose } from '@/api/prototypeApi'
import { forgetMeeting, loadTokens, saveTokens, takeHostTokenFromHash } from '@/stores/meetingTokens'
import { DEFAULT_LIMIT } from '@/stores/prototype'
import { directionsUrl, searchUrl, stationLabel } from '@/config/kakaoLinks'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import ChoiceCards from '@/components/base/ChoiceCards.vue'
import CopyField from '@/components/base/CopyField.vue'
import ShareButton from '@/components/base/ShareButton.vue'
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
const shareUrl = `${location.origin}/m/${share}`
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
/**
 * 양식이 하는 일 (D-56). 기본은 주최자가 참여자를 직접 추가하고, 원하는 사람만 링크로 들어와 스스로 입력한다.
 * - null: 주최자면 "참여자 추가", 링크로 들어온 사람이면 "참여하기"
 * - { kind: 'self' }: 내 정보 고치기 (링크로 참여한 본인)
 * - { kind: 'host', id, nickname }: 주최자가 추가한 사람 고치기
 */
const target = ref(null)
const editing = computed(() => target.value !== null)
const form = ref(emptyForm())
const formMode = computed(() => (target.value ? 'edit' : isHost.value ? 'add' : 'join'))
const formTitle = computed(() => (target.value?.kind === 'host' ? `${target.value.nickname} 고치기`
  : target.value ? '내 정보 고치기' : formMode.value === 'add' ? '참여자 추가' : '참여하기'))
const showForm = computed(() => editing.value || isHost.value || !me.value)

function emptyForm() {
  return { nickname: '', origin: null, maxTravelMinutes: DEFAULT_LIMIT, maxTransfers: null, maxWalkingMinutes: null, preference: 'OPTIMAL',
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
    // 주최자 토큰도 함께: 주최자가 볼 때 주최자가 넣은 참여자·경로 공개 동의자의 경로가 보인다 (D-35, D-59)
    const result = await fetchMeetingRecommendation(id, share, tokens.value.participantToken, tokens.value.hostToken)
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

// 주최자가 참여자를 직접 추가 (그 사람의 토큰은 받지 않는다 — 주최자가 고치고 뺀다)
const hostAdd = () =>
  act(async () => {
    if (!form.value.nickname.trim() || !form.value.origin) throw new Error('이름과 출발지를 적어 주세요.')
    await addParticipantByHost(share, tokens.value.hostToken, payload(form.value, false))
    form.value = emptyForm()
    await load()
  })

function fillForm(p) {
  form.value = { nickname: p.nickname, origin: null, maxTravelMinutes: p.maxTravelMinutes, maxTransfers: p.maxTransfers,
    maxWalkingMinutes: p.maxWalkingMinutes, preference: p.preference }
}

function startEdit() {
  fillForm(me.value)
  target.value = { kind: 'self' }
}

function startHostEdit(p) {
  fillForm(p)
  target.value = { kind: 'host', id: p.id, nickname: p.nickname }
}

function cancelEdit() {
  target.value = null
  form.value = emptyForm()
}

const saveEdit = () =>
  act(async () => {
    const t = target.value
    if (t.kind === 'host') {
      await updateParticipant(t.id, tokens.value.hostToken, payload(form.value, true))
    } else {
      await updateParticipant(me.value.id, tokens.value.participantToken, payload(form.value, true))
      clearJob()
    }
    cancelEdit()
    await load()
  })

const submitForm = () => (formMode.value === 'edit' ? saveEdit() : formMode.value === 'add' ? hostAdd() : join())

// 빼기·나가기도 되돌릴 수 없다 (다시 참여하면 출발지부터 새로 입력). 모임 지우기와 같이 확인을 받는다
const leave = () =>
  act(async () => {
    if (!confirm('모임에서 나갈까요? 입력한 출발지와 조건이 지워져요.')) return
    await removeParticipant(me.value.id, tokens.value.participantToken)
    clearJob()
    tokens.value = saveTokens(share, { participantToken: null, participantId: null })
    await load()
  })

const kick = (p) =>
  act(async () => {
    if (!confirm(`${p.nickname} 님을 모임에서 뺄까요? 그 사람이 입력한 출발지와 조건이 지워져요.`)) return
    await removeParticipant(p.id, tokens.value.hostToken)
    await load()
  })

// D-57: 주최자가 뺀 후보 [{ id, name }] (이 화면에서만 기억, "추천 받기"로 새로 시작하면 비움)
const excluded = ref([])

// 추천 시작 오류(한도 초과 등)는 페이지 맨 위가 아니라 "추천 받기" 버튼 옆에 보여 준다.
// 맨 위에만 띄우면 버튼을 눌러도 아무 반응이 없는 것처럼 보였음 (2026-11-20)
const recommendError = ref(null)
const recommendAlert = ref(null)

const recommend = (keepExcluded = false) =>
  act(async () => {
    recommendError.value = null
    try {
      await startRecommendation(keepExcluded)
    } catch (e) {
      recommendError.value = e
      await nextTick()
      recommendAlert.value?.$el?.scrollIntoView?.({ behavior: 'smooth', block: 'center' })
    }
  })

async function startRecommendation(keepExcluded) {
    if (keepExcluded !== true) excluded.value = []
    if (decision.value?.tallies?.length
        && !confirm('다시 추천받으면 지금 후보의 표는 새 후보 기준으로 처음부터 다시 모아요. 계속할까요?')) return
    startedAt.value = Date.now()
    const started = await startMeetingRecommendation(share, tokens.value.hostToken, excluded.value.map((x) => x.id))
    await refreshJob(started.jobId)
    await load()
}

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

// ------------------------------------------------------------ 투표·확정 (D-54)
// 가장 최근 추천이 끝났을 때만 고를 수 있다 (서버도 같은 조건을 확인)
const decision = computed(() => meeting.value?.decision ?? null)
const pickable = computed(() => !!job.value?.finishedAt && ['DONE', 'PARTIAL'].includes(job.value.status)
  && job.value.jobId === decision.value?.recommendationId)
const pickState = computed(() => {
  if (!decision.value || !pickable.value) return null
  return {
    tallies: decision.value.tallies,
    myVote: decision.value.myVote,
    confirmedId: decision.value.confirmed?.fromLatestRecommendation ? decision.value.confirmed.stationGroupId : null,
    canVote: !!me.value,
    canConfirm: isHost.value,
    busy: busy.value,
  }
})
const confirmed = computed(() => decision.value?.confirmed ?? null)

function addExcluded(list) {
  for (const c of list) {
    if (!excluded.value.some((x) => x.id === c.candidateAreaId)) excluded.value.push({ id: c.candidateAreaId, name: c.displayName })
  }
}
const excludeAndRetry = (card) => {
  addExcluded([card])
  return recommend(true)
}
const showOthers = () => {
  addExcluded(cards.value)
  return recommend(true)
}
const includeAll = () => {
  excluded.value = []
  return recommend(true)
}

// 카카오톡 공유 문구 (텍스트 템플릿 200자 이내, 링크는 이 모임 페이지)
const meetingName = computed(() => meeting.value?.title || `${meeting.value?.purposeLabel ?? ''} 모임`)
const inviteText = computed(() => `[${meetingName.value}] 출발지와 이동 조건을 입력해 주세요. 모두 편하게 만날 곳을 찾아 드려요.`)
const resultShareText = computed(() => {
  if (confirmed.value) {
    return `[${meetingName.value}] 만날 곳은 ${stationLabel(confirmed.value.stationName)}으로 정했어요. 길찾기와 각자 이동시간은 링크에서 볼 수 있어요.`
  }
  if (!cards.value.length) return ''
  return `[${meetingName.value}] 추천 후보: ${cards.value.map((c) => c.displayName).join(' · ')}. 마음에 드는 곳에 투표해 주세요.`
})
// 확정한 곳 길찾기: 지금 결과 카드에 있으면 그 좌표로, 이전 추천에서 정했으면 이름으로 검색
const confirmedLink = computed(() => {
  const c = confirmed.value
  if (!c) return null
  const card = cards.value.find((x) => x.candidateAreaId === c.stationGroupId && x.arrivalPoint)
  return card ? directionsUrl(c.stationName, card.arrivalPoint.lat, card.arrivalPoint.lng) : searchUrl(c.stationName)
})

const vote = (stationGroupId) =>
  act(async () => {
    meeting.value = await voteCandidate(share, tokens.value.participantToken, job.value.jobId, stationGroupId)
  })
const unvote = () =>
  act(async () => {
    meeting.value = await withdrawVote(share, tokens.value.participantToken)
  })
// 확정은 주최자 토큰으로 보내므로 응답에는 "나(참여자)"가 빠진다. 주최자가 참여자이기도 하면 표 버튼이 사라지지 않게
// 참여자 토큰으로 다시 읽는다
const confirmPlace = (stationGroupId) =>
  act(async () => {
    await confirmCandidate(share, tokens.value.hostToken, job.value.jobId, stationGroupId)
    meeting.value = await fetchMeeting(share, tokens.value.participantToken)
  })
const unconfirm = () =>
  act(async () => {
    await cancelConfirmation(share, tokens.value.hostToken)
    meeting.value = await fetchMeeting(share, tokens.value.participantToken)
  })

onMounted(() => {
  if (takeHostTokenFromHash(share)) tokens.value = loadTokens(share)
  load()
})
// 직접 입력 목적 (D-40): "고깃집 · 식사"처럼 업종을 앞에
const purposeText = computed(() => {
  const m = meeting.value
  if (!m) return ''
  return m.customPurpose?.themeLabel ? `${m.customPurpose.themeLabel} · ${m.purposeLabel}` : m.purposeLabel
})

// 실시간 갱신: 화면이 보이는 동안 5초마다 모임을 다시 읽어 다른 사람의 표·참여·새 추천을 반영한다.
// 탭이 가려졌거나 내 작업이 진행 중이면 건너뛴다. 실패해도 조용히 다음 차례에 다시 시도 (오류 안내는 내 작업에만)
const MEETING_POLL_MS = 5000
let meetingTimer = null

function scheduleMeetingPoll() {
  clearTimeout(meetingTimer)
  meetingTimer = setTimeout(pollMeeting, MEETING_POLL_MS)
}

async function pollMeeting() {
  if (document.visibilityState === 'visible' && !busy.value && meeting.value) {
    try {
      const m = await fetchMeeting(share, tokens.value.participantToken)
      if (!busy.value) {
        meeting.value = m
        if (tokens.value.participantToken && !m.myParticipantId) {
          // 주최자가 나를 뺐다: 이 브라우저의 참여자 토큰은 더 쓸 수 없다 (load 와 같은 처리)
          tokens.value = saveTokens(share, { participantToken: null, participantId: null })
          clearJob()
        }
        if (m.latestRecommendationId && job.value?.jobId !== m.latestRecommendationId) {
          await refreshJob(m.latestRecommendationId)
        }
      }
    } catch {
      // 다음 차례에 다시
    }
  }
  scheduleMeetingPoll()
}

onMounted(scheduleMeetingPoll)
onBeforeUnmount(() => {
  clearJob()
  clearTimeout(meetingTimer)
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
          <BaseBadge v-else-if="!p.addedByHost" tone="neutral">링크로 참여</BaseBadge>
          <BaseBadge v-if="p.shareRoute">경로 공개</BaseBadge>
          <span class="muted">{{ p.hasLocation ? p.displayLocation : '출발지 없음' }} · 최대 {{ p.maxTravelMinutes }}분
            <template v-if="p.preference !== 'OPTIMAL'"> · {{ PREF_LABEL[p.preference] }}</template></span>
          <span v-if="isHost && !p.me" class="kick">
            <BaseButton v-if="p.addedByHost" variant="link" :disabled="busy" @click="startHostEdit(p)">고치기</BaseButton>
            <BaseButton variant="link" :disabled="busy" @click="kick(p)">빼기</BaseButton>
          </span>
        </li>
        <li v-if="!meeting.participants.length" class="muted">
          {{ isHost ? '아래에서 참여자를 추가해 주세요.' : '아직 아무도 참여하지 않았어요.' }}
        </li>
      </ul>
    </BasePanel>

    <BasePanel v-if="showForm" as="form" :title="formTitle" class="gap" @submit.prevent="submitForm">
      <p v-if="formMode === 'add'" class="muted small plain">
        함께할 사람의 이름과 출발지, 이동 조건을 직접 넣어 주세요. 출발지는 "○○역 근처"로만 보여요.
      </p>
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
      <label v-if="formMode === 'join'" class="consent">
        <input v-model="form.shareRoute" type="checkbox" />
        <span>
          내 이동 경로를 다른 참여자에게 보여 주기
          <span class="muted small">경로 선이 출발지 근처에서 시작해 대략적인 출발 위치가 드러날 수 있어요. 나중에 끌 수 있어요.</span>
        </span>
      </label>
      <div class="row">
        <BaseButton type="submit" variant="primary" :disabled="busy">
          {{ formMode === 'edit' ? '저장' : formMode === 'add' ? '추가하기' : '참여하기' }}
        </BaseButton>
        <BaseButton v-if="editing" variant="ghost" @click="cancelEdit">취소</BaseButton>
      </div>
    </BasePanel>
    <div v-if="me && !editing" class="row gap">
      <BaseButton variant="ghost" @click="startEdit">내 정보 고치기</BaseButton>
      <BaseButton variant="ghost" :disabled="busy" :aria-pressed="me.shareRoute" @click="toggleShareRoute">
        {{ me.shareRoute ? '내 경로 공개 끄기' : '내 경로 다른 참여자에게 공개' }}
      </BaseButton>
      <BaseButton variant="ghost" :disabled="busy" @click="leave">모임에서 나가기</BaseButton>
    </div>

    <!-- 링크 참여는 선택 (D-56). 공유 링크는 이 페이지 주소와 같다. 주최자 링크는 보여 주지 않는다 -->
    <BaseDisclosure v-if="isHost" summary="직접 입력하고 싶은 사람에게 링크 보내기 (선택)" class="gap">
      <p class="muted small plain">
        링크로 들어온 사람은 자기 출발지와 조건을 스스로 입력하고, 결과에서 후보에 투표할 수 있어요.
      </p>
      <ShareButton :text="inviteText" :url="shareUrl" label="카카오톡으로 초대" button-title="출발지 입력하기" />
      <FormField label="초대 링크" for="m-share-url">
        <CopyField id="m-share-url" :value="shareUrl" name="초대 링크" />
      </FormField>
    </BaseDisclosure>
    <div v-else class="gap invite">
      <FormField label="초대 링크 — 다른 사람도 직접 참여할 수 있어요" for="m-share-url">
        <CopyField id="m-share-url" :value="shareUrl" name="초대 링크" />
      </FormField>
      <ShareButton :text="inviteText" :url="shareUrl" label="카카오톡으로 초대" button-title="출발지 입력하기" />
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
      <BaseAlert v-if="recommendError" ref="recommendAlert" tone="error"
        title="추천을 시작하지 못했어요." class="recommend-error">{{ recommendError.message }}</BaseAlert>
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
      <BaseAlert v-if="confirmed" tone="info" class="confirmed"
        :title="`만날 곳: ${confirmed.stationName}${confirmed.fromLatestRecommendation ? '' : ' (이전 추천에서 확정)'}`">
        주최자가 {{ new Date(confirmed.confirmedAt).toLocaleString('ko-KR', { month: 'long', day: 'numeric', hour: 'numeric', minute: '2-digit' }) }}에 정했어요.
        <a :href="confirmedLink" target="_blank" rel="noopener noreferrer" class="confirmed-link"
           :aria-label="stationLabel(confirmed.stationName) + ' 카카오맵 길찾기 (새 창)'">카카오맵에서 길찾기</a>
      </BaseAlert>
      <p v-if="isHost && excluded.length" class="muted small plain">
        뺀 후보: {{ excluded.map((x) => x.name).join(', ') }}
        <BaseButton variant="link" :disabled="busy" @click="includeAll">다시 포함해서 추천</BaseButton>
      </p>
      <div v-if="resultShareText" class="result-share">
        <ShareButton :text="resultShareText" :url="shareUrl" variant="primary"
          :label="confirmed ? '만날 곳 카카오톡으로 알리기' : '후보 카카오톡으로 공유'"
          :button-title="confirmed ? '모임 보기' : '투표하러 가기'" />
      </div>
      <p v-if="pickState" class="muted small plain pick-hint">
        <template v-if="pickState.canVote">마음에 드는 곳에 "여기 좋아요"를 눌러 주세요. 한 곳만 고를 수 있어요.</template>
        <template v-else-if="pickState.canConfirm">
          링크로 참여한 사람은 후보에 투표할 수 있어요. 정해지면 "이곳으로 확정"을 눌러 모두에게 알려 주세요.
        </template>
        <template v-else>링크로 참여하면 후보에 투표할 수 있어요.</template>
        다른 사람의 표는 몇 초 안에 자동으로 보여요.
      </p>
      <RecommendationResults v-if="cards.length" :key="job.jobId" :cards="cards"
        :nearby-cards="job.result.nearbyRecommendations"
        :purpose="purposeText" :data-as-of="job.result.versions?.dataAsOf"
        :common-summary="job.result.commonSummary" shared-meeting :viewer-nickname="me?.nickname ?? null"
        :decision="pickState" @vote="vote" @unvote="unvote" @confirm="confirmPlace" @unconfirm="unconfirm"
        :can-exclude="isHost && pickable && !busy" @exclude="excludeAndRetry" @others="showOthers" />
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
  display: flex;
  gap: var(--space-3);
}
/* 터치 화면: 이름 옆 "고치기"·"빼기"(26×24px)를 손가락으로 누를 수 있는 크기로 */
@media (max-width: 600px) {
  .kick .btn {
    min-width: 44px;
    min-height: 44px;
  }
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
.recommend-error { margin-top: var(--space-3); }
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
.invite {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}
.result-share {
  display: flex;
  justify-content: flex-end;
}
.confirmed-link {
  margin-left: var(--space-2);
  font-weight: 600;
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
