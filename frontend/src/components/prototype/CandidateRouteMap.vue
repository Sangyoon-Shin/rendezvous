<script setup>
import FirstTip from '@/components/app/FirstTip.vue'
import { computed, createApp, h, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import { env } from '@/config/env'
import { loadKakaoMaps } from './loadKakaoMaps'
import { personColor } from './routeColors'
import { searchMapPlaces } from './mapPlaceSearch'
import { groupArrivals, metersBetween, shiftPath, splitArrival } from './routeLines'
import { arrivalLabel } from './arrival'
import RouteTimeline from './RouteTimeline.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'
import PlaceItem from './PlaceItem.vue'
import LineBadges from '@/components/app/LineBadges.vue'
import { stationsOnce } from '@/api/prototypeApi'
import { linesOf, stationText } from '@/utils/stationLines'

const props = defineProps({
  card: { type: Object, required: true },
  cards: { type: Array, required: true },
  origins: { type: Object, required: true },
  sharedMeeting: { type: Boolean, default: false },
  viewerNickname: { type: String, default: null },
  /** 카드에서 근처 검색한 결과 { query, places } (R-44). 있으면 번호 표시하고 그 주변으로 확대 */
  places: { type: Object, default: null },
  /** 모임 목적 코드 (DINING_MEAL 등). 도착 지점 주변 가게 핀을 이 목적으로 찾는다 */
  purposeCode: { type: String, default: '' },
  /** 다른 상자 안에 넣을 때: 테두리와 제목 없이 지도와 경로만 */
  bare: { type: Boolean, default: false },
})
const emit = defineEmits(['select', 'nearby'])

const container = ref(null)
const mapState = ref(env.kakaoMapAppKey ? 'loading' : 'unconfigured')
// 12-19: 여러 사람 경로를 같이 볼 수 있게 (누를 때마다 켜고 끔)
const activeRoutes = ref(new Set())

let sdk
let map
let overlays = []
let polylines = []
// 내린 역 동그라미와 걷는 길 { marks, end }. 멀리서 보면 만날 곳에 뭉쳐서 숨긴다
let hubs = []
let mascotApps = []
// 12-21 상윤: 주변 가게 핀 — 멀리서는 묶음(숫자 원), 확대하면 핀으로 갈라지고, 누르면 가게 정보
let clusterer
let pinSearch = 0
// 누른 핀의 가게 — 지도 아래쪽에 가볼만한 곳과 같은 가게 카드로 띄운다
const activePin = ref(null)
let resizeObserver
let disposed = false

const validPoint = (point) => Number.isFinite(point?.lat) && Number.isFinite(point?.lng)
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
  mascotApps.forEach((app) => app.unmount())
  mascotApps = []
  overlays.forEach((overlay) => overlay.setMap(null))
  polylines.forEach(({ line }) => line.setMap(null))
  overlays = []
  polylines = []
  hubs = []
  clusterer?.clear()
  activePin.value = null
  clusterList.value = null
  focusMarker?.setMap(null)
}

/**
 * 가게 핀 = 랑이 (12-21 상윤): 지도 핀 모양 몸통이 손가락으로 가게 자리를 가리킨다.
 * 고른 가게(selected)는 진한 분홍. ("랑데부가 고른 가게" 별 표시는 뺐다 — 고르는 기준이 분명하지 않아서)
 */
function pinImage(selected = false, number = null) {
  const [top, bottom] = selected ? ['#ff8cc0', '#e64990'] : ['#e7d6ff', '#a98af0']
  if (number != null) {
    const [fill, edge] = selected ? ['#e64990', '#a81f5f'] : ['#7c3aed', '#4c1d95']
    const numbered = `<svg xmlns="http://www.w3.org/2000/svg" width="38" height="48" viewBox="0 0 38 48">`
      + `<ellipse cx="19" cy="45.500" rx="6" ry="1.800" fill="#000" opacity=".22"/>`
      + `<path d="M19 2c9.600 0 16.500 7 16.500 16 0 10.300-9.700 16-14.500 26-.9 1.700-3.100 1.700-4 0C12.200 34 2.500 28.300 2.500 18 2.500 9 9.400 2 19 2Z" fill="${fill}" stroke="#fff" stroke-width="2.500"/>`
      + `<circle cx="19" cy="18" r="11" fill="#fff"/>`
      + `<text x="19" y="23.200" text-anchor="middle" font-family="Pretendard, -apple-system, sans-serif" font-size="15" font-weight="800" fill="${edge}">${number}</text></svg>`
    return new sdk.MarkerImage('data:image/svg+xml;charset=utf-8,' + encodeURIComponent(numbered),
      new sdk.Size(38, 48), { offset: new sdk.Point(19, 45) })
  }
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="44" height="52" viewBox="0 0 44 52">`
    + `<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="${top}"/><stop offset="1" stop-color="${bottom}"/></linearGradient></defs>`
    + `<ellipse cx="20" cy="50" rx="6" ry="1.6" fill="#000" opacity=".18"/>`
    // 몸통 (핀 모양) — 끝이 가게 자리
    + `<path d="M20 4c9 0 15.5 6.6 15.5 15 0 9.6-9 16-13.6 25.6-.8 1.6-3 1.6-3.8 0C13.5 35 4.5 28.6 4.5 19 4.5 10.6 11 4 20 4Z" fill="url(#g)" stroke="#fff" stroke-width="2"/>`
    + `<ellipse cx="13.5" cy="11" rx="3.4" ry="2" transform="rotate(-30 13.5 11)" fill="#fff" opacity=".5"/>`
    // 얼굴
    + `<ellipse cx="15.5" cy="18" rx="1.7" ry="2.2" fill="#2b1640"/><ellipse cx="24.5" cy="18" rx="1.7" ry="2.2" fill="#2b1640"/>`
    + `<path d="M17.5 22.5q2.5 2.4 5 0" stroke="#2b1640" stroke-width="1.6" stroke-linecap="round" fill="none"/>`
    + `<ellipse cx="12" cy="21.5" rx="2" ry="1.2" fill="#ff9cc6" opacity=".8"/><ellipse cx="28" cy="21.5" rx="2" ry="1.2" fill="#ff9cc6" opacity=".8"/>`
    // 가리키는 팔 + 손가락 (오른쪽 아래, 핀 끝 쪽)
    + `<path d="M33 26q5 6 1.5 13" stroke="#fff" stroke-width="6" stroke-linecap="round" fill="none"/>`
    + `<path d="M33 26q5 6 1.5 13" stroke="${bottom}" stroke-width="3.6" stroke-linecap="round" fill="none"/>`
    + `<path d="M34.5 39l-3.5 4" stroke="#fff" stroke-width="4" stroke-linecap="round"/><path d="M34.5 39l-3.5 4" stroke="${bottom}" stroke-width="2" stroke-linecap="round"/>`
    + `</svg>`
  return new sdk.MarkerImage('data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg),
    new sdk.Size(44, 52), { offset: new sdk.Point(20, 47) })
}

/** 지도 검색 결과를 가볼만한 곳 카드(PlaceItem) 모양으로 */
function pinPlace(place) {
  return {
    placeId: 'kakao:' + place.id,
    name: place.name,
    category: place.category,
    address: place.address,
    placeUrl: place.url,
    phone: place.phone,
    walkMinutes: place.distance ? Math.max(1, Math.round(place.distance * 1.3 / 75)) : null,
    walkEstimated: false,
  }
}

/*
 * 묶음 기준 (12-21 상윤, 흔히 쓰는 값): 묶음 칸 60px (Mapbox 50 · Leaflet 80 사이), 겹치는 곳은 2곳부터 묶는다.
 * 가장 가까운 단계(레벨 1, 20m)에서도 묶는다 (12-22) — 같은 건물에 있는 가게는 끝까지 확대해도 핀이 겹친다. 떨어져 있는 가게만 낱개 핀.
 * 묶음을 누르면: 8곳 이하이거나 더 확대해도 잘 안 갈라지는 단계(listLevel 이하)면 스크롤 목록, 아니면 한 단계 확대.
 * (전체 경로 화면에서 처음 누르면 역 주변이 보이는 레벨 5 로 바로 간다)
 */
const CLUSTER = { gridSize: 60, minClusterSize: 2, minLevel: 1, listUpTo: 8, listLevel: 2, firstZoom: 5 }
// 묶음 목록에서 고른 가게만 잠깐 띄우는 핀
let focusMarker
const clusterList = ref(null)
const listPicked = ref(null)

function markPlace(place) {
  focusMarker?.setMap(null)
  focusMarker = new sdk.Marker({ map, position: position(place), image: pinImage(true, place.number), zIndex: 200 })
  map.panTo(position(place))
}

function closePin() {
  activePin.value = null
  focusMarker?.setMap(null)
}

/** 핀을 눌렀을 때: 가게 카드 하나 */
function showPlace(place) {
  activePin.value = pinPlace(place)
  clusterList.value = null
  markPlace(place)
}

/** 묶음 목록에서 가게를 눌렀을 때: 목록은 그대로 두고 그 자리에 분홍 핀 */
function pickFromList(place) {
  listPicked.value = place.id
  markPlace(place)
}

async function addNearbyPins(destination) {
  if (!sdk.MarkerClusterer || !sdk.services) return
  const token = ++pinSearch
  const found = await searchMapPlaces(sdk, props.purposeCode, destination)
  if (token !== pinSearch || !map) return
  emit('nearby', [...found].sort((a, b) => a.distance - b.distance).slice(0, 6).map(pinPlace))
  if (!clusterer) {
    clusterer = new sdk.MarkerClusterer({
      map, averageCenter: true, disableClickZoom: true,
      gridSize: CLUSTER.gridSize, minClusterSize: CLUSTER.minClusterSize, minLevel: CLUSTER.minLevel,
      calculator: [10, 30],
      styles: [36, 44, 54].map((size) => ({
        width: size + 'px', height: size + 'px', borderRadius: '50%', background: 'rgba(124, 58, 237, .85)',
        border: '3px solid #fff', color: '#fff', textAlign: 'center', lineHeight: (size - 6) + 'px',
        fontWeight: '800', fontSize: '14px', boxShadow: '0 2px 6px rgba(0,0,0,.25)',
      })),
    })
    sdk.event.addListener(clusterer, 'clusterclick', (cluster) => {
      const inside = cluster.getMarkers().map((m) => m.rdvPlace).filter(Boolean)
      if (inside.length <= CLUSTER.listUpTo || map.getLevel() <= CLUSTER.listLevel) {
        activePin.value = null
        listPicked.value = null
        clusterList.value = inside.sort((a, b) => a.distance - b.distance).map((p) => ({ ...pinPlace(p), raw: p }))
      } else {
        clusterList.value = null
        map.setLevel(Math.max(1, Math.min(map.getLevel() - 1, CLUSTER.firstZoom)), { anchor: cluster.getCenter(), animate: { duration: 350 } })
      }
    })
  }
  const markers = found.map((place) => {
    const marker = new sdk.Marker({ position: position(place), image: pinImage(), title: place.name, zIndex: 2 })
    marker.rdvPlace = place
    sdk.event.addListener(marker, 'click', () => showPlace(place))
    return marker
  })
  clusterer.addMarkers(markers)
}

/** 검색한 가게: 목록과 같은 번호가 새겨진 핀. 누르면 가볼 만한 곳과 같은 가게 카드가 뜬다. */
function addPlaceMarker(place) {
  const marker = new sdk.Marker({ map, position: position(place), image: pinImage(false, place.number),
    title: place.number + '. ' + place.name, clickable: true, zIndex: 100 - place.number })
  sdk.event.addListener(marker, 'click', () => {
    activePin.value = place
    clusterList.value = null
    markPlace(place)
  })
  overlays.push(marker)
}

function position(point) {
  return new sdk.LatLng(point.lat, point.lng)
}

function addLabel(point, label, color, destination, minutes) {
  const content = document.createElement('span')
  Object.assign(content.style, {
    display: 'block',
    padding: '4px 10px',
    borderRadius: '10px',
    backgroundColor: destination ? '#161616' : 'white',
    color: destination ? 'white' : '#161616',
    boxShadow: '0 4px 12px -4px rgba(0,0,0,.35)',
    fontSize: '12px',
    fontWeight: '700',
    whiteSpace: 'nowrap',
  })
  content.textContent = label
  if (minutes != null) {
    const m = document.createElement('span')
    Object.assign(m.style, { marginLeft: '5px', fontWeight: '500', color: '#161616' })
    m.textContent = approx.value + minutes + '분'
    content.append(m)
  }
  const pin = document.createElement('div')
  const dot = document.createElement('span')
  Object.assign(dot.style, {
    display: 'block',
    width: '12px',
    height: '12px',
    margin: '3px auto 0',
    border: '3px solid ' + color,
    borderRadius: '50%',
    backgroundColor: 'white',
    boxShadow: '0 0 3px rgba(0,0,0,.35)',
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

// 12-19 개편(상윤): 수단(지하철 · 버스 · 도보) 구분 없이 사람마다 한 색 선. 흰 테두리 위에 사람 색. 강조 때 굵기 · 투명도를 바꾼다.
const LINE = {
  casing: { on: { strokeWeight: 11, strokeOpacity: 0.95 }, off: { strokeWeight: 7, strokeOpacity: 0.3 } },
  main: { on: { strokeWeight: 6, strokeOpacity: 1 }, off: { strokeWeight: 4, strokeOpacity: 0.25 } },
  walk: { on: { strokeWeight: 5, strokeOpacity: 1 }, off: { strokeWeight: 4, strokeOpacity: 0.2 } },
  guide: { on: { strokeWeight: 4, strokeOpacity: 0.85 }, off: { strokeWeight: 2, strokeOpacity: 0.15 } },
}

const metersPerPixel = () => 0.25 * 2 ** (map.getLevel() - 1)

/**
 * 같은 노선을 타는 사람들의 선이 포개지지 않게 사람마다 몇 픽셀씩 비켜 그린다 (12-22). 확대해도 간격이 같게 배율이 바뀌면 다시 놓는다.
 * 출발지와 내린 역에서는 비키지 않고 제자리에 모은다. 카카오 지도는 레벨 1 에서 1px = 0.25m 이고 한 단계마다 두 배.
 */
function sidestep(points, index, snap) {
  const count = routes.value.length
  const px = (index - (count - 1) / 2) * Math.min(5, 16 / Math.max(1, count - 1))
  const meterPerPx = metersPerPixel()
  return shiftPath(points, px * 0.7 * meterPerPx, 26 * meterPerPx, snap).map(position)
}
function respace() {
  for (const { line, points, index, snap } of polylines) if (points) line.setPath(sidestep(points, index, snap))
  showHubs()
}

function addLegLine(points, route, snap) {
  const index = routes.value.indexOf(route)
  const path = sidestep(points, index, snap)
  const casing = new sdk.Polyline({ map, path, strokeColor: '#ffffff', strokeStyle: 'solid', ...LINE.casing.on })
  const main = new sdk.Polyline({ map, path, strokeColor: route.color, strokeStyle: 'solid', ...LINE.main.on })
  polylines.push({ line: casing, nickname: route.nickname, kind: 'casing', points, index, snap },
    { line: main, nickname: route.nickname, kind: 'main', points, index, snap })
}

/** 구간 좌표가 없을 때 출발지와 도착역을 잇는 위치 표시 (사람 색 점선). */
function addGuideLine(points, route) {
  const line = new sdk.Polyline({
    map, path: points.map(position), strokeColor: route.color, strokeStyle: 'shortdash', ...LINE.guide.on,
  })
  polylines.push({ line, nickname: route.nickname, kind: 'guide' })
}

function showHubs() {
  for (const { marks, end } of hubs) {
    const apart = metersBetween(end, props.card.arrivalPoint) / metersPerPixel() > 40
    marks.forEach((mark) => mark.setMap(apart ? map : null))
  }
}

/** 역에서 만날 곳까지 걷는 길: 같은 역에 내린 사람끼리 보라 점선 하나. 역에는 동그라미를 찍는다 */
function addArrivalWalk({ end, walk, nicknames }) {
  const marks = []
  if (walk.length) {
    const line = new sdk.Polyline({ path: walk.map(position), strokeColor: '#4c1d95', strokeStyle: 'shortdot', ...LINE.walk.on })
    polylines.push({ line, nicknames, kind: 'walk' })
    marks.push(line)
  }
  const dot = document.createElement('span')
  Object.assign(dot.style, {
    display: 'block', width: '22px', height: '22px', border: '6px solid #4c1d95', borderRadius: '50%',
    background: 'white', boxShadow: '0 0 0 2px white, 0 2px 6px 1px rgba(0,0,0,.35)', pointerEvents: 'none', boxSizing: 'border-box',
  })
  const spot = new sdk.CustomOverlay({ position: position(end), content: dot, xAnchor: 0.5, yAnchor: 0.5, zIndex: 2 })
  overlays.push(spot)
  marks.push(spot)
  hubs.push({ marks, end })
}

/** 도착(중간 지점): 빛나는 자리 위에 랑이 + "추천 중간 지점" 말풍선 */
function addDestination(point) {
  const wrap = document.createElement('div')
  Object.assign(wrap.style, { display: 'grid', justifyItems: 'center', pointerEvents: 'none' })
  const bubble = document.createElement('span')
  Object.assign(bubble.style, {
    padding: '5px 11px', borderRadius: '12px', background: '#7c3aed', color: 'white',
    font: '700 12px/1.4 Pretendard, sans-serif', whiteSpace: 'nowrap', boxShadow: '0 6px 16px -6px rgba(0,0,0,.45)',
  })
  bubble.textContent = arrivalLabel(props.card) + (averageMinutes.value ? ' 평균 ' + approx.value + averageMinutes.value + '분' : '')
  const holder = document.createElement('div')
  const glow = document.createElement('span')
  Object.assign(glow.style, {
    width: '64px', height: '18px', marginTop: '-12px', borderRadius: '50%',
    background: 'radial-gradient(rgba(255,79,154,.55), transparent 70%)',
  })
  wrap.append(bubble, holder, glow)
  const app = createApp({ render: () => h(RdvMascot, { mood: 'wave', size: 52 }) })
  app.mount(holder)
  mascotApps.push(app)
  overlays.push(new sdk.CustomOverlay({ map, position: position(point), content: wrap, yAnchor: 0.92, zIndex: 3 }))
  // 카카오가 씌우는 바깥 칸도 클릭을 통과시킨다 — 바로 아래 가게 묶음(숫자 원)을 누를 수 있게
  requestAnimationFrame(() => { if (wrap.parentElement) wrap.parentElement.style.pointerEvents = 'none' })
}

/** 추정 시간이면 숫자 앞에 붙인다 (카드와 같은 표시) */
const approx = computed(() => (props.card.travel.estimated ? '약 ' : ''))
const averageMinutes = computed(() => {
  const mins = props.card.participants.map((p) => p.durationMinutes).filter(Number.isFinite)
  return mins.length ? Math.round(mins.reduce((a, b) => a + b, 0) / mins.length) : null
})

function updateHighlight() {
  const picked = activeRoutes.value
  for (const { line, nickname, nicknames, kind } of polylines) {
    const shown = picked.size === 0 || (nicknames ?? [nickname]).some((name) => picked.has(name))
    line.setOptions(shown ? LINE[kind].on : LINE[kind].off)
    // 흰 테두리가 옆 사람 선을 덮지 않게 테두리는 모두 아래, 색 선은 모두 위
    line.setZIndex((shown && picked.size ? 2 : 0) + (kind === 'casing' ? 1 : 2))
  }
}

function renderMap() {
  if (!map || !validPoint(props.card.arrivalPoint)) return
  const destination = props.card.arrivalPoint
  clearMap()
  const locations = new Map()
  locations.set(pointKey(destination), destination)
  const origins = new Map()
  const arrivals = []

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
      const drawable = route.legs.map((leg) => ({ mode: leg.mode, points: leg.points?.filter(validPoint) ?? [] }))
        .filter((leg) => leg.points.length >= 2)
      const { legs, end, walk } = splitArrival(drawable)
      legs.forEach(({ points }, i) => {
        points.forEach((point) => locations.set(pointKey(point), point))
        addLegLine(points, route, { start: i === 0, end: i === legs.length - 1 })
      })
      if (end) arrivals.push({ nickname: route.nickname, end, walk })
      // 공유 모임은 출발 좌표를 받지 않으므로 경로의 첫 지점에 이름만 표시
      if (!validPoint(route.origin) && route.firstPoint) {
        addLabel(route.firstPoint, route.nickname + (route.mine ? ' (나)' : ''), route.color, false, route.durationMinutes)
      }
      if (route.partial) {
        // 집 근처 도보는 빠져 있다: 역 근처 표시 → 첫 탑승 지점을 점선으로 잇는다
        if (validPoint(route.origin) && route.firstPoint) addGuideLine([route.origin, route.firstPoint], route)
      }
    } else if (validPoint(route.origin) && pointKey(route.origin) !== pointKey(destination)) {
      addGuideLine([route.origin, destination], route)
    }
  }

  groupArrivals(arrivals, destination).forEach(addArrivalWalk)
  showHubs()

  for (const [key, group] of origins) {
    if (key === pointKey(destination)) continue
    const names = group.map((route) => route.nickname).join(', ')
    addLabel(group[0].origin, names, group[0].color, false,
      group.length === 1 ? group[0].durationMinutes : null)
  }
  addDestination(destination)
  placePoints.value.forEach(addPlaceMarker)
  if (!placePoints.value.length) addNearbyPins(destination)

  updateHighlight()
  map.relayout()
  // 같은 후보 · 같은 보기에서 다시 그릴 때(가게 검색 결과 · 경로 목록 갱신 등)는 카메라를 다시 움직이지 않는다
  // 검색한 가게가 바뀌면(다른 검색 · 다시 찾기) 새 가게들이 보이게 다시 맞춘다
  const cameraKey = [props.card.candidateAreaId, pointKey(destination), placePoints.value.map((p) => p.placeId).join() || 'routes'].join('|')
  if (cameraKey === lastCameraKey) return
  lastCameraKey = cameraKey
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
    // 모두의 출발지와 도착점이 한눈에 보이는 배율 그대로 둔다 (12-22 상윤: 자동 확대는 뺌)
    // 폰 지도는 작아서 여백을 줄여야 경로가 보일 만큼 가까워진다 (12-23)
    if (map.getNode().clientWidth < 480) map.setBounds(bounds, 92, 44, 28, 44)
    else map.setBounds(bounds, 80, 56, 36, 56)
  }
}

let lastCameraKey = null

async function connect() {
  if (!env.kakaoMapAppKey) return
  mapState.value = 'loading'
  try {
    sdk = await loadKakaoMaps()
    if (disposed) return
    // 지도는 한 번만 만든다 (다시 시도 · 후보 바꾸기에서 새로 만들지 않음)
    if (!map) {
      map = new sdk.Map(container.value, { center: position(props.card.arrivalPoint), level: 7 })
      sdk.event.addListener(map, 'click', () => { activePin.value = null; clusterList.value = null; focusMarker?.setMap(null) })
      sdk.event.addListener(map, 'zoom_changed', respace)
      resizeObserver = new ResizeObserver(() => map?.relayout())
      resizeObserver.observe(container.value)
    }
    renderMap()
    mapState.value = 'ready'
  } catch {
    if (!disposed) mapState.value = 'failed'
  }
}

/** 타임라인 출발 이름: "○○역 근처"는 한 번만 */
function startLabel(route) {
  const name = route.origin?.name || route.originNear || '출발지'
  return route.partial && !name.endsWith('근처') ? name + ' 근처' : name
}

/** 출발역 노선 로고 + 역 이름 (12-22 상윤: "홍대입구역 근처, 환승 0회" 대신) */
const stations = ref([])
stationsOnce().then((list) => { stations.value = list })
const fromName = (route) => stationText(route.origin?.name || route.originNear)
const fromLines = (route) => linesOf(stations.value, route.origin?.name || route.originNear,
  route.origin ?? route.nearPoint ?? route.firstPoint)

function toggleRoute(nickname) {
  const next = new Set(activeRoutes.value)
  if (next.has(nickname)) next.delete(nickname)
  else next.add(nickname)
  activeRoutes.value = next
}

watch([() => props.card, routes], () => {
  activeRoutes.value = new Set()
  renderMap()
})
watch(() => props.places, renderMap)
watch(activeRoutes, updateHighlight)
onMounted(connect)
onBeforeUnmount(() => {
  disposed = true
  resizeObserver?.disconnect()
  clearMap()
  pinSearch += 1
  map = undefined
})
</script>

<template>
  <component :is="bare ? 'div' : BasePanel" class="route-panel" :class="{ 'route-panel--bare': bare }"
    v-bind="bare ? {} : { title: '모두의 이동 경로' }" aria-label="참여자별 이동 지도">
    <template v-if="!bare && cards.length > 1" #actions>
      <ToggleGroup
        :model-value="card.candidateAreaId"
        label="지도에서 볼 후보"
        :options="cards.map((c) => ({ value: c.candidateAreaId, label: `${c.rank}. ${c.displayName}` }))"
        @update:model-value="$emit('select', $event)"
      />
    </template>

    <div v-if="env.kakaoMapAppKey" class="map-frame">
      <div ref="container" class="map" aria-label="카카오 지도"></div>
      <div v-if="clusterList" class="cluster-list" role="dialog" aria-label="이 근처 가게">
        <p class="cluster-list__head">이 근처 가게 {{ clusterList.length }}곳
          <button type="button" class="pin-card__close" aria-label="닫기" @click="clusterList = null">×</button></p>
        <ul>
          <!-- 가게 카드를 누르면 지도에 그 자리 핀 (안의 링크 · 버튼은 그대로 동작) -->
          <PlaceItem v-for="p in clusterList" :key="p.placeId" :place="p" :area="card.displayName"
            :class="{ 'cluster-list__on': listPicked === p.raw.id }"
            @click="(e) => !e.target.closest('a, button') && pickFromList(p.raw)" />
        </ul>
      </div>
      <div v-if="activePin" class="pin-card" role="dialog" aria-label="가게 정보">
        <button type="button" class="pin-card__close" aria-label="닫기" @click="closePin">×</button>
        <ul class="pin-card__list"><PlaceItem :key="activePin.placeId" :place="activePin" :number="activePin.number" :area="card.displayName" /></ul>
      </div>
      <p v-if="mapState === 'loading'" class="map-message" role="status">지도 불러오는 중…</p>
      <div v-else-if="mapState === 'failed'" class="map-message" role="status">
        <p>지도를 불러오지 못했어요. 카카오맵 JavaScript 키와 사이트 도메인을 확인해 주세요.</p>
        <BaseButton @click="connect">다시 시도</BaseButton>
      </div>
    </div>
    <p v-else class="muted route-note">지도 표시에는 카카오맵 JavaScript 키 설정이 필요해요.</p>

    <!-- 사람마다 이 지점까지 오는 경로: 지도 바로 아래 (12-22 상윤) -->
    <FirstTip tip="route-people" holding="map">사람을 누르면 그 사람의 경로가 펼쳐져요. 여러 명을 함께 켜서 볼 수도 있어요.</FirstTip>
    <ul class="route-list">
      <li v-for="(route, idx) in routes" :key="route.nickname">
        <button
          type="button"
          class="route-item"
          :style="{ '--route-color': route.color }"
          :aria-expanded="route.legs.length && !route.sameStation ? activeRoutes.has(route.nickname) : undefined"
          :aria-pressed="route.legs.length ? undefined : activeRoutes.has(route.nickname)"
          :disabled="route.sameStation || (!route.legs.length && (mapState !== 'ready' || !validPoint(route.origin)))"
          @click="toggleRoute(route.nickname)"
        >
          <span class="route-person">
            <span class="person-dot" aria-hidden="true"></span>
            {{ route.nickname }}<template v-if="route.mine"> (나)</template>
          </span>
          <strong>{{ approx }}{{ route.durationMinutes }}분</strong>
          <span v-if="route.sameStation" class="muted">출발지가 도착역이에요.</span>
          <template v-else>
            <span v-if="fromName(route)" class="route-from"><LineBadges v-if="fromLines(route).length" :lines="fromLines(route)" />{{ fromName(route) }}</span>
            <span v-if="route.privateRoute" class="muted">상세 경로 비공개</span>
          </template>
          <span v-if="!route.withinLimit" class="muted">설정한 이동 조건 초과</span>
        </button>
        <div v-if="activeRoutes.has(route.nickname) && route.legs.length" class="route-details">
          <RouteTimeline :legs="route.legs" :color="route.color"
            :start-label="startLabel(route)"
            :end-label="arrivalLabel(card)" :total-minutes="route.durationMinutes" :transfer-count="route.transferCount" />
        </div>
      </li>
    </ul>

    <!-- 후보 카드 슬라이더 -->
    <div class="below-map"><slot name="below-map" /></div>
  </component>
</template>

<style scoped>
.route-panel--bare { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--space-4); }
.route-details { padding: 14px 16px 4px; margin-top: 8px; border-radius: 18px; border: 1px solid var(--color-border); background: var(--color-surface); }
.route-note { margin: 0; }
.route-note { font-size: 0.875rem; }
.below-map {
  /* 안에 든 가로 슬라이더(후보 카드)가 패널 폭을 넘겨 페이지가 옆으로 밀리지 않게 */
  min-width: 0; max-width: 100%;
}
.map-frame {
  position: relative;
  /* 확대 효과(지도 배율)가 지도 칸 밖으로 넘치지 않게 — 칸 안에서만 확대된다 */
  overflow: hidden;
  border-radius: 20px;
  isolation: isolate;
}
.pin-card {
  position: absolute; left: 10px; right: 10px; bottom: 10px; z-index: 3; max-width: 460px;
  padding: 10px 12px 4px; border-radius: 16px; background: var(--color-surface, #fff);
  box-shadow: 0 6px 20px rgba(43, 22, 64, .22);
}
.cluster-list {
  position: absolute; top: 10px; right: 10px; bottom: 10px; z-index: 3; display: flex; flex-direction: column;
  width: min(440px, calc(100% - 20px)); border-radius: 16px; background: var(--color-surface, #fff);
  box-shadow: 0 6px 20px rgba(43, 22, 64, .22); overflow: hidden;
}
.cluster-list__head { position: relative; margin: 0; padding: 12px 40px 10px 16px; font-size: 14px; font-weight: 800; border-bottom: 1px solid var(--color-border, #eee); }
.cluster-list ul { list-style: none; margin: 0; padding: 4px 12px; flex: 1; overflow-y: auto; }
.cluster-list ul > :deep(*) { cursor: pointer; border-radius: 12px; }
.cluster-list ul > :deep(*:hover) { background: var(--color-surface-muted, #f8f5ff); }
.cluster-list ul > .cluster-list__on { background: var(--color-pick-band, #fbeaf3); }
.pin-card__list { list-style: none; margin: 0; padding: 0; }
.pin-card__close {
  position: absolute; top: 4px; right: 8px; z-index: 1; border: 0; background: none; font-size: 22px; line-height: 1;
  color: var(--color-text-subtle, #8a8199); cursor: pointer;
}
.map {
  height: clamp(320px, 45vw, 500px);
  background: var(--color-surface);
  overflow: hidden;
  border-radius: 20px;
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
  grid-template-columns: repeat(auto-fit, minmax(min(220px, 100%), 1fr));
  gap: 8px;
}
/* 컴퓨터에서는 다섯 명까지 한 줄에 놓는다 (12-23) */
@media (min-width: 1000px) {
  .route-list { grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); }
}
.route-item {
  font: inherit;
  color: inherit;
  padding: 12px 16px;
  background: var(--color-fill);
  border: 0;
  border-radius: var(--radius-md);
  cursor: pointer;
  width: 100%;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 4px 8px;
  text-align: left;
  overflow-wrap: anywhere;
}
.route-item strong { white-space: nowrap; }
.route-item span.muted { grid-column: 1 / -1; font-size: 0.875rem; }
.route-item[aria-pressed='true'], .route-item[aria-expanded='true'] { background: var(--color-surface); box-shadow: inset 0 0 0 2px var(--route-color); }
.route-item:disabled { cursor: default; }
.route-from { grid-column: 1 / -1; display: flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; margin-top: 4px; font-size: 16px; font-weight: 700; color: var(--color-text); }
.route-person { display: inline-flex; align-items: center; gap: 8px; font-weight: 600; }
.person-dot {
  display: inline-block;
  flex: none;
  width: 22px;
  height: 6px;
  border-radius: 3px;
  background: var(--route-color);
  vertical-align: baseline;
}
</style>

