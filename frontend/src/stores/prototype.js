import { defineStore } from 'pinia'
import { fetchPurposes, fetchStations, requestRecommendation } from '@/api/prototypeApi'

const DRAFT_KEY = 'meetpoint.prototype.draft'
export const MIN_PARTICIPANTS = 2
export const MAX_PARTICIPANTS = 8
export const DEFAULT_LIMIT = 60

function emptyParticipant(index) {
  return { nickname: `참여자${index + 1}`, stationId: '', maxTravelMinutes: DEFAULT_LIMIT, maxTransfers: null }
}

/** 입력 초안은 이 브라우저에만 저장한다 (테스트 반복 입력 편의). 출발역 id 만 있고 좌표는 없다. */
function loadDraft() {
  try {
    const raw = localStorage.getItem(DRAFT_KEY)
    if (!raw) return null
    const d = JSON.parse(raw)
    if (!Array.isArray(d.participants) || d.participants.length < MIN_PARTICIPANTS) return null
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
      participants: draft?.participants ?? [emptyParticipant(0), emptyParticipant(1)],
      result: null,
      comparison: [],
      midpointGroup: null,
      submittedOrigins: {},
      evaluationContext: null,
      error: null,
      loading: false,
    }
  },
  getters: {
    stationById: (state) => Object.fromEntries(state.stations.map((s) => [s.id, s])),
    canAdd: (state) => state.participants.length < MAX_PARTICIPANTS,
    canRemove: (state) => state.participants.length > MIN_PARTICIPANTS,
    /** 화면에서 바로 알려 줄 입력 문제. 비어 있으면 요청할 수 있다. */
    problems(state) {
      const out = []
      const names = new Set()
      state.participants.forEach((p, i) => {
        const label = p.nickname?.trim() || `${i + 1}번째 참여자`
        if (!p.nickname?.trim()) out.push(`${i + 1}번째 참여자의 이름을 적어 주세요.`)
        else if (names.has(p.nickname.trim())) out.push(`이름 "${p.nickname.trim()}"이 겹쳐요.`)
        names.add(p.nickname?.trim())
        if (!p.stationId) out.push(`${label}님의 출발역을 목록에서 골라 주세요.`)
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
        // 저장된 초안의 역이 더 이상 목록에 없으면 비운다
        const ids = new Set(stations.map((s) => s.id))
        this.participants.forEach((p) => {
          if (p.stationId && !ids.has(p.stationId)) p.stationId = ''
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
      saveDraft({ purpose: this.purpose, participants: this.participants })
    },
    async recommend(compare = false) {
      this.persist()
      this.loading = true
      this.error = null
      this.result = null
      this.comparison = []
      this.midpointGroup = null
      this.evaluationContext = null
      try {
        const request = {
          subpurposeCode: this.purpose,
          participants: this.participants.map((p) => ({
            nickname: p.nickname.trim(),
            originStationId: p.stationId,
            maxTravelMinutes: Number(p.maxTravelMinutes) || DEFAULT_LIMIT,
            maxTransfers: p.maxTransfers === null || p.maxTransfers === '' ? null : Number(p.maxTransfers),
          })),
        }
        this.submittedOrigins = Object.fromEntries(
          request.participants.map((p) => [p.nickname, this.stationById[p.originStationId]]),
        )
        if (compare) {
          this.evaluationContext = {
            subpurposeCode: request.subpurposeCode,
            participants: request.participants.map((p, index) => ({
              participantNumber: index + 1,
              originStation: this.submittedOrigins[p.nickname]?.name ?? null,
              maxTravelMinutes: p.maxTravelMinutes,
              maxTransfers: p.maxTransfers,
            })),
          }
          const firstIsMidpoint = Math.random() < 0.5
          this.midpointGroup = firstIsMidpoint ? 0 : 1
          this.comparison = await Promise.allSettled(
            [firstIsMidpoint, !firstIsMidpoint].map((midpoint) => requestRecommendation(request, midpoint)),
          )
        } else {
          this.result = await requestRecommendation(request)
        }
      } catch (e) {
        this.error = e
      } finally {
        this.loading = false
      }
    },
  },
})
