<script setup>
import { computed, createApp, h, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import { arrivalNote } from '@/components/prototype/arrival'
import { loadKakaoMaps } from '@/components/prototype/loadKakaoMaps'
import { env } from '@/config/env'
import { placeSearchUrl, purposeWord, stationLabel } from '@/config/kakaoLinks'
import { fetchConfirmedRoute } from '@/api/departureApi'
import CandidateRouteMap from '@/components/prototype/CandidateRouteMap.vue'
import NearbySearch from '@/components/prototype/NearbySearch.vue'
import PlaceItem from '@/components/prototype/PlaceItem.vue'

/**
 * 확정한 만날 곳 (12-22 상윤): 추천 때처럼 사람마다 오는 경로와 주변 가게까지 한 지도에. 추천 결과가 사라진 뒤에도 보인다.
 * 경로는 서버가 준다(추천 결과가 남아 있으면 그것, 없으면 우리 노선 데이터로 그린 것). 못 받으면 위치만 있는 지도.
 */
const props = defineProps({
  place: { type: Object, required: true },
  /** { lat, lng, kind, walkCourse } 모르면 null */
  point: { type: Object, default: null },
  link: { type: String, required: true },
  shareToken: { type: String, required: true },
  /** 경로를 볼 수 있는 사람(모임 구성원)의 토큰. 로그인만 한 회원은 비어 있어도 된다 */
  token: { type: String, default: null },
  member: { type: Boolean, default: false },
  participants: { type: Array, default: () => [] },
  viewerNickname: { type: String, default: null },
  purposeCode: { type: String, default: '' },
  customPurpose: { type: Object, default: null },
})

const name = computed(() => (props.point?.walkCourse ? props.place.stationName : stationLabel(props.place.stationName)))
const note = computed(() => (props.point?.walkCourse ? '' : arrivalNote({ arrivalPoint: props.point })))
const failed = ref(false)
const word = computed(() => purposeWord(props.purposeCode, props.customPurpose))
const pinsLink = computed(() => placeSearchUrl(name.value, word.value))

// 경로: 장소나 참여자의 출발지, 공개 여부가 바뀔 때만 다시 부른다 (모임은 5초마다 다시 읽는다)
const card = ref(null)
const loaded = ref(!props.member)
const search = ref(null)
const nearby = ref([])
const routeMap = ref(null)
let asked = 0
watch(() => JSON.stringify([props.member, props.place.stationGroupId, props.place.confirmedAt,
  props.participants.map((p) => [p.id, p.nickname, p.displayLocation, p.hasLocation, p.shareRoute])]), async () => {
  const mine = ++asked
  let next = null
  if (props.member) {
    try {
      next = (await fetchConfirmedRoute(props.shareToken, props.token)).card ?? null
    } catch {
      // 위치만 있는 지도로
    }
  }
  if (mine !== asked) return
  if (next?.candidateAreaId !== card.value?.candidateAreaId) {
    nearby.value = []
    search.value = null
  }
  card.value = next
  loaded.value = true
}, { immediate: true })
const places = computed(() => (card.value?.visitCandidates?.length ? card.value.visitCandidates : nearby.value))
const placesTitle = computed(() => (card.value?.visitCandidates?.length ? '가볼 만한 곳' : '가장 가까운 곳'))
function showMap() {
  routeMap.value?.$el?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

const mapOn = computed(() => Boolean(loaded.value && !card.value && props.point && env.kakaoMapAppKey && !failed.value))

const container = ref(null)
let mascot
let observer
let drawing = 0

function clear() {
  drawing += 1
  observer?.disconnect()
  mascot?.unmount()
  observer = mascot = undefined
  container.value?.replaceChildren()
}

async function draw() {
  clear()
  if (!mapOn.value) return
  const mine = drawing
  try {
    const sdk = await loadKakaoMaps()
    await nextTick()
    if (mine !== drawing || !container.value) return
    const center = new sdk.LatLng(props.point.lat, props.point.lng)
    const map = new sdk.Map(container.value, { center, level: 4, scrollwheel: false })
    map.addControl(new sdk.ZoomControl(), sdk.ControlPosition.RIGHT)
    const pin = document.createElement('div')
    pin.style.pointerEvents = 'none'
    mascot = createApp({ render: () => h(RdvMascot, { mood: 'wave', size: 64 }) })
    mascot.mount(pin)
    new sdk.CustomOverlay({ map, position: center, content: pin, yAnchor: 0.95 })
    observer = new ResizeObserver(() => {
      map.relayout()
      map.setCenter(center)
    })
    observer.observe(container.value)
  } catch {
    if (mine === drawing) failed.value = true
  }
}
// 5초마다 모임을 다시 읽어도 같은 곳이면 지도를 새로 그리지 않는다
watch(() => [mapOn.value, props.point?.lat, props.point?.lng].join(), draw, { immediate: true, flush: 'post' })
onBeforeUnmount(clear)
</script>

<template>
  <BasePanel class="confirmed">
    <div class="head">
      <div class="where">
        <span class="label">만날 곳</span>
        <strong class="name">{{ name }}</strong>
        <span v-if="note">{{ note }}</span>
      </div>
      <div class="actions">
        <a :href="link" target="_blank" rel="noopener noreferrer" class="go" :aria-label="name + ' 카카오맵 길찾기 (새 창)'">카카오맵 길찾기</a>
        <a :href="pinsLink" target="_blank" rel="noopener noreferrer" class="go" :aria-label="name + ' ' + word + ' 카카오맵에서 보기 (새 창)'">카카오맵 {{ word }} 보기</a>
        <slot />
      </div>
    </div>
    <div v-if="mapOn" ref="container" class="map" role="region" :aria-label="name + ' 지도'"></div>
    <CandidateRouteMap v-if="card" ref="routeMap" class="routes" bare :card="card" :cards="[card]" :origins="{}" shared-meeting
      :viewer-nickname="viewerNickname" :purpose-code="purposeCode" :places="search" @nearby="nearby = $event">
      <template #below-map>
        <section v-if="places.length" :aria-label="placesTitle">
          <h4 class="places__title">{{ placesTitle }}</h4>
          <ul class="places"><PlaceItem v-for="p in places" :key="p.placeId" :place="p" :area="place.stationName" /></ul>
        </section>
        <NearbySearch :key="card.candidateAreaId" :area-id="card.candidateAreaId" :area-name="place.stationName"
          @results="search = $event" @show-map="showMap" />
      </template>
    </CandidateRouteMap>
  </BasePanel>
</template>

<style scoped>
.head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 14px 24px; }
.where { display: grid; gap: 2px; min-width: 0; }
.label { font-size: 14px; font-weight: 700; color: var(--color-accent-text); }
.name { font-size: 26px; font-weight: 800; line-height: 1.25; letter-spacing: -0.03em; overflow-wrap: anywhere; }
.actions { display: flex; flex-wrap: wrap; gap: 8px; }
.go { display: inline-flex; align-items: center; justify-content: center; min-height: 48px; padding: 0 18px; border: 2px solid var(--color-accent); border-radius: var(--radius-sm); font-weight: 700; color: var(--color-accent-text); text-decoration: none; }
.go:hover { background: var(--color-pick-band); }
.routes { scroll-margin-top: 80px; }
.places__title { margin: 0 0 4px; font-size: 18px; font-weight: 800; }
.places { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fit, minmax(min(300px, 100%), 1fr)); gap: 0 28px; }
.places > :deep(li:first-child) { border-top: 1px solid var(--color-border); }
.map { height: clamp(280px, 32vw, 380px); border-radius: 20px; overflow: hidden; isolation: isolate; background: var(--color-fill); }
@media (max-width: 600px) {
  .actions { width: 100%; }
  .actions > *, .actions :deep(.share__button) { flex: 1 1 100%; }
}
</style>
