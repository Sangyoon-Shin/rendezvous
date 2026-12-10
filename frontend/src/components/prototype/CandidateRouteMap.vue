<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { env } from '@/config/env'
import { loadKakaoMaps } from './loadKakaoMaps'
import { MODE_STYLES, modeStyle, personColor } from './routeColors'
import { arrivalLabel, arrivalNote } from './arrival'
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
  /** 카드에서 근처 검색한 결과 { query, places } (R-44). 있으면 번호 표시하고 그 주변으로 확대 */
  places: { type: Object, default: null },
})
defineEmits(['select'])

const legendModes = ['SUBWAY', 'BUS', 'WALKING'].map((mode) => ({ mode, ...MODE_STYLES[mode] }))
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
const PLACE_COLOR = '#d9480f'
const placePoints = computed(() => (props.places?.places ?? [])
  .map((place, i) => ({ ...place, number: i + 1 }))
  .filter(validPoint))
const pointKey = ({ lat, lng }) => lat + ',' + lng
/**
 * 참여자별 출발 표시와 경로 (D-35, D-59).
 * - 빠른 추천: 이 브라우저에서 넣은 실제 출발지 + 전체 구간
 * - 모임 FULL(본인, 경로 공개에 동의한 참여자, 주최자가 볼 때 주최자가 넣은 참여자): 첫 구간 시작점에 "○○ 출발" + 전체 구간
 * - 모임 TRANSIT_ONLY(그 밖, 모임 구성원이 볼 때): "○○역 근처"의 역 좌표에 출발 표시 + 탑승 구간. 집 근처 도보는 서버가 빼서 보낸다
 * - 구간 없음(null, 공유 링크만 가진 사람): 상세 경로 비공개
 */
const routes = computed(() => props.card.participants.map((participant, index) => {
  const privateRoute = props.sharedMeeting && !Array.isArray(participant.legs)
  const partial = props.sharedMeeting && participant.routeScope === 'TRANSIT_ONLY'
  const legs = privateRoute ? [] : (participant.legs ?? [])
  const firstPoint = legs.flatMap((leg) => leg.points?.filter(validPoint) ?? [])[0] ?? null
  const near = validPoint(participant.nearPoint)
    ? { id: null, name: participant.originNear, lat: participant.nearPoint.lat, lng: participant.nearPoint.lng }
    : null
  // 공유 모임 FULL 은 origin 없이 경로 첫 지점에 이름표만 단다 (출발 좌표를 받지 않음)
  const origin = !props.sharedMeeting ? props.origins[participant.nickname] : partial ? near : null
  const sameStation = props.card.arrivalPoint?.kind === 'STATION'
    && ((origin?.id && origin.id === props.card.candidateAreaId)
      || (props.sharedMeeting && participant.durationMinutes === 0))
  return {
    ...participant,
    origin,
    legs,
    privateRoute,
    partial,
    mine: props.sharedMeeting && participant.nickname === props.viewerNickname,
    color: personColor(index),
    sameStation,
    firstPoint,
    hasLine: legs.some((leg) => (leg.points?.filter(validPoint).length ?? 0) >= 2),
  }
}))

function clearMap() {
  overlays.forEach((overlay) => overlay.setMap(null))
  polylines.forEach(({ line }) => line.setMap(null))
  overlays = []
  polylines = []
}

/** 검색한 가게: 번호 원. 누르면 이름이 펼쳐진다. */
function addPlaceMarker(place) {
  const content = document.createElement('button')
  content.type = 'button'
  content.title = place.name
  content.setAttribute('aria-label', place.number + '. ' + place.name)
  Object.assign(content.style, {
    display: 'block',
    minWidth: '22px',
    height: '22px',
    padding: '0 6px',
    border: '2px solid white',
    borderRadius: '11px',
    backgroundColor: PLACE_COLOR,
    color: 'white',
    font: '700 12px/18px sans-serif',
    whiteSpace: 'nowrap',
    boxShadow: '0 0 3px rgba(0,0,0,0.5)',
    cursor: 'pointer',
  })
  content.textContent = String(place.number)
  let open = false
  content.addEventListener('click', () => {
    open = !open
    content.textContent = open ? place.number + '. ' + place.name : String(place.number)
    overlay.setZIndex(open ? 5 : 4)
  })
  const overlay = new sdk.CustomOverlay({ map, position: position(place), content, yAnchor: 0.5, zIndex: 4 })
  overlays.push(overlay)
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

// 선 두 겹: 바깥 테두리 = 사람 색, 안쪽 = 수단 색(도보는 점선). 강조 때 굵기·투명도를 바꾼다.
const LINE = {
  casing: { on: { strokeWeight: 9, strokeOpacity: 0.55 }, off: { strokeWeight: 5, strokeOpacity: 0.08 } },
  main: { on: { strokeWeight: 5, strokeOpacity: 0.95 }, off: { strokeWeight: 3, strokeOpacity: 0.2 } },
  guide: { on: { strokeWeight: 3, strokeOpacity: 0.8 }, off: { strokeWeight: 2, strokeOpacity: 0.15 } },
}

function addLegLine(points, route, mode) {
  const path = points.map(position)
  const style = modeStyle(mode)
  const casing = new sdk.Polyline({ map, path, strokeColor: route.color, strokeStyle: 'solid', ...LINE.casing.on })
  const main = new sdk.Polyline({
    map, path, strokeColor: style.color, strokeStyle: style.dashed ? 'shortdash' : 'solid', ...LINE.main.on,
  })
  polylines.push({ line: casing, nickname: route.nickname, kind: 'casing' }, { line: main, nickname: route.nickname, kind: 'main' })
}

/** 구간 좌표가 없을 때 출발지와 도착역을 잇는 위치 표시 (사람 색 점선). */
function addGuideLine(points, route) {
  const line = new sdk.Polyline({
    map, path: points.map(position), strokeColor: route.color, strokeStyle: 'shortdash', ...LINE.guide.on,
  })
  polylines.push({ line, nickname: route.nickname, kind: 'guide' })
}

function updateHighlight() {
  for (const { line, nickname, kind } of polylines) {
    const shown = activeRoute.value === null || activeRoute.value === nickname
    line.setOptions(shown ? LINE[kind].on : LINE[kind].off)
    line.setZIndex(shown && activeRoute.value !== null ? 2 : 1)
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
        addLegLine(points, route, leg.mode)
      }
      // 공유 모임은 출발 좌표를 받지 않으므로 경로의 첫 지점에 이름만 표시
      if (!validPoint(route.origin) && route.firstPoint) {
        addLabel(route.firstPoint, (route.mine ? '나 · ' : '') + route.nickname + ' 출발', route.color, false)
      }
      if (route.partial) {
        // 집 근처 도보는 빠져 있다: 역 근처 표시 → 첫 탑승 지점, 마지막 하차 지점 → 도착역을 점선으로 잇는다
        const all = route.legs.flatMap((leg) => leg.points?.filter(validPoint) ?? [])
        if (validPoint(route.origin) && all.length) addGuideLine([route.origin, all[0]], route)
        if (all.length) addGuideLine([all[all.length - 1], destination], route)
      }
    } else if (validPoint(route.origin) && pointKey(route.origin) !== pointKey(destination)) {
      addGuideLine([route.origin, destination], route)
    }
  }

  for (const [key, group] of origins) {
    if (key === pointKey(destination)) continue
    const names = group.map((route) => route.nickname).join(' · ')
    addLabel(group[0].origin, '출발 ' + names + ' · ' + group[0].origin.name, group[0].color, false)
  }
  const atDestination = origins.get(pointKey(destination))?.map((route) => route.nickname) ?? []
  const sameStationNote = atDestination.length ? ' · 출발 ' + atDestination.join(' · ') : ''
  addLabel(destination, '도착 ' + arrivalLabel(props.card) + sameStationNote, '#1f2937', true)
  placePoints.value.forEach(addPlaceMarker)

  updateHighlight()
  map.relayout()
  if (placePoints.value.length) {
    // 검색한 가게가 있으면 도착점과 가게 주변으로 확대 (반경 500m)
    const bounds = new sdk.LatLngBounds()
    bounds.extend(position(destination))
    for (const place of placePoints.value) bounds.extend(position(place))
    map.setBounds(bounds, 40, 40, 40, 40)
  } else if (locations.size === 1) {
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
watch(() => props.places, renderMap)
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
      <p class="muted route-note">도착 {{ arrivalLabel(card) }}</p>
      <p v-if="!card.arrivalPoint.walkCourse && arrivalNote(card)" class="muted route-note">{{ arrivalNote(card) }}</p>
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

    <p v-if="mapState === 'ready' && placePoints.length" class="muted route-note place-note">
      <span class="place-dot" aria-hidden="true"></span>
      “{{ places.query }}” 검색 결과 {{ placePoints.length }}곳을 카드 목록과 같은 번호로 표시했어요. 번호를 누르면 이름이 보여요.
    </p>
    <div v-if="mapState === 'ready'" class="legend" aria-label="지도 범례">
      <span v-for="m in legendModes" :key="m.mode" class="legend__item">
        <svg width="28" height="10" aria-hidden="true">
          <line x1="2" y1="5" x2="26" y2="5" :stroke="m.color" stroke-width="4"
                :stroke-dasharray="m.dashed ? '4 3' : null" stroke-linecap="round" />
        </svg>
        {{ m.label }}
      </span>
      <span class="legend__item">
        <svg width="28" height="12" aria-hidden="true">
          <line x1="3" y1="6" x2="25" y2="6" stroke="currentColor" stroke-opacity="0.45" stroke-width="9" stroke-linecap="round" />
          <line x1="3" y1="6" x2="25" y2="6" :stroke="legendModes[0].color" stroke-width="4" stroke-linecap="round" />
        </svg>
        바깥 테두리 색 = 사람
      </span>
    </div>
    <p v-if="sharedMeeting" class="muted route-note">
      공유 모임에서는 본인과 <strong>경로 공개에 동의한 참여자</strong>의 전체 경로가 보여요.
      다른 참여자는 집 위치가 드러나지 않게 "○○역 근처"에 표시하고, 지하철·버스를 탄 구간만 그려요.
    </p>
    <p v-if="mapState === 'ready'" class="muted route-note">
      선은 카카오에서 받은 경로 구간이에요. 첫·마지막 도보 등이 지도에서 빠질 수 있어요.
      사람 색 점선은 출발 표시·도착역과 이어 주는 위치 표시예요.
    </p>
    <p class="muted route-note">참여자를 누르면 이동 구간을 펼쳐 볼 수 있어요.</p>
    <ul class="route-list">
      <li v-for="(route, idx) in routes" :key="route.nickname">
        <button
          type="button"
          class="route-item"
          :style="{ '--route-color': route.color }"
          :aria-expanded="route.legs.length && !route.sameStation ? activeRoute === route.nickname : undefined"
          :aria-pressed="route.legs.length ? undefined : activeRoute === route.nickname"
          :disabled="route.sameStation || (!route.legs.length && (mapState !== 'ready' || !validPoint(route.origin)))"
          @click="toggleRoute(route.nickname)"
        >
          <span class="route-person">
            <span class="person-dot" aria-hidden="true"></span>
            {{ route.nickname }}<template v-if="route.mine"> (나)</template><template v-if="route.origin?.name || route.originNear"> · {{ route.origin?.name || route.originNear }}</template>
          </span>
          <strong>{{ card.travel.estimated ? '약 ' : '' }}{{ route.durationMinutes }}분</strong>
          <span v-if="route.sameStation" class="muted">출발지가 도착역이에요.</span>
          <span v-else-if="route.privateRoute" class="muted">환승 {{ route.transferCount }}회 · 상세 경로 비공개</span>
          <span v-else-if="route.legs.length" class="muted mode-chain">
            <template v-for="(leg, i) in route.legs" :key="i">
              <template v-if="i"> → </template>
              <span class="mode-chip" :style="{ '--mode-color': modeStyle(leg.mode).color }"
                    :class="{ 'mode-chip--dashed': modeStyle(leg.mode).dashed }">{{ modeStyle(leg.mode).label }}</span>
            </template>
            · 환승 {{ route.transferCount }}회<template v-if="route.partial"> · 집 근처 도보는 비공개</template>
          </span>
          <span v-else class="muted">교통수단 미확인 · 환승 {{ route.transferCount }}회</span>
          <span v-if="!route.withinLimit" class="muted">설정한 이동 조건 초과</span>
        </button>
        <div v-if="activeRoute === route.nickname && route.legs.length" class="route-details">
          <ol class="route-steps">
            <li v-for="(leg, i) in route.legs" :key="i">
              <strong>{{ modeStyle(leg.mode).label }}{{ leg.lineNames?.length ? ' ' + leg.lineNames.join(' / ') : '' }}</strong>
              <span>{{ leg.durationSeconds == null ? '시간 미확인' : leg.durationSeconds < 60 ? '1분 미만' : `약 ${Math.round(leg.durationSeconds / 60)}분` }}</span>
              <small v-if="leg.boardingStop && leg.alightingStop">{{ leg.boardingStop }} → {{ leg.alightingStop }}</small>
            </li>
          </ol>
          <TravelFlow v-if="!route.partial" :participant="route" :estimated-mode="card.travel.estimated"
            :uid="'flow-' + card.candidateAreaId + '-' + idx" />
        </div>
      </li>
    </ul>
    <p v-if="!card.travel.estimated && routes.some((route) => !route.partial && route.legs.length)" class="muted route-note">
      빗금 칸은 추정값이에요. 처음·끝 도보는 출발지·도착역과 승하차 지점의 직선거리로, 대기·기타는 총시간에서 나머지를 뺀 값이에요.
    </p>
  </BasePanel>
</template>

<style scoped>
.route-details { padding: var(--space-3); }
.route-steps { margin: 0; padding-inline-start: var(--space-5); }
.route-steps li { padding: var(--space-1) 0; }
.route-steps span { margin-inline-start: var(--space-2); color: var(--color-text-muted); }
.route-steps small { display: block; color: var(--color-text-muted); }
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
.route-item[aria-pressed='true'], .route-item[aria-expanded='true'] { outline: 2px solid currentColor; outline-offset: -2px; }
.route-item:disabled { cursor: default; }
.person-dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  margin-inline-end: 4px;
  border-radius: 50%;
  background: var(--route-color);
  vertical-align: baseline;
}
.legend {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 16px;
  font-size: 0.875rem;
}
.legend__item { display: inline-flex; align-items: center; gap: 6px; }
.place-note { display: flex; align-items: center; gap: 6px; }
.place-dot {
  flex: none;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #d9480f;
}
.mode-chip {
  display: inline-block;
  padding: 0 6px;
  border-radius: 999px;
  border: 2px solid var(--mode-color);
  color: var(--color-text);
  font-size: 0.8125rem;
  line-height: 1.5;
}
.mode-chip--dashed { border-style: dashed; }
</style>

