import { defineStore } from 'pinia'
import {
  fetchPurposes,
  interpretPurpose,
  fetchRecommendationJob,
  fetchStations,
  startRecommendationJob,
} from '@/api/prototypeApi'
import { runRecommendationJob } from '@/api/recommendationJob'
import { OTHER_PURPOSE, OTHER_PURPOSE_FALLBACK } from '@/config/purposes'

// 진행 중인 조회를 멈추기 위한 표시 (새 요청이 오면 이전 조회를 그만둔다)
let currentToken = { cancelled: false }

const DRAFT_KEY = 'meetpoint.prototype.draft'
const DRAFT_VERSION = 2 // 2: 기본 최대 이동시간 120분 (D-111)
const OLD_DEFAULT_LIMIT = 45
export const MIN_PARTICIPANTS = 2
export const MAX_PARTICIPANTS = 8
export const DEFAULT_LIMIT = 120 // D-111: 모임 참여 창과 같은 기본값 (이전 45분, D-52)

function emptyParticipant(index) {
  return {
    nickname: `참여자${index + 1}`,
    origin: null,
    maxTravelMinutes: DEFAULT_LIMIT,
    maxTransfers: null,
    maxWalkingMinutes: null,
    preference: 'OPTIMAL',
  }
}

/**
 * 입력 초안은 이 브라우저에만 저장한다 (테스트 반복 입력 편의, D-24).
 * 출발지가 역이면 공개된 역 정보만 저장하고, 장소·주소 출발지는 저장하지 않는다 (명세서 15.2, D-25).
 */
function draftOrigin(origin) {
  return origin?.kind === 'STATION' ? origin : null
}

function loadDraft() {
  try {
    const raw = localStorage.getItem(DRAFT_KEY)
    if (!raw) return null
    const d = JSON.parse(raw)
    if (!Array.isArray(d.participants) || d.participants.length < MIN_PARTICIPANTS) return null
    d.participants = d.participants.map((p) => ({
      ...emptyParticipant(0),
      ...p,
      // 이전 초안의 45분은 고른 값이 아니라 예전 기본값일 때가 많아 새 기본값으로 바꾼다
      ...(d.version !== DRAFT_VERSION && Number(p.maxTravelMinutes) === OLD_DEFAULT_LIMIT && { maxTravelMinutes: DEFAULT_LIMIT }),
      origin: draftOrigin(p.origin),
      legacyStationId: p.origin ? undefined : p.stationId, // 이전 초안 형식 (역 id)
      stationId: undefined,
    }))
    return d
  } catch {
    return null
  }
}

function saveDraft(draft) {
  try {
    localStorage.setItem(DRAFT_KEY, JSON.stringify(draft))
  } catch {
    // 저장 공간을 못 쓰는 환경 (사생활 보호 모드 등) — 초안만 기억하지 않는다
  }
}

export const usePrototypeStore = defineStore('prototype', {
  state: () => {
    const draft = loadDraft()
    return {
      stations: [],
      purposes: [],
      optionsError: null,
      optionsLoading: false,
      purpose: draft?.purpose ?? 'DINING_MEAL',
      // 직접 입력 목적 (D-40). 초안 저장에 넣지 않는다 (이 화면 메모리에만)
      customPurposeText: '',
      interpretation: null,
      participants: draft?.participants ?? [emptyParticipant(0), emptyParticipant(1)],
      result: null,
      comparison: [],
      midpointGroup: null,
      submittedOrigins: {},
      evaluationContext: null,
      // D-57: 이번 추천에서 뺀 후보 [{ id, name }]. "추천 받기"로 새로 시작하면 비운다
      excluded: [],
      // 비동기 작업 진행 (명세서 14장): [{ label, status, stage, routesDone, routesTotal }]
      progress: [],
      startedAt: null,
      error: null,
      loading: false,
    }
  },
  getters: {
    stationById: (state) => Object.fromEntries(state.stations.map((s) => [s.id, s])),
    canAdd: (state) => state.participants.length < MAX_PARTICIPANTS,
    /**
     * 화면에 보여 줄 진행. 비교 모드에서는 두 작업을 하나로 합친다:
     * 중간 역 버전은 후보가 1곳이라 금방 끝나서, 따로 보여 주면 어느 결과가 중간 역인지 드러난다 (C7 블라인드 비교).
     */
    progressView: (state) => {
      if (state.progress.length < 2) return state.progress
      const order = ['QUEUED', 'ESTIMATING', 'ROUTING', 'PLACES', 'DONE']
      const slowest = state.progress.reduce((a, b) =>
        order.indexOf(a.stage ?? 'QUEUED') <= order.indexOf(b.stage ?? 'QUEUED') ? a : b)
      const sum = (key) => state.progress.reduce((n, item) => n + (item[key] ?? 0), 0)
      return [{
        label: '결과 1, 2',
        status: slowest.status,
        stage: slowest.stage,
        routesDone: sum('routesDone'),
        routesTotal: sum('routesTotal'),
      }]
    },
    canRemove: (state) => state.participants.length > MIN_PARTICIPANTS,
    /** 화면에서 바로 알려 줄 입력 문제. 비어 있으면 요청할 수 있다. */
    problems(state) {
      const out = []
      if (state.purpose === OTHER_PURPOSE && !state.customPurposeText.trim()) {
        out.push('AI에게 어떤 모임인지 말해 주세요.')
      }
      const names = new Set()
      state.participants.forEach((p, i) => {
        const label = p.nickname?.trim() || `${i + 1}번째 참여자`
        if (!p.nickname?.trim()) out.push(`${i + 1}번째 참여자의 이름을 적어 주세요.`)
        else if (names.has(p.nickname.trim())) out.push(`이름 "${p.nickname.trim()}"이 겹쳐요.`)
        names.add(p.nickname?.trim())
        if (!p.origin) out.push(`${label}님의 출발지를 검색해서 목록에서 골라 주세요.`)
      })
      return out
    },
  },
  actions: {
    async loadOptions() {
      if (this.stations.length && this.purposes.length) return
      this.optionsLoading = true
      this.optionsError = null
      try {
        const [stations, purposes] = await Promise.all([fetchStations(), fetchPurposes()])
        this.stations = stations
        this.purposes = purposes
        // 이전 형식 초안(역 id)을 역 출발지로 바꾼다. 목록에 없는 역이면 비운다
        const byId = Object.fromEntries(stations.map((s) => [s.id, s]))
        this.participants.forEach((p) => {
          const s = p.legacyStationId && byId[p.legacyStationId]
          if (s && !p.origin) {
            p.origin = { kind: 'STATION', label: s.name, detail: s.lines.join(', '), lat: s.lat, lng: s.lng,
              stationId: s.id, nearStation: s.name }
          }
          delete p.legacyStationId
        })
      } catch (e) {
        this.optionsError = e
      } finally {
        this.optionsLoading = false
      }
    },
    addParticipant() {
      if (this.canAdd) this.participants.push(emptyParticipant(this.participants.length))
    },
    removeParticipant(index) {
      if (this.canRemove) this.participants.splice(index, 1)
    },
    persist() {
      saveDraft({
        version: DRAFT_VERSION,
        purpose: this.purpose === OTHER_PURPOSE ? null : this.purpose,
        participants: this.participants.map((p) => ({ ...p, origin: draftOrigin(p.origin) })),
      })
    },
    /** 작업 하나를 돌리며 progress[index] 를 갱신한다. */
    runJob(request, midpoint, index, token) {
      return runRecommendationJob(
        () => startRecommendationJob(request, midpoint),
        fetchRecommendationJob,
        {
          token,
          onUpdate: (job) => {
            this.progress[index] = {
              ...this.progress[index],
              status: job.status,
              stage: job.progress?.stage ?? 'QUEUED',
              routesDone: job.progress?.routesDone ?? 0,
              routesTotal: job.progress?.routesTotal ?? 0,
            }
          },
        },
      )
    },
    /** D-57: 이 후보를 빼고 같은 조건으로 다시 */
    excludeAndRetry(card) {
      if (!this.excluded.some((x) => x.id === card.candidateAreaId)) {
        this.excluded.push({ id: card.candidateAreaId, name: card.displayName })
      }
      return this.recommend(false, true)
    },
    /** D-57: 지금 보이는 후보를 모두 빼고 다른 후보 보기 */
    showOthers(visible = this.result?.recommendations ?? []) {
      for (const c of visible) {
        if (!this.excluded.some((x) => x.id === c.candidateAreaId)) {
          this.excluded.push({ id: c.candidateAreaId, name: c.displayName })
        }
      }
      return this.recommend(false, true)
    },
    /** 뺀 후보를 다시 포함해서 */
    includeAll() {
      this.excluded = []
      return this.recommend(false, true)
    },
    async recommend(compare = false, keepExcluded = false) {
      if (this.problems.length) return
      if (!keepExcluded || compare) this.excluded = []
      this.persist()
      currentToken.cancelled = true
      const token = (currentToken = { cancelled: false })
      this.startedAt = Date.now()
      this.loading = true
      this.error = null
      this.result = null
      this.comparison = []
      this.midpointGroup = null
      this.evaluationContext = null
      this.progress = []
      this.interpretation = null
      try {
        const selection = this.purpose
        const custom = selection === OTHER_PURPOSE
        const purpose = custom ? OTHER_PURPOSE_FALLBACK : selection
        // "AI에게 말하기"를 선택했을 때만 해석하고 추천에는 해석 결과를 보낸다.
        const interpretation = custom ? await interpretPurpose(this.customPurposeText.trim(), purpose) : null
        if (token.cancelled) return
        this.interpretation = interpretation
        const request = {
          subpurposeCode: interpretation?.purpose ?? purpose,
          ...(interpretation && {
            customPurpose: {
              themeCode: interpretation.themeCode,
              keyword: interpretation.keyword,
              source: interpretation.source,
            },
          }),
          participants: this.participants.map((p) => ({
            nickname: p.nickname.trim(),
            origin: { label: p.origin.label, lat: p.origin.lat, lng: p.origin.lng },
            maxTravelMinutes: Number(p.maxTravelMinutes) || DEFAULT_LIMIT,
            maxTransfers: p.maxTransfers === null || p.maxTransfers === '' ? null : Number(p.maxTransfers),
            maxWalkingMinutes:
              p.maxWalkingMinutes === null || p.maxWalkingMinutes === '' ? null : Number(p.maxWalkingMinutes),
            preference: p.preference || 'OPTIMAL',
          })),
        }
        if (this.excluded.length) request.excludeStationIds = this.excluded.map((x) => x.id)
        // 지도 표시용 출발점: 이 브라우저 메모리에만 둔다 (저장·전송하지 않음)
        this.submittedOrigins = Object.fromEntries(
          this.participants.map((p) => [
            p.nickname.trim(),
            { id: p.origin.stationId ?? null, name: p.origin.label, lat: p.origin.lat, lng: p.origin.lng },
          ]),
        )
        const nearStation = Object.fromEntries(
          this.participants.map((p) => [p.nickname.trim(), p.origin.nearStation ?? null]),
        )
        if (compare) {
          this.evaluationContext = {
            subpurposeCode: request.subpurposeCode,
            participants: request.participants.map((p, index) => ({
              participantNumber: index + 1,
              // 평가 기록에는 주소·장소 이름 대신 가장 가까운 역 이름만 남긴다 (15.2)
              originStation: nearStation[p.nickname] ?? null,
              maxTravelMinutes: p.maxTravelMinutes,
              maxTransfers: p.maxTransfers,
            })),
          }
          const firstIsMidpoint = Math.random() < 0.5
          this.midpointGroup = firstIsMidpoint ? 0 : 1
          // 어느 쪽이 중간 역인지 드러나지 않게 진행 표시도 '결과 1·2'로만 부른다
          this.progress = [0, 1].map((i) => ({ label: `결과 ${i + 1}`, status: 'PENDING', stage: 'QUEUED' }))
          const settled = await Promise.allSettled(
            [firstIsMidpoint, !firstIsMidpoint].map((midpoint, i) => this.runJob(request, midpoint, i, token)),
          )
          if (token.cancelled) return
          this.comparison = settled
        } else {
          this.progress = [{ label: '추천', status: 'PENDING', stage: 'QUEUED' }]
          const result = await this.runJob(request, false, 0, token)
          if (token.cancelled) return
          this.result = result
        }
      } catch (e) {
        if (e?.code !== 'CANCELLED') this.error = e
      } finally {
        if (!token.cancelled) {
          this.loading = false
          this.progress = []
        }
      }
    },
  },
})
