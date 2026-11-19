import { defineStore } from 'pinia'
import { fetchPurposes, fetchStations, requestRecommendation } from '@/api/prototypeApi'

const DRAFT_KEY = 'meetpoint.prototype.draft'
export const MIN_PARTICIPANTS = 2
export const MAX_PARTICIPANTS = 8
export const DEFAULT_LIMIT = 60

function emptyParticipant(index) {
  return {
    nickname: `참여자${index + 1}`,
    origin: null,
    maxTravelMinutes: DEFAULT_LIMIT,
    maxTransfers: null,
    maxWalkingMinutes: null,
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
            p.origin = { kind: 'STATION', label: s.name, detail: s.lines.join(' · '), lat: s.lat, lng: s.lng,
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
        purpose: this.purpose,
        participants: this.participants.map((p) => ({ ...p, origin: draftOrigin(p.origin) })),
      })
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
            origin: { label: p.origin.label, lat: p.origin.lat, lng: p.origin.lng },
            maxTravelMinutes: Number(p.maxTravelMinutes) || DEFAULT_LIMIT,
            maxTransfers: p.maxTransfers === null || p.maxTransfers === '' ? null : Number(p.maxTransfers),
            maxWalkingMinutes:
              p.maxWalkingMinutes === null || p.maxWalkingMinutes === '' ? null : Number(p.maxWalkingMinutes),
          })),
        }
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
