<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { env } from '@/config/env'
import { loadKakaoMaps } from './loadKakaoMaps'
import TravelFlow from './TravelFlow.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'

const props = defineProps({
  card: { type: Object, required: true },
  cards: { type: Array, required: true },
  origins: { type: Object, required: true },
  sharedMeeting: { type: Boolean, default: false },
  viewerNickname: { type: String, default: null },
})
defineEmits(['select'])

const colors = ['#1d4ed8', '#be123c', '#047857', '#7e22ce', '#a34708', '#0e7490', '#9d174d', '#365314']
const labels = { BUS: '버스', SUBWAY: '지하철', WALKING: '도보', BUS_AND_SUBWAY: '버스·지하철', UNKNOWN: '수단 미확인' }
const container = ref(null)
const mapState = ref(env.kakaoMapAppKey ? 'loading' : 'unconfigured')
const activeRoute = ref(null)

let sdk
let map
let overlays = []
let polylines = []
let resizeObserver
let disposed = false

const validPoint = (point) => Number.isFinite(point?.lat) && Number.isFinite(point?.lng)
const pointKey = ({ lat, lng }) => lat + ',' + lng
/**
 * 참여자별 출발 표시와 경로 (D-42).
 * - 빠른 추천: 이 브라우저에서 넣은 실제 출발지 + 전체 구간
 * - 모임 FULL(본인, 주최자가 볼 때 주최자가 넣은 참여자): 첫 구간 시작점에 출발 표시 + 전체 구간
 * - 모임 TRANSIT_ONLY(그 밖): "○○역 근처"의 역 좌표에 출발 표시 + 탑승 구간. 집 근처 도보는 서버가 빼서 보낸다
 */
const routes = computed(() => props.card.participants.map((participant, index) => {
  const legs = participant.legs ?? []
  const partial = props.sharedMeeting && participant.routeScope !== 'FULL'
  const firstPoint = legs.flatMap((leg) => leg.points ?? []).find(validPoint)
  const near = validPoint(participant.nearPoint)
    ? { id: null, name: participant.originNear, lat: participant.nearPoint.lat, lng: participant.nearPoint.lng }
    : null
  const origin = !props.sharedMeeting
    ? props.origins[participant.nickname]
    : partial
      ? near
      : (firstPoint ? { id: null, name: participant.originNear, lat: firstPoint.lat, lng: firstPoint.lng } : near)
  const sameStation = (origin?.id && origin.id === props.card.candidateAreaId)
    || (props.sharedMeeting && participant.durationMinutes === 0)
  return {
    ...participant,
    origin,
    legs,
    partial,
    color: colors[index],
    sameStation,
    hasLine: legs.some((leg) => (leg.points?.filter(validPoint).length ?? 0) >= 2),
  }
}))

function clearMap() {
  overlays.forEach((overlay) => overlay.setMap(null))
  polylines.forEach(({ line }) => line.setMap(null))
  overlays = []
  polylines = []
}

function position(point) {
  return new sdk.LatLng(point.lat, point.lng)
}

function addLabel(point, label, color, destination) {
  const content = document.createElement('span')
  Object.assign(content.style, {
    display: 'block',
    padding: '3px 8px',
    border: '2px solid ' + color,
    borderRadius: '12px',
    backgroundColor: destination ? color : 'white',
    color: destination ? 'white' : '#172033',
    fontSize: '12px',
    fontWeight: '700',
    whiteSpace: 'nowrap',
  })
  content.textContent = label
  const pin = document.createElement('div')
  const dot = document.createElement('span')
  Object.assign(dot.style, {
    display: 'block',
    width: '10px',
    height: '10px',
    margin: '2px auto 0',
    border: '2px solid white',
    borderRadius: '50%',
    backgroundColor: color,
    boxShadow: '0 0 2px #1f2937',
  })
  pin.append(content, dot)
  overlays.push(new sdk.CustomOverlay({
    map,
    position: position(point),
    content: pin,
    yAnchor: 0.88,
    zIndex: destination ? 3 : 2,
  }))
}

function addLine(points, route, isGuide) {
  const line = new sdk.Polyline({
    map,
    path: points.map(position),
    strokeColor: route.color,
    strokeStyle: isGuide ? 'shortdash' : 'solid',
    strokeWeight: 4,
    strokeOpacity: 0.87,
  })
  polylines.push({ line, nickname: route.nickname })
}

function updateHighlight() {
  for (const { line, nickname } of polylines) {
    const shown = activeRoute.value === null || activeRoute.value === nickname
    line.setOptions({ strokeOpacity: shown ? 0.87 : 0.18, strokeWeight: shown ? 4 : 2 })
  }
}

function renderMap() {
  if (!map || !validPoint(props.card.arrivalPoint)) return
  const destination = props.card.arrivalPoint
  clearMap()
  const locations = new Map()
  locations.set(pointKey(destination), destination)
  const origins = new Map()

  for (const route of routes.value) {
    if (validPoint(route.origin)) {
      const key = pointKey(route.origin)
      locations.set(key, route.origin)
      const group = origins.get(key) ?? []
      group.push(route)
      origins.set(key, group)
    }
    if (route.sameStation) continue
    if (route.hasLine) {
      for (const leg of route.legs) {
        const points = leg.points?.filter(validPoint) ?? []
        if (points.length < 2) continue
        points.forEach((point) => locations.set(pointKey(point), point))
        addLine(points, route, false)
      }
      if (route.partial) {
        // 집 근처 도보는 빠져 있다: 역 근처 표시 → 첫 탑승 지점, 마지막 하차 지점 → 도착역을 점선으로 잇는다
        const all = route.legs.flatMap((leg) => leg.points?.filter(validPoint) ?? [])
        if (validPoint(route.origin)) addLine([route.origin, all[0]], route, true)
        addLine([all[all.length - 1], destination], route, true)
      }
    } else if (validPoint(route.origin) && pointKey(route.origin) !== pointKey(destination)) {
      addLine([route.origin, destination], route, true)
    }
  }

  for (const [key, group] of origins) {
    if (key === pointKey(destination)) continue
    const names = group.map((route) => route.nickname).join(' · ')
    addLabel(group[0].origin, '출발 ' + names + ' · ' + group[0].origin.name, group[0].color, false)
  }
  const atDestination = origins.get(pointKey(destination))?.map((route) => route.nickname) ?? []
  const sameStationNote = atDestination.length ? ' · 출발 ' + atDestination.join(' · ') : ''
  addLabel(destination, '도착 ' + props.card.displayName + sameStationNote, '#1f2937', true)

  updateHighlight()
  map.relayout()
  if (locations.size === 1) {
    map.setCenter(position(destination))
    map.setLevel(4)
  } else {
    const bounds = new sdk.LatLngBounds()
    for (const point of locations.values()) bounds.extend(position(point))
    map.setBounds(bounds, 54, 48, 36, 48)
  }
}

async function connect() {
  if (!env.kakaoMapAppKey) return
  mapState.value = 'loading'
  try {
    sdk = await loadKakaoMaps()
    if (disposed) return
    map = new sdk.Map(container.value, { center: position(props.card.arrivalPoint), level: 7 })
    resizeObserver = new ResizeObserver(() => map?.relayout())
    resizeObserver.observe(container.value)
    renderMap()
    mapState.value = 'ready'
  } catch {
    if (!disposed) mapState.value = 'failed'
  }
}

function toggleRoute(nickname) {
  activeRoute.value = activeRoute.value === nickname ? null : nickname
}

watch([() => props.card, routes], () => {
  activeRoute.value = null
  renderMap()
})
watch(activeRoute, updateHighlight)
onMounted(connect)
onBeforeUnmount(() => {
  disposed = true
  resizeObserver?.disconnect()
  clearMap()
  map = undefined
})
</script>

<template>
  <BasePanel class="route-panel" title="참여자별 이동 경로" aria-label="참여자별 이동 지도">
    <template #subtitle>
      <p class="muted route-note">도착역 {{ card.displayName }}</p>
    </template>
    <template v-if="cards.length > 1" #actions>
      <ToggleGroup
        :model-value="card.candidateAreaId"
        label="지도에서 볼 후보"
        :options="cards.map((c) => ({ value: c.candidateAreaId, label: `${c.rank}. ${c.displayName}` }))"
        @update:model-value="$emit('select', $event)"
      />
    </template>

    <div v-if="env.kakaoMapAppKey" class="map-frame">
      <div ref="container" class="map" aria-label="카카오 지도"></div>
      <p v-if="mapState === 'loading'" class="map-message" role="status">지도 불러오는 중…</p>
      <div v-else-if="mapState === 'failed'" class="map-message" role="status">
        <p>지도를 불러오지 못했어요. 카카오맵 JavaScript 키와 사이트 도메인을 확인해 주세요.</p>
        <BaseButton @click="connect">다시 시도</BaseButton>
      </div>
    </div>
    <p v-else class="muted route-note">지도 표시에는 카카오맵 JavaScript 키 설정이 필요해요.</p>

    <p v-if="sharedMeeting" class="muted route-note">
      다른 참여자는 집 위치가 드러나지 않게 "○○역 근처"에 표시하고, 지하철·버스를 탄 구간만 그려요.
    </p>
    <p v-if="mapState === 'ready'" class="muted route-note">
      실선은 카카오에서 받은 경로 구간, 점선은 출발 표시·도착역과 이어 주는 위치 표시예요. 첫·마지막 도보 등이 빠질 수 있어요.
    </p>
    <ul class="route-list">
      <li v-for="(route, idx) in routes" :key="route.nickname">
        <button
          type="button"
          class="route-item"
          :style="{ '--route-color': route.color }"
          :aria-pressed="activeRoute === route.nickname"
          :disabled="mapState !== 'ready' || route.sameStation || (!route.hasLine && !validPoint(route.origin))"
          @click="toggleRoute(route.nickname)"
        >
          <span class="route-person">{{ route.nickname }}<template v-if="route.origin?.name || route.originNear"> · {{ route.origin?.name || route.originNear }}</template></span>
          <strong>{{ card.travel.estimated ? '약 ' : '' }}{{ route.durationMinutes }}분</strong>
          <span v-if="route.sameStation" class="muted">출발지가 도착역이에요.</span>
          <span v-else-if="route.legs.length" class="muted">
            {{ route.legs.map((leg) => labels[leg.mode] ?? labels.UNKNOWN).join(' → ') }}
            · 환승 {{ route.transferCount }}회<template v-if="route.partial"> · 집 근처 도보는 비공개</template>
          </span>
          <span v-else class="muted">교통수단 미확인 · 환승 {{ route.transferCount }}회</span>
          <span v-if="!route.withinLimit" class="muted">설정한 이동 조건 초과</span>
        </button>
        <TravelFlow
          v-if="!route.sameStation && !route.partial && route.legs.length"
          :participant="route"
          :estimated-mode="card.travel.estimated"
          :uid="'flow-' + card.candidateAreaId + '-' + idx"
        />
      </li>
    </ul>
    <p v-if="!card.travel.estimated && routes.some((route) => !route.partial && route.legs.length)" class="muted route-note">
      빗금 칸은 추정값이에요. 처음·끝 도보는 출발지·도착역과 승하차 지점의 직선거리로, 대기·기타는 총시간에서 나머지를 뺀 값이에요.
    </p>
  </BasePanel>
</template>

<style scoped>
.route-note { margin: 0; }
.route-note { font-size: 0.875rem; }
.map-frame { position: relative; }
.map {
  height: clamp(260px, 45vw, 440px);
  background: var(--color-surface);
  overflow: hidden;
  border-radius: 10px;
}
.map-message {
  position: absolute;
  inset: 0;
  margin: 0;
  display: grid;
  align-content: center;
  justify-items: center;
  padding: 16px;
  text-align: center;
}
.route-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr));
  gap: 14px 12px;
}
.route-item {
  font: inherit;
  color: inherit;
  padding: 6px 10px;
  background: transparent;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  cursor: pointer;
  width: 100%;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 4px 8px;
  text-align: left;
  border-inline-start: 5px solid var(--route-color);
  overflow-wrap: anywhere;
}
.route-item strong { white-space: nowrap; }
.route-item span.muted { grid-column: 1 / -1; font-size: 0.875rem; }
.route-item[aria-pressed='true'] { outline: 2px solid currentColor; outline-offset: -2px; }
.route-item:disabled { cursor: default; }
</style>

