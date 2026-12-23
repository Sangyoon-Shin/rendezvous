<script setup>
import { recommendationList } from "@/components/prototype/balanced.js"
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  cancelConfirmation,
  confirmCandidate,
  deleteMeeting,
  fetchMeeting,
  fetchMeetingRecommendation,
  joinMeeting,
  removeParticipant,
  startMeetingRecommendation,
  updateMeeting,
  updateParticipant,
  voteCandidate,
  withdrawVote,
} from '@/api/meetingApi'
import { fetchPurposes, interpretPurpose } from '@/api/prototypeApi'
import { fetchSchedule } from '@/api/scheduleApi'
import { claimParticipation } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
import { forgetMeeting, loadTokens, saveTokens, takeHostTokenFromHash } from '@/stores/meetingTokens'
import { directionsUrl, searchUrl, stationLabel } from '@/config/kakaoLinks'
import AppointmentSummary from '@/components/schedule/AppointmentSummary.vue'
import SchedulePanel from '@/components/schedule/SchedulePanel.vue'
import ConfirmedPlace from '@/components/meeting/ConfirmedPlace.vue'
import { splashShowing } from '@/components/app/introState'
import PlaceDecided from '@/components/meeting/PlaceDecided.vue'
import DeparturePanel from '@/components/departure/DeparturePanel.vue'
import FriendInvite from '@/components/meeting/FriendInvite.vue'
import HostStart from '@/components/meeting/HostStart.vue'
import FirstTip from '@/components/app/FirstTip.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import CopyField from '@/components/base/CopyField.vue'
import ShareButton from '@/components/base/ShareButton.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import OriginInput from '@/components/prototype/OriginInput.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import ConfettiBurst from '@/components/app/ConfettiBurst.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import PurposePicker from '@/components/prototype/PurposePicker.vue'
import { OTHER_PURPOSE, OTHER_PURPOSE_FALLBACK } from '@/config/purposes'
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
const CONDITIONS = [
  { key: 'maxTransfers', label: '환승', options: TRANSFER_OPTIONS },
  { key: 'maxWalkingMinutes', label: '도보', options: WALK_OPTIONS },
  { key: 'preference', label: '선호', options: PREFERENCE_OPTIONS },
]
const PREF_LABEL = Object.fromEntries(PREFERENCE_OPTIONS.map((o) => [o.value, o.label]))

const auth = useAuthStore()
// 방장: 서버가 판단한 값(회원 방장은 로그인으로) + 예전 방식 모임의 주최자 토큰 (001-member research R5)
const isHost = computed(() => Boolean(meeting.value?.host) || Boolean(tokens.value.hostToken))
const me = computed(() => meeting.value?.participants.find((p) => p.me) ?? null)
/**
 * 양식이 하는 일 (D-56 → 12-21 상윤: 방장도 참여자처럼 직접 참여하고, 다른 사람을 대신 추가하는 기능은 화면에서 뺐다).
 * - null: 누구든 "참여하기" (방장 포함, 아직 참여 안 했을 때)
 * - { kind: 'self' }: 내 정보 고치기 (링크로 참여한 본인)
 * - { kind: 'host', id, nickname }: 주최자가 추가한 사람 고치기
 */
const target = ref(null)
const editing = computed(() => target.value !== null)
const form = ref(emptyForm())
const formMode = computed(() => (target.value ? 'edit' : 'join'))
const formTitle = computed(() => (target.value?.kind === 'host' ? `${target.value.nickname} 정보 수정`
  : target.value ? '내 정보 수정' : '참여하기'))
const showForm = computed(() => editing.value || !me.value)
// 로그인은 고르는 화면 없이 참여 창 안의 링크로만 권한다 (D-93). 돌아오면 참여 창을 다시 연다
const showLoginLink = computed(() => formMode.value === 'join' && !isHost.value && auth.checked && !auth.loggedIn)
const loginHref = computed(() => auth.loginUrl(`${route.path}?join=1`))
// 로그인 회원이 참여할 때 이름 칸을 닉네임으로 채워 둔다 (바꿀 수 있음, US3-3)
watch(() => [auth.me, formMode.value], () => {
  if (auth.me && formMode.value === 'join' && !form.value.nickname) form.value.nickname = auth.me.nickname
}, { immediate: true })
// 이 브라우저의 비회원 참여를 로그인한 계정에 연결할지 (spec Edge Cases)
const claimDismissed = ref(false)
const showClaim = computed(() => auth.loggedIn && Boolean(tokens.value.participantToken) && Boolean(meeting.value?.myParticipantId)
  && !meeting.value?.memberParticipant && !claimDismissed.value)
const claim = () =>
  act(async () => {
    await claimParticipation(share, tokens.value.participantToken)
    await load()
  })

// 모임 참여 창의 기본 최대 이동 시간 (12-22 상윤: 45 → 120분). 빠른 추천은 45분 그대로 (D-52)
const MEETING_LIMIT = 120
// 환승 · 도보 · 선호는 버튼을 누르면 펼친다. 이미 정해 둔 조건이 있으면 처음부터 보인다
const moreOpen = ref(false)
function emptyForm() {
  return { nickname: '', origin: null, maxTravelMinutes: MEETING_LIMIT, maxTransfers: null, maxWalkingMinutes: null, preference: 'OPTIMAL',
    shareRoute: true }
}

const schedulePanel = ref(null)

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
    let r
    try {
      r = await joinMeeting(share, payload(form.value, false))
    } catch (e) {
      // 다른 기기에서 이미 이 계정으로 참여함: 기존 참여자로 들어간다 (US3-5)
      if (e.code === 'ALREADY_JOINED_AS_MEMBER') return load()
      throw e
    }
    tokens.value = saveTokens(share, { participantToken: r.participantToken, participantId: r.participant.id })
    clearJob()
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

const submitForm = () => (formMode.value === 'edit' ? saveEdit() : join())

// 12-19 개편(ufree 참고): 참여 · 고치기는 두 단계 창 — ① 어디에서 출발하나요 ② 이름 · 이동 조건
const formOpen = ref(false)
const step = ref('origin')
const joinedParty = ref(false)
const modalOpen = computed(() => showForm.value && (formOpen.value || editing.value))
const stepTitle = computed(() => (step.value === 'origin'
  ? (editing.value ? '출발지를 바꿀까요?' : '어디에서 출발하시나요?')
  : editing.value ? formTitle.value : '마지막으로, 이름을 알려 주세요'))
function openForm() {
  moreOpen.value = false
  step.value = 'origin'
  error.value = null
  formOpen.value = true
}
function closeForm() {
  formOpen.value = false
  step.value = 'origin'
  if (editing.value) cancelEdit()
  if (starting.value) finishStart()
}
watch(editing, (v) => {
  if (!v) return
  step.value = 'origin'
  moreOpen.value = form.value.maxTransfers !== null || form.value.maxWalkingMinutes !== null || form.value.preference !== 'OPTIMAL'
})
async function submitStep() {
  const wasJoin = formMode.value === 'join'
  await submitForm()
  if (error.value) return
  formOpen.value = false
  step.value = 'origin'
  if (!wasJoin) return
  if (starting.value) await nextStart()
  else joinedParty.value = true
}

// ------------------------------------------------------------ 만든 직후 방장: 출발지 → 되는 시간 → 링크 공유 (D-92)
/** null | 'origin' | 'time' | 'share'. 주소의 ?start=1 로 시작하고, 끝나거나 닫으면 주소에서 지운다 */
const starting = ref(null)
const startDates = ref([])

async function beginStart() {
  if (!meeting.value) return
  if (route.query.start && isHost.value) {
    if (me.value) return nextStart()
    starting.value = 'origin'
    openForm()
  } else if (route.query.join) {
    clearQuery()
    if (!me.value) openForm()
  }
}

/** 출발지를 넣은 뒤: 함께 시간을 정하는 모임이고 아직 안 칠했으면 시간, 아니면 공유 */
async function nextStart() {
  let s = null
  try {
    s = await fetchSchedule(share, tokens.value.participantToken)
  } catch {
    // 시간은 아래 "만날 시간"에서도 칠할 수 있어 공유로 넘어간다
  }
  const canPaint = s?.mode === 'POLL' && !s.confirmedTime && !Object.keys(s.myAvailability ?? {}).length
  startDates.value = s?.candidateDates ?? []
  starting.value = me.value && canPaint ? 'time' : 'share'
}

async function timeSaved() {
  starting.value = 'share'
  await load()
}

function skipOrigin() {
  formOpen.value = false
  starting.value = 'share'
}

function clearQuery() {
  if (Object.keys(route.query).length) router.replace({ path: route.path })
}

function finishStart() {
  starting.value = null
  clearQuery()
}
// 함께 정한 시간이 확정되면 참여가 끝난 것. 방장이 처음부터 정한 모임은 확정돼 있어도 아직 초대해야 한다
const linkOpen = ref(false)
const inviteDone = computed(() => meeting.value?.schedule?.mode === 'POLL' && Boolean(meeting.value.schedule.confirmedTime))
// 같이 시간을 정하는 중일 때만 시간 칠하기로 안내한다
const canPaintTime = computed(() => meeting.value?.schedule?.mode === 'POLL' && !meeting.value.schedule.confirmedTime)
function goSchedule() {
  joinedParty.value = false
  schedulePanel.value?.openPaint()
}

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

// 모임 목적 바꾸기 (주최자, R-39). 모임에는 직접 입력의 해석 결과만 저장한다 (D-40).
const purposeEditing = ref(false)
const purposes = ref([])
const purposeForm = ref({ purpose: 'DINING_MEAL', text: '' })

async function startPurposeEdit() {
  const m = meeting.value
  purposeForm.value = { purpose: m.customPurpose ? OTHER_PURPOSE : m.subpurposeCode, text: '' }
  purposeEditing.value = true
  if (!purposes.value.length) {
    try {
      purposes.value = await fetchPurposes()
    } catch (e) {
      error.value = e
    }
  }
}

const savePurpose = () =>
  act(async () => {
    const f = purposeForm.value
    const current = meeting.value.customPurpose
    let subpurposeCode = f.purpose
    let customPurpose = null
    if (f.purpose === OTHER_PURPOSE) {
      const text = f.text.trim()
      if (text) {
        const i = await interpretPurpose(text, OTHER_PURPOSE_FALLBACK)
        subpurposeCode = i.purpose ?? OTHER_PURPOSE_FALLBACK
        customPurpose = { themeCode: i.themeCode, keyword: i.keyword, source: i.source }
      } else if (current) {
        subpurposeCode = meeting.value.subpurposeCode
        customPurpose = { themeCode: current.themeCode, keyword: current.keyword, source: current.source }
      } else {
        return
      }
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
const list = computed(() => recommendationList(job.value?.result))
const cards = computed(() => list.value.cards)
// 카카오 경로 한도가 차서 예상 시간으로 추천한 결과 (D-109, D-110)
const estimatedNotice = computed(() => job.value?.result?.warnings?.find((w) => w.code === 'TRAVEL_ESTIMATED')?.message)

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
// 장소를 확정한 추천 뒤 참여자가 바뀌었으면 (서버가 확정 추천의 입력과 지금 참여자를 비교)
const changedText = computed(() => {
  const c = confirmed.value?.changedSince
  if (!c) return ''
  const parts = []
  if (c.joined.length) parts.push(`${c.joined.join(', ')}님이 들어왔어요`)
  if (c.changed.length) parts.push(`${c.changed.join(', ')}님이 출발지나 조건을 바꿨어요`)
  if (c.left) parts.push(`${c.left}명이 나갔어요`)
  return `장소를 정한 뒤 ${parts.join(', ')}.`
})
// 시간 정하는 방식이 있는 모임은 시간 확정 뒤에만 장소 추천 (W-5 FR-025)
const timeBlocked = computed(() => Boolean(meeting.value?.schedule?.mode) && !meeting.value.schedule.confirmedTime)

function addExcluded(list) {
  for (const c of list) {
    if (!excluded.value.some((x) => x.id === c.candidateAreaId)) excluded.value.push({ id: c.candidateAreaId, name: c.displayName })
  }
}
const excludeAndRetry = (card) => {
  addExcluded([card])
  return recommend(true)
}
const showOthers = (visible) => {
  addExcluded(visible)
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
    return `[${meetingName.value}] 만날 곳은 ${confirmed.value.arrivalPoint?.walkCourse ? confirmed.value.stationName : stationLabel(confirmed.value.stationName)}으로 정했어요. 길찾기와 각자 이동시간은 링크에서 볼 수 있어요.`
  }
  if (!cards.value.length) return ''
  return `[${meetingName.value}] 추천 후보: ${cards.value.map((c) => c.displayName).join(', ')}. 마음에 드는 곳에 투표해 주세요.`
})
// 확정한 곳의 좌표: 서버가 준 값, 없으면 지금 결과 카드의 값. 길찾기는 좌표가 있으면 그 지점으로, 없으면 이름으로 검색
const confirmedPoint = computed(() => {
  const c = confirmed.value
  if (!c) return null
  if (c.arrivalPoint) return c.arrivalPoint
  const all = [...cards.value, ...(job.value?.result?.recommendations ?? []), ...(job.value?.result?.nearbyRecommendations ?? [])]
  return (c.fromLatestRecommendation && all.find((x) => x.candidateAreaId === c.stationGroupId)?.arrivalPoint) || null
})
const confirmedLink = computed(() => {
  const c = confirmed.value
  const p = confirmedPoint.value
  if (!c) return null
  return p ? directionsUrl(c.stationName, p.lat, p.lng, !p.walkCourse) : searchUrl(c.stationName)
})
// 만날 곳을 정했으면 후보는 접어 둔다. 새로 추천받은 뒤에는 다시 골라야 하니 펼친다
const candidatesOpen = ref(false)
const folded = computed(() => Boolean(confirmed.value?.fromLatestRecommendation) && !candidatesOpen.value)

// 확정된 순간 폭죽과 약속 카드 (링크를 받은 사람은 참여하지 않았어도 누구나, 확정마다 한 번). 지난 약속을 열 때는 뜨지 않는다
const decidedOpen = ref(false)
const ticket = ref(null)
const stampWaiting = ref(false)
const CELEBRATED = `rdv-celebrated:${share}`
const upcoming = computed(() => {
  const date = meeting.value?.schedule?.confirmedTime?.date
  if (date) return new Date(`${date}T23:59:59`) >= new Date()
  return Date.now() - new Date(confirmed.value?.confirmedAt) < 3 * 24 * 60 * 60 * 1000
})
function celebrated() {
  try {
    return localStorage.getItem(CELEBRATED)
  } catch {
    return null
  }
}
let lastCelebrated = null
watch(() => [confirmed.value?.confirmedAt, modalOpen.value || joinedParty.value || Boolean(starting.value) || splashShowing.value],
  ([at, otherModal], old) => {
    if (at !== old?.[0]) candidatesOpen.value = false
    if (!at) decidedOpen.value = stampWaiting.value = false
    if (!at || otherModal || !upcoming.value || at === lastCelebrated || at === celebrated()) return
    lastCelebrated = at
    try {
      localStorage.setItem(CELEBRATED, at)
    } catch {
      // 저장을 막은 브라우저에서는 이 화면을 연 동안만 기억한다
    }
    decidedOpen.value = stampWaiting.value = true
  }, { immediate: true })
// 창을 닫으면 맨 위 티켓으로 올라가고, 다 올라간 뒤에 랑이가 도장을 찍는다. 그 전까지 티켓의 도장은 숨겨 둔다
async function closeDecided() {
  decidedOpen.value = false
  window.scrollTo({ top: 0, behavior: 'smooth' })
  for (let i = 0; i < 30 && window.scrollY > 2; i++) await new Promise((r) => setTimeout(r, 50))
  stampWaiting.value = false
  ticket.value?.play()
}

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

onMounted(async () => {
  if (takeHostTokenFromHash(share)) tokens.value = loadTokens(share)
  await load()
  beginStart()
})
// 직접 입력 목적 (D-40): "고깃집 · 식사"처럼 업종을 앞에
const purposeText = computed(() => {
  const m = meeting.value
  if (!m) return ''
  return m.customPurpose?.themeLabel ? `${m.customPurpose.themeLabel} ${m.purposeLabel}` : m.purposeLabel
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
  <PageHeader :eyebrow="meeting ? purposeText + ' 모임' : '모임'" :title="meeting?.title || '모임'" />

  <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />

  <template v-if="meeting">
    <AppointmentSummary ref="ticket" :waiting="stampWaiting" :schedule="meeting.schedule" :place-name="confirmed?.stationName ?? ''"
      :people="meeting.participants.length" class="gap" />
    <!-- 정해진 뒤에는 약속이 먼저: 약속 카드 → 만날 곳 지도 → 나머지 (12-22) -->
    <ConfirmedPlace v-if="confirmed" :place="confirmed" :point="confirmedPoint" :link="confirmedLink" class="gap" :share-token="share"
      :token="tokens.participantToken || tokens.hostToken" :member="Boolean(me) || isHost" :participants="meeting.participants"
      :viewer-nickname="me?.nickname ?? null" :purpose-code="meeting.subpurposeCode" :custom-purpose="meeting.customPurpose">
      <ShareButton :text="resultShareText" :url="shareUrl" variant="primary" label="카카오톡으로 알리기" button-title="모임 보기" />
    </ConfirmedPlace>
    <BaseAlert v-if="changedText" tone="warning" class="changed-since gap" :title="changedText">
      <template v-if="isHost && confirmed.fromLatestRecommendation">
        지금 장소는 바뀌기 전 참여자로 고른 곳이에요. 다시 추천받아 보세요. 확정한 장소는 다른 곳을 확정할 때까지 그대로예요.
        <BaseButton variant="primary" :disabled="busy || meeting.participants.length < 2 || timeBlocked" @click="recommend()">다시 추천받기</BaseButton>
      </template>
      <template v-else-if="isHost">새 추천 결과에서 장소를 다시 확정할 수 있어요.</template>
      <template v-else>방장에게 다시 추천받아 달라고 말해 보세요.</template>
    </BaseAlert>
    <!-- PC 는 두 칸(왼쪽 사람 · 초대 · 장소, 오른쪽 시간), 좁은 화면은 한 줄로 -->
    <div class="cols" :class="{ 'cols--two': meeting.schedule?.mode }">
    <div class="col">
    <BasePanel :title="`참여자 ${meeting.participants.length}명`" class="gap">
      <ul class="people">
        <li v-for="p in meeting.participants" :key="p.id">
          <strong>{{ p.nickname }}</strong>
          <span v-if="p.me" class="mine">{{ isHost ? '나, 방장' : '나' }}</span>
          <BaseBadge v-if="!p.shareRoute">경로 숨김</BaseBadge>
          <span class="muted">{{ p.hasLocation ? p.displayLocation : '출발지 없음' }}, 최대 {{ p.maxTravelMinutes }}분<template v-if="p.preference !== 'OPTIMAL'">, {{ PREF_LABEL[p.preference] }}</template></span>
          <span v-if="isHost && !p.me" class="kick">
            <BaseButton v-if="p.addedByHost" variant="link" :disabled="busy" @click="startHostEdit(p)">수정</BaseButton>
            <BaseButton variant="danger" :disabled="busy" @click="kick(p)">빼기</BaseButton>
          </span>
        </li>
        <li v-if="!meeting.participants.length" class="muted">
          아직 아무도 참여하지 않았어요.
        </li>
      </ul>
    </BasePanel>

    <BaseAlert v-if="showClaim" tone="info" class="gap" title="이 브라우저에서 한 참여를 내 계정에 연결할까요?">
      연결하면 다른 기기에서도 로그인만으로 내 정보를 수정할 수 있어요.
      <template #actions>
        <BaseButton variant="primary" :disabled="busy" @click="claim">연결하기</BaseButton>
        <BaseButton variant="ghost" @click="claimDismissed = true">괜찮아요</BaseButton>
      </template>
    </BaseAlert>

    <!-- 참여 시작 카드 (입력은 아래 두 단계 창에서) -->
    <FirstTip v-if="showForm && !editing && !isHost" tip="join" class="gap">출발역과 이름만 넣으면 참여돼요. 로그인하지 않아도 괜찮아요.</FirstTip>
    <section v-if="showForm && !editing" class="join-card gap">
      <RdvMascot mood="idle" holding="map" :size="72" />
      <div class="join-card__text">
        <strong>출발역을 알려 주세요</strong>
        <span>모두에게 편리한 중간 지점을 찾아 드릴게요</span>
      </div>
      <button type="button" class="join-card__btn" @click="openForm">
        <RdvIcon name="pin" :size="18" /> 참여하기
      </button>
    </section>

    <BaseModal :open="modalOpen" :title="stepTitle" @close="closeForm">
      <form class="steps" @submit.prevent="step === 'origin' ? (step = 'details') : submitStep()">
        <template v-if="step === 'origin'">
          <div class="steps__art"><RdvMascot mood="idle" holding="map" :size="96" /></div>
          <p class="steps__lead">{{ starting ? '모임을 만들었어요! 방장님부터 출발지를 알려 주세요.' : '모두에게 편리한 중간 지점을 추천해 드릴게요.' }}</p>
          <!-- 내 장소는 내가 참여 · 내 정보를 고칠 때만 (방장이 다른 사람을 넣거나 고칠 때는 숨김, 001-member US4) -->
          <OriginInput v-model="form.origin" input-id="m-origin" :show-saved="formMode === 'join' || target?.kind === 'self'" />
          <button type="submit" class="btn-big" :class="{ 'btn-big--wait': !form.origin && !editing }" :disabled="!form.origin && !editing">
            {{ form.origin || !editing ? '다음' : '출발지는 그대로 두기' }} <RdvIcon name="arrow" :size="20" :stroke="2.2" />
          </button>
          <p v-if="showLoginLink" class="steps__login">
            <a :href="loginHref">카카오로 로그인</a>하면 저장해 둔 출발지를 쓰고, 다른 기기에서도 고칠 수 있어요.
          </p>
          <button v-if="starting" type="button" class="steps__back" @click="skipOrigin">나중에 넣고 친구부터 초대하기</button>
        </template>
        <template v-else>
          <p v-if="form.origin" class="steps__picked"><RdvIcon name="pin" :size="16" /> {{ form.origin.label }}
            <button type="button" class="steps__change" @click="step = 'origin'">바꾸기</button></p>
          <FormField label="이름" for="m-name">
            <input id="m-name" v-model="form.nickname" type="text" maxlength="20" placeholder="이름을 입력하세요" />
          </FormField>
          <div class="steps__field">
            <span class="steps__label">최대 이동 시간</span>
            <div class="pills" role="radiogroup" aria-label="최대 이동 시간">
              <label v-for="o in LIMIT_OPTIONS" :key="o.value" class="pill" :data-on="form.maxTravelMinutes === o.value">
                <input v-model="form.maxTravelMinutes" type="radio" name="m-limit" :value="o.value" class="visually-hidden" />{{ o.label }}
              </label>
            </div>
          </div>
          <button v-if="!moreOpen" type="button" class="more-btn" @click="moreOpen = true">
            <RdvIcon name="sliders" :size="20" /> 조건 더 정하기 <span>환승, 도보, 선호</span>
          </button>
          <template v-else>
            <div v-for="c in CONDITIONS" :key="c.key" class="steps__field">
              <span class="steps__label">{{ c.label }}</span>
              <div class="pills" role="radiogroup" :aria-label="c.label">
                <label v-for="o in c.options" :key="String(o.value)" class="pill" :data-on="form[c.key] === o.value">
                  <input v-model="form[c.key]" type="radio" :name="'m-' + c.key" :value="o.value" class="visually-hidden" />{{ o.label }}
                </label>
              </div>
            </div>
          </template>
          <label v-if="formMode === 'join'" class="consent">
            <input v-model="form.shareRoute" type="checkbox" :true-value="false" :false-value="true" />
            <span><b>내 이동 경로 숨기기</b>숨기지 않으면 참여자에게 경로 선이 보여서, 출발 위치를 대략 알 수 있어요.</span>
          </label>
          <p v-if="error" class="steps__error" role="alert">{{ error.message }}</p>
          <button type="submit" class="btn-big" :disabled="busy">
            {{ busy ? '저장 중…' : formMode === 'edit' ? '저장하기' : '참여하기' }}
            <RdvIcon v-if="!busy" name="arrow" :size="20" :stroke="2.2" />
          </button>
          <button type="button" class="steps__back" @click="step = 'origin'"><RdvIcon name="arrow-left" :size="18" /> 출발지 다시 고르기</button>
        </template>
      </form>
    </BaseModal>

    <BaseModal :open="joinedParty" title="참여했어요!" @close="joinedParty = false">
      <div class="joined">
        <ConfettiBurst />
        <RdvMascot mood="cheer" :size="112" />
        <template v-if="canPaintTime">
          <p>이제 되는 시간을 칠하면, 다 같이 만날 시간과 장소를 찾아 드려요.</p>
          <button type="button" class="btn-big" @click="goSchedule"><RdvIcon name="calendar" :size="20" /> 되는 시간 칠하기</button>
        </template>
        <template v-else>
          <p>방장이 장소를 추천받으면 여기에서 투표할 수 있어요.</p>
          <button type="button" class="btn-big" @click="joinedParty = false">모임 화면 보기</button>
        </template>
      </div>
    </BaseModal>
    <PlaceDecided :open="decidedOpen" :schedule="meeting.schedule" :place-name="confirmed?.stationName ?? ''" :is-host="isHost"
      :share-text="resultShareText" :share-url="shareUrl" @close="closeDecided" />
    <HostStart :stage="starting" :participant-id="me?.id" :participant-token="tokens.participantToken" :candidate-dates="startDates"
      :share-url="shareUrl" :share-text="inviteText" @saved="timeSaved" @skip="starting = 'share'" @close="finishStart" />

    <!-- 초대는 링크가 기본 (D-94). 공유 링크는 이 페이지 주소와 같다. 함께 시간을 정해 확정했으면 접어 둔다 (D-87) -->
    <template v-if="isHost">
      <BasePanel v-if="!inviteDone" title="친구 초대하기" class="gap">
        <div class="invite">
          <FirstTip tip="invite">친구에게 링크를 보내 주세요. 두 명 이상 모이면 만날 곳을 추천받을 수 있어요.</FirstTip>
          <CopyField id="m-share-url" :value="shareUrl" name="초대 링크" />
          <ShareButton :text="inviteText" :url="shareUrl" label="카카오톡으로 초대" variant="primary" button-title="출발지 입력하기" />
          <FriendInvite v-if="auth.loggedIn" :share-token="share" :host-token="tokens.hostToken" />
        </div>
      </BasePanel>
      <CopyField v-else-if="linkOpen" id="m-share-url" class="gap" :value="shareUrl" name="초대 링크" />
    </template>
    <div v-if="(me || (isHost && inviteDone)) && !editing" class="row gap">
      <BaseButton v-if="isHost && inviteDone" variant="ghost" :aria-expanded="String(linkOpen)" @click="linkOpen = !linkOpen">
        {{ linkOpen ? '초대 링크 접기' : '초대 링크 보기' }}</BaseButton>
      <template v-if="me">
      <BaseButton variant="ghost" @click="startEdit">내 정보 수정</BaseButton>
      <BaseButton variant="ghost" :disabled="busy" @click="toggleShareRoute">
        {{ me.shareRoute ? '내 경로 숨기기' : '내 경로 보여 주기' }}
      </BaseButton>
      <BaseButton variant="ghost" :disabled="busy" @click="leave">모임에서 나가기</BaseButton>
      </template>
    </div>

    <div v-if="!isHost" class="gap invite">
      <FormField label="초대 링크" for="m-share-url">
        <CopyField id="m-share-url" :value="shareUrl" name="초대 링크" />
      </FormField>
      <ShareButton :text="inviteText" :url="shareUrl" label="카카오톡으로 초대" button-title="출발지 입력하기" />
    </div>

    </div>
    <div class="col">
    <SchedulePanel ref="schedulePanel" :share-token="share" :meeting="meeting" :is-host="isHost" :tokens="tokens" class="gap" @changed="load" />
    <DeparturePanel :share-token="share" :meeting="meeting" :is-host="isHost" :tokens="tokens"
      :place-name="confirmed?.stationName ?? ''" class="gap" />
    </div>

    <BasePanel v-if="isHost" title="만날 장소" class="gap col-place">
      <div class="row">
        <BaseButton variant="primary" :disabled="busy || meeting.participants.length < 2 || timeBlocked" @click="recommend">
          {{ job && !job.finishedAt ? '추천 진행 중…' : '추천 받기' }}
        </BaseButton>
        <BaseButton v-if="!purposeEditing" variant="ghost" :disabled="busy" @click="startPurposeEdit">모임 목적 바꾸기</BaseButton>
        <BaseButton variant="danger" class="push" :disabled="busy" @click="removeMeeting">모임 지우기</BaseButton>
      </div>
      <p v-if="meeting.participants.length < 2" class="muted small plain">참여자가 2명 이상이어야 추천할 수 있어요.</p>
      <p v-else-if="timeBlocked" class="muted small plain">먼저 위에서 만날 시간을 확정해 주세요.</p>

      <form v-if="purposeEditing" class="purpose-edit" aria-label="모임 목적 바꾸기" @submit.prevent="savePurpose">
        <fieldset>
          <legend>모임 목적</legend>
          <PurposePicker v-model="purposeForm.purpose" v-model:custom-text="purposeForm.text" name="edit-purpose"
            :purposes="purposes" :current-custom="meeting.customPurpose" />
        </fieldset>
        <div class="row">
          <BaseButton type="submit" variant="primary" :disabled="busy">{{ busy ? '저장 중…' : '목적 저장' }}</BaseButton>
          <BaseButton variant="ghost" :disabled="busy" @click="purposeEditing = false">취소</BaseButton>
        </div>
      </form>
      <BaseAlert v-if="recommendError" ref="recommendAlert" tone="error"
        title="추천을 시작하지 못했어요." class="recommend-error">{{ recommendError.message }}</BaseAlert>
    </BasePanel>
    </div>

    <section class="results">
      <RecommendationProgress v-if="progressItems.length" :items="progressItems" :started-at="startedAt" />
      <BaseAlert v-if="job?.finishedAt && purposeChanged" tone="warning" title="모임 목적이 바뀌었어요.">
        {{ isHost ? '아래 결과는 바꾸기 전 목적으로 찾은 거예요. 다시 추천받으면 바뀐 목적으로 찾아요.'
          : '아래 결과는 바꾸기 전 목적으로 찾은 거예요. 방장이 다시 추천받으면 바뀐 목적으로 찾아요.' }}
      </BaseAlert>
      <BaseAlert v-if="job?.stale" tone="warning" title="참여자 정보가 바뀌었어요.">
        {{ isHost ? '다시 추천받으면 바뀐 정보로 계산해요.' : '방장이 다시 추천받으면 바뀐 정보로 계산해요.' }}
      </BaseAlert>
      <BaseAlert v-if="job?.error" tone="error" :title="job.error.message" />
      <BaseAlert v-if="job?.notice" tone="neutral">{{ job.notice }}</BaseAlert>
      <BaseAlert v-if="job?.result?.noCandidateWithinLimits" tone="error" :title="job.result.noCandidateWithinLimits.message" />
      <p v-if="isHost && excluded.length" class="muted small plain">
        뺀 후보: {{ excluded.map((x) => x.name).join(', ') }}
        <BaseButton variant="link" :disabled="busy" @click="includeAll">다시 포함해서 추천</BaseButton>
      </p>
      <div v-if="resultShareText && !confirmed" class="result-share">
        <ShareButton :text="resultShareText" :url="shareUrl" variant="primary" label="후보 카카오톡으로 공유" button-title="투표하러 가기" />
      </div>
      <BaseButton v-if="cards.length && confirmed?.fromLatestRecommendation" :aria-expanded="String(!folded)" @click="candidatesOpen = !candidatesOpen">
        {{ folded ? '후보와 이동 경로 보기' : '후보 접기' }}</BaseButton>
      <BaseAlert v-if="estimatedNotice && cards.length && !folded" tone="warning" title="이동시간은 예상 시간이에요.">{{ estimatedNotice }}</BaseAlert>
      <RecommendationResults v-if="cards.length && !folded" :key="job.jobId" :cards="cards"
        :balanced="list.balanced"
        :purpose="purposeText" :purpose-code="job.result.subpurposeCode" :data-as-of="job.result.versions?.dataAsOf"
        shared-meeting :viewer-nickname="me?.nickname ?? null"
        :decision="pickState" @vote="vote" @unvote="unvote" @confirm="confirmPlace" @unconfirm="unconfirm"
        :can-exclude="isHost && pickable && !busy" @exclude="excludeAndRetry" @others="showOthers" />
    </section>
  </template>
</template>

<style scoped>
.mine { font-size: 13px; font-weight: 700; color: var(--color-brand-text); }
.gap {
  margin-bottom: var(--space-4);
}
.col { min-width: 0; }
.push { margin-left: auto; }
@media (min-width: 1024px) {
  .cols--two { display: grid; grid-template-columns: minmax(0, 5fr) minmax(0, 7fr); grid-template-rows: auto 1fr; gap: 0 var(--space-4); align-items: start; }
  .cols--two > :nth-child(2) { grid-column: 2; grid-row: 1 / 3; }
  .cols--two > .col-place { grid-column: 1; grid-row: 2; }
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
/* 터치 화면: 이름 옆 "수정"·"빼기"(26×24px)를 손가락으로 누를 수 있는 크기로 */
@media (max-width: 600px) {
  .kick .btn {
    min-width: 44px;
    min-height: 44px;
  }
}
.consent { display: flex; gap: 12px; align-items: flex-start; padding: 14px 16px; border: 1px solid var(--color-border-strong); border-radius: var(--radius-sm); font-size: 14px; line-height: 1.5; cursor: pointer; }
.consent input { flex: none; width: 22px; height: 22px; margin: 0; accent-color: var(--color-accent); }
.consent b { display: block; font-size: 15px; }
.more-btn { display: flex; align-items: center; justify-content: center; gap: 8px; width: 100%; min-height: 52px; border: 2px solid var(--color-accent); border-radius: var(--radius-sm); background: var(--color-surface); box-shadow: none; font-size: 16px; font-weight: 700; color: var(--color-accent-text); }
.more-btn:hover { background: var(--color-pick-band); }
.more-btn span { font-size: 14px; font-weight: 600; }
.recommend-error { margin-top: var(--space-3); }
.row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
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
.changed-since :deep(button) {
  margin-top: var(--space-2);
}
.results {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.join-card { display: flex; flex-wrap: wrap; align-items: center; gap: 14px; padding: 18px 20px; border-radius: var(--radius-lg); background: var(--color-surface); border: 1px solid var(--color-border); }
.join-card__text { flex: 1; display: grid; gap: 2px; min-width: 0; }
.join-card__text strong { font-size: 17px; }
.join-card__text span { font-size: 13px; color: var(--color-text-muted); }
.join-card__btn { flex: 1 1 100%; justify-content: center; display: inline-flex; align-items: center; gap: 6px; min-height: 48px; padding: 0 18px; border: 0; border-radius: var(--radius-sm); background: var(--color-primary); color: var(--color-on-primary); font-weight: 700; }
.steps { display: grid; gap: 14px; }
.steps__art { display: grid; place-items: center; }
.steps__lead { margin: -4px 0 4px; text-align: center; color: var(--color-text-muted); }
.steps__picked { margin: 0; display: flex; align-items: center; gap: 6px; padding: 12px 14px; border-radius: 14px; background: var(--color-fill); font-weight: 600; }
.steps__change { margin-left: auto; border: 0; background: none; padding: 0 4px; min-height: 0; font-size: 13px; color: var(--color-text-muted); text-decoration: underline; }
.steps__field { display: grid; gap: 8px; }
.steps__label { font-weight: 700; font-size: 14px; }
.steps__login { margin: 0; text-align: center; font-size: 13px; color: var(--color-text-muted); }
.steps__login a { color: inherit; font-weight: 700; text-decoration: underline; }
.steps__error { margin: 0; color: var(--color-bad); font-size: 14px; }
.steps__back { display: flex; align-items: center; justify-content: center; gap: 6px; border: 0; background: none; min-height: 44px; font-weight: 600; color: var(--color-text-muted); }
.pills { display: flex; flex-wrap: wrap; gap: 8px; }
.pill { display: inline-flex; align-items: center; min-height: 44px; padding: 0 14px; border-radius: var(--radius-sm); background: var(--color-fill); border: 2px solid transparent; font-size: 14px; font-weight: 600; cursor: pointer; }
.pill[data-on='true'] { background: var(--color-pick-band); border-color: var(--color-accent); color: var(--color-accent-text); font-weight: 700; }
.btn-big { display: flex; align-items: center; justify-content: center; gap: 8px; width: 100%; min-height: 56px; border: 0; border-radius: var(--radius-sm); background: var(--color-primary); color: var(--color-on-primary); font-size: 17px; font-weight: 700; box-shadow: none; }
.btn-big--wait, .btn-big:disabled { background: var(--color-fill); color: var(--color-text-subtle); opacity: 1; box-shadow: none; }
.joined { position: relative; display: grid; justify-items: center; gap: 12px; text-align: center; }
.joined p { margin: 0 0 8px; color: var(--color-text-muted); line-height: 1.6; }
@media (min-width: 768px) { .join-card__btn { flex: none; padding: 0 22px; } }
</style>
