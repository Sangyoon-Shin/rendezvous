<script setup>
import FirstTip from '@/components/app/FirstTip.vue'
import { computed, createApp, h, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import { env } from '@/config/env'
import { loadKakaoMaps } from './loadKakaoMaps'
import { personColor } from './routeColors'
import { searchMapPlaces } from './mapPlaceSearch'
import { arrivalLabel, arrivalNote } from './arrival'
import RouteTimeline from './RouteTimeline.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import ToggleGroup from '@/components/base/ToggleGroup.vue'
import PlaceItem from './PlaceItem.vue'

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
})
defineEmits(['select'])

const container = ref(null)
const mapState = ref(env.kakaoMapAppKey ? 'loading' : 'unconfigured')
// 12-19: 여러 사람 경로를 같이 볼 수 있게 (누를 때마다 켜고 끔)
const activeRoutes = ref(new Set())

let sdk
let map
let overlays = []
let polylines = []
let mascotApps = []
// 12-21 상윤: 주변 가게 핀 — 멀리서는 묶음(숫자 원), 확대하면 핀으로 갈라지고, 누르면 가게 정보
let clusterer
let pinSearch = 0
const pinNote = ref('')
// 누른 핀의 가게 — 지도 아래쪽에 가볼만한 곳과 같은 가게 카드로 띄운다
const activePin = ref(null)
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
  mascotApps.forEach((app) => app.unmount())
  mascotApps = []
  overlays.forEach((overlay) => overlay.setMap(null))
  polylines.forEach(({ line }) => line.setMap(null))
  overlays = []
  polylines = []
  clusterer?.clear()
  activePin.value = null
  clusterList.value = null
  focusMarker?.setMap(null)
  pinNote.value = ''
}

/**
 * 가게 핀 = 랑이 (12-21 상윤): 지도 핀 모양 몸통이 손가락으로 가게 자리를 가리킨다.
 * 고른 가게(selected)는 진한 분홍. ("랑데부가 고른 가게" 별 표시는 뺐다 — 고르는 기준이 분명하지 않아서)
 */
function pinImage(selected = false) {
  const [top, bottom] = selected ? ['#ff8cc0', '#e64990'] : ['#e7d6ff', '#a98af0']
  const star = ''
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
    + star + `</svg>`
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
 * 묶음 기준 (12-21, 흔히 쓰는 값): 묶음 칸 60px (Mapbox 50 · Leaflet 80 사이), 2곳부터 묶고,
 * 가장 가까운 단계(레벨 1)에서만 낱개 핀 — 골목에 가게가 촘촘한 번화가는 레벨 2 에서도 핀이 겹쳐서 한 단계 더 묶는다. 8곳 이하 묶음을 누르면 확대 대신 그 가게들을 목록으로 —
 * 너무 붙어 있어 핀으로는 누르기 어려운 곳을 위한 것 (Leaflet 은 부채꼴로 펼치는 방식).
 */
const CLUSTER = { gridSize: 60, minClusterSize: 2, minLevel: 2, listUpTo: 8 }
// 묶음 목록에서 고른 가게만 잠깐 띄우는 핀
let focusMarker
const clusterList = ref(null)
const listPicked = ref(null)

function markPlace(place) {
  focusMarker?.setMap(null)
  focusMarker = new sdk.Marker({ map, position: position(place), image: pinImage(true), zIndex: 6 })
  map.panTo(position(place))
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
    if (flying) clusterer.setMap(null)
    sdk.event.addListener(map, 'click', () => { activePin.value = null; clusterList.value = null; focusMarker?.setMap(null) })
    sdk.event.addListener(clusterer, 'clusterclick', (cluster) => {
      const inside = cluster.getMarkers().map((m) => m.rdvPlace).filter(Boolean)
      if (inside.length <= CLUSTER.listUpTo) {
        activePin.value = null
        listPicked.value = null
        clusterList.value = inside.sort((a, b) => a.distance - b.distance).map((p) => ({ ...pinPlace(p), raw: p }))
      } else {
        clusterList.value = null
        map.setLevel(Math.max(1, map.getLevel() - 1), { anchor: cluster.getCenter(), animate: { duration: 350 } })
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
  pinNote.value = found.length ? `역에서 걸어서 5분 안 가게 ${found.length}곳 · 원을 누르면 가까이 보여요` : ''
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
    Object.assign(m.style, { marginLeft: '5px', fontWeight: '500', color: '#6e6e69' })
    m.textContent = minutes + '분'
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
  guide: { on: { strokeWeight: 4, strokeOpacity: 0.85 }, off: { strokeWeight: 2, strokeOpacity: 0.15 } },
}

function addLegLine(points, route) {
  const path = points.map(position)
  const casing = new sdk.Polyline({ map, path, strokeColor: '#ffffff', strokeStyle: 'solid', ...LINE.casing.on })
  const main = new sdk.Polyline({ map, path, strokeColor: route.color, strokeStyle: 'solid', ...LINE.main.on })
  polylines.push({ line: casing, nickname: route.nickname, kind: 'casing' }, { line: main, nickname: route.nickname, kind: 'main' })
}

/** 구간 좌표가 없을 때 출발지와 도착역을 잇는 위치 표시 (사람 색 점선). */
function addGuideLine(points, route) {
  const line = new sdk.Polyline({
    map, path: points.map(position), strokeColor: route.color, strokeStyle: 'shortdash', ...LINE.guide.on,
  })
  polylines.push({ line, nickname: route.nickname, kind: 'guide' })
}

/** 도착(중간 지점): 빛나는 자리 위에 랑이 + "추천 중간 지점" 말풍선 */
function addDestination(point) {
  const wrap = document.createElement('div')
  Object.assign(wrap.style, { display: 'grid', justifyItems: 'center', pointerEvents: 'none' })
  const bubble = document.createElement('span')
  Object.assign(bubble.style, {
    padding: '5px 11px', borderRadius: '12px', background: '#161616', color: 'white',
    font: '700 12px/1.4 Pretendard, sans-serif', whiteSpace: 'nowrap', boxShadow: '0 6px 16px -6px rgba(0,0,0,.45)',
  })
  bubble.textContent = '추천 중간 지점 · ' + arrivalLabel(props.card) + (averageMinutes.value ? ' · 평균 ' + averageMinutes.value + '분' : '')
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

const averageMinutes = computed(() => {
  const mins = props.card.participants.map((p) => p.durationMinutes).filter(Number.isFinite)
  return mins.length ? Math.round(mins.reduce((a, b) => a + b, 0) / mins.length) : null
})

function updateHighlight() {
  const picked = activeRoutes.value
  for (const { line, nickname, kind } of polylines) {
    const shown = picked.size === 0 || picked.has(nickname)
    line.setOptions(shown ? LINE[kind].on : LINE[kind].off)
    line.setZIndex(shown && picked.size ? 2 : 1)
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
        addLegLine(points, route)
      }
      // 공유 모임은 출발 좌표를 받지 않으므로 경로의 첫 지점에 이름만 표시
      if (!validPoint(route.origin) && route.firstPoint) {
        addLabel(route.firstPoint, (route.mine ? '나 · ' : '') + route.nickname, route.color, false, route.durationMinutes)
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
    addLabel(group[0].origin, names + ': ' + group[0].origin.name, group[0].color, false,
      group.length === 1 ? group[0].durationMinutes : null)
  }
  addDestination(destination)
  placePoints.value.forEach(addPlaceMarker)
  if (!placePoints.value.length) addNearbyPins(destination)

  updateHighlight()
  map.relayout()
  // 같은 후보 · 같은 보기에서 다시 그릴 때(가게 검색 결과 · 경로 목록 갱신 등)는 카메라를 다시 움직이지 않는다
  const cameraKey = [props.card.candidateAreaId, pointKey(destination), placePoints.value.length ? 'places' : 'routes'].join('|')
  if (cameraKey === lastCameraKey) {
    if (flying) setOverlaysVisible(false)
    return
  }
  lastCameraKey = cameraKey
  stopFly()   // 이전 후보로 가던 이동은 여기서 끊는다 (늦게 온 idle 이 옛 목적지로 데려가지 않게)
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
    flyTo(destination, () => map.setBounds(bounds, 120, 56, 40, 56))
  }
}

/**
 * 도시 전체(모두의 경로) → 추천역 Fly-to (12-21).
 * - map.jump(좌표, 레벨, 애니메이션) 한 번으로 중심 이동과 확대를 같이 한다. 측정해 보니 레벨 차 2 · 380ms 단계로 나누면
 *   단계 사이에 한 번 멈춰(0.1초당 배율 135 31 12 6 → 89 …) 끊겨 보여서, 한 번에 1초로 간다 (0.1초당 285 49 27 18 … 1).
 * - 고정 setTimeout 없이 지도 idle 이벤트로 이어 간다: 전체 경로 화면이 다 그려지면(idle) 출발, 도착하면(idle) 끝.
 * - 이동하는 동안 이름표 · 도착 표시 · 가게 묶음은 숨기고, 다 도착한 뒤에 보인다. 경로 선은 그대로 둔다.
 * - 마지막 배율의 지도 그림은 보이지 않는 지도로 미리 받아 둬서 도착하자마자 선명하다.
 */
const FOCUS_LEVEL = 5
const FLY_MS = 1000
// 12-22 상윤: 전체 경로 화면을 0.5초 보여 준 뒤 출발 (바로 당기면 "나오자마자 줌"처럼 어색함)
const HOLD_MS = 500
let holdTimer
let lastCameraKey = null
let flying = false
let flyListeners = []

function onceIdle(handler) {
  const listener = () => {
    sdk.event.removeListener(map, 'idle', listener)
    flyListeners = flyListeners.filter((l) => l !== listener)
    handler()
  }
  flyListeners.push(listener)
  sdk.event.addListener(map, 'idle', listener)
}

function stopFly() {
  clearTimeout(holdTimer)
  flyListeners.forEach((listener) => sdk?.event.removeListener(map, 'idle', listener))
  flyListeners = []
  flying = false
}

function setOverlaysVisible(visible) {
  overlays.forEach((overlay) => overlay.setVisible(visible))
  clusterer?.setMap(visible ? map : null)
}

// 미리 받기용 지도도 한 번만 만들고, 이후에는 중심만 옮긴다
let warmNode
let warmMap
function warmFinal(target) {
  if (!warmMap) {
    warmNode = document.createElement('div')
    Object.assign(warmNode.style, { position: 'fixed', left: '-20000px', top: '0', pointerEvents: 'none',
      width: container.value.offsetWidth + 'px', height: container.value.offsetHeight + 'px' })
    document.body.append(warmNode)
    warmMap = new sdk.Map(warmNode, { center: target, level: FOCUS_LEVEL, draggable: false })
  } else {
    warmMap.setCenter(target)
  }
}

/**
 * @param showAll 전체 경로가 보이게 맞추는 함수 (setBounds). 카카오는 setBounds 안에서 바로 idle 을 보내기도 해서
 *   듣기를 먼저 걸고 부른다. 지도가 안 움직였으면 idle 이 안 오므로 그때는 바로 출발한다.
 */
function flyTo(destination, showAll) {
  stopFly()
  const target = position(destination)
  flying = true
  setOverlaysVisible(false)
  const finish = () => {
    stopFly()
    setOverlaysVisible(true)
  }
  const go = () => {
    if (map.getLevel() <= FOCUS_LEVEL) {
      finish()
      return
    }
    warmFinal(target)   // 머무는 동안 마지막 배율 그림을 미리 받는다
    holdTimer = setTimeout(() => {
      onceIdle(finish)
      map.jump(target, FOCUS_LEVEL, { animate: { duration: FLY_MS } })
    }, HOLD_MS)
  }
  const before = map.getLevel() + '|' + map.getCenter().toString()
  let started = false
  onceIdle(() => { started = true; go() })
  showAll()
  if (!started && before === map.getLevel() + '|' + map.getCenter().toString()) {
    stopFly()
    flying = true
    go()
  }
}

async function connect() {
  if (!env.kakaoMapAppKey) return
  mapState.value = 'loading'
  try {
    sdk = await loadKakaoMaps()
    if (disposed) return
    // 지도는 한 번만 만든다 (다시 시도 · 후보 바꾸기에서 새로 만들지 않음)
    if (!map) {
      map = new sdk.Map(container.value, { center: position(props.card.arrivalPoint), level: 7 })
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
  stopFly()
  warmNode?.remove()
  warmMap = undefined
  clearMap()
  pinSearch += 1
  map = undefined
})
</script>

<template>
  <BasePanel class="route-panel" title="모두의 이동 경로" aria-label="참여자별 이동 지도">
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
      <p v-if="pinNote && mapState === 'ready' && !activePin" class="map-pin-note">{{ pinNote }}</p>
      <div v-if="clusterList" class="cluster-list" role="dialog" aria-label="이 근처 가게">
        <p class="cluster-list__head">이 근처 가게 {{ clusterList.length }}곳
          <button type="button" class="pin-card__close" aria-label="닫기" @click="clusterList = null">×</button></p>
        <ul>
          <!-- 가게 카드를 누르면 지도에 그 자리 핀 (안의 링크 · 버튼은 그대로 동작) -->
          <PlaceItem v-for="p in clusterList" :key="p.placeId" :place="p" from="도착 지점에서"
            :class="{ 'cluster-list__on': listPicked === p.raw.id }"
            @click="(e) => !e.target.closest('a, button') && pickFromList(p.raw)" />
        </ul>
      </div>
      <div v-if="activePin" class="pin-card" role="dialog" aria-label="가게 정보">
        <button type="button" class="pin-card__close" aria-label="닫기" @click="activePin = null">×</button>
        <ul class="pin-card__list"><PlaceItem :key="activePin.placeId" :place="activePin" from="도착 지점에서" /></ul>
      </div>
      <p v-if="mapState === 'loading'" class="map-message" role="status">지도 불러오는 중…</p>
      <div v-else-if="mapState === 'failed'" class="map-message" role="status">
        <p>지도를 불러오지 못했어요. 카카오맵 JavaScript 키와 사이트 도메인을 확인해 주세요.</p>
        <BaseButton @click="connect">다시 시도</BaseButton>
      </div>
    </div>
    <p v-else class="muted route-note">지도 표시에는 카카오맵 JavaScript 키 설정이 필요해요.</p>

    <!-- 12-21 상윤: 지금 보고 있는 후보의 카드를 지도 바로 아래에 -->
    <div class="below-map"><slot name="below-map" /></div>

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
            {{ route.nickname }}<template v-if="route.mine"> (나)</template><template v-if="route.origin?.name || route.originNear"> · {{ route.origin?.name || route.originNear }}</template>
          </span>
          <strong>{{ card.travel.estimated ? '약 ' : '' }}{{ route.durationMinutes }}분</strong>
          <span v-if="route.sameStation" class="muted">출발지가 도착역이에요.</span>
          <span v-else-if="route.privateRoute" class="muted">환승 {{ route.transferCount }}회 · 상세 경로 비공개</span>
          <span v-else-if="route.legs.length" class="muted">
            환승 {{ route.transferCount }}회<template v-if="route.partial"> · 집 근처 도보는 비공개</template>
          </span>
          <span v-else class="muted">교통수단 미확인 · 환승 {{ route.transferCount }}회</span>
          <span v-if="!route.withinLimit" class="muted">설정한 이동 조건 초과</span>
        </button>
        <div v-if="activeRoutes.has(route.nickname) && route.legs.length" class="route-details">
          <RouteTimeline :legs="route.legs" :color="route.color"
            :start-label="startLabel(route)"
            :end-label="arrivalLabel(card)" :total-minutes="route.durationMinutes" :transfer-count="route.transferCount" />
        </div>
      </li>
    </ul>

  </BasePanel>
</template>

<style scoped>
.route-details { padding: 14px 16px 4px; margin-top: 8px; border-radius: 18px; border: 1px solid var(--color-border); background: var(--color-surface); }
.route-steps { margin: 0; padding-inline-start: var(--space-5); }
.route-steps li { padding: var(--space-1) 0; }
.route-steps span { margin-inline-start: var(--space-2); color: var(--color-text-muted); }
.route-steps small { display: block; color: var(--color-text-muted); }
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
.map-pin-note {
  position: absolute; left: 10px; bottom: 10px; z-index: 2; margin: 0; padding: 5px 10px;
  border-radius: 999px; background: rgba(255, 255, 255, .92); color: var(--color-text);
  font-size: 12px; font-weight: 600; box-shadow: 0 1px 4px rgba(0, 0, 0, .15); pointer-events: none;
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
  height: clamp(260px, 45vw, 440px);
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
  grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr));
  gap: 14px 12px;
}
.route-item {
  font: inherit;
  color: inherit;
  padding: 14px 16px;
  background: var(--color-fill);
  border: 0;
  border-radius: 18px;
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

