<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { fetchPlacePhoto } from '@/api/prototypeApi'
import { directionsUrl, placePageUrl, telHref } from './placeLinks'
import { isFavoritePlace, toggleFavoritePlace } from './placeFavorites'

/**
 * 가게 한 곳 (R-43): 이름 · 분류 · 도보, 카카오맵 가게 정보(리뷰 · 영업시간) · 길찾기 · 전화 링크.
 * W-9.6 (상윤 12-17): 글 목록 대신 왼쪽 그림 칸 + 오른쪽 하트.
 * 12-19 개편: 화면에 보이면 가게 사진을 한 장 불러와(카카오 이미지 검색, 서버 저장 없음) 그림 칸에 넣는다. 없으면 분류 아이콘.
 * 하트(좋아요)는 이 브라우저에만 저장한다 — 카카오 결과는 서버에 저장하지 않는다 (명세서 17.4).
 */
const props = defineProps({
  place: { type: Object, required: true },
  /** 지도 표시 번호 (없으면 표시 안 함) */
  number: { type: Number, default: null },
  /** 가까운 역 이름. 좋아요할 때 함께 적어 두어 마이페이지 목록에서 어디 가게인지 알 수 있게 */
  area: { type: String, default: '' },
})

const page = computed(() => placePageUrl(props.place))
const directions = computed(() => directionsUrl(props.place))
const tel = computed(() => telHref(props.place.phone))

const KINDS = [
  [/카페|커피|디저트|베이커리/, 'cafe', 'cafe'],
  [/술|호프|주점|포차|바|와인|이자카야/, 'bar', 'bar'],
  [/노래|오락|PC|게임/, 'mic', 'play'],
  [/보드|방탈출/, 'dice', 'board'],
  [/공원|산책|숲/, 'park', 'park'],
  [/볼링|당구|탁구|스포츠|클라이밍/, 'ball', 'sport'],
  [/스터디|독서|도서/, 'book', 'study'],
  [/음식|식당|한식|중식|일식|양식|고기|분식|치킨|국밥|면/, 'food', 'food'],
]
const kind = computed(() => {
  const saved = props.place.icon && KINDS.find(([, icon]) => icon === props.place.icon)
  if (saved) return { icon: saved[1], tone: saved[2] }
  const text = `${props.place.category ?? ''} ${props.place.detailCategory ?? ''}`
  const hit = KINDS.find(([re]) => re.test(text))
  return hit ? { icon: hit[1], tone: hit[2] } : { icon: 'pin', tone: 'etc' }
})

// 화면에 들어오면 사진을 부른다 (목록 전체를 한꺼번에 부르지 않게)
const root = ref(null)
const photo = ref(null)
const photoOk = ref(false)
let io
onMounted(() => {
  io = new IntersectionObserver(async ([e]) => {
    if (!e.isIntersecting) return
    io.disconnect()
    const r = await fetchPlacePhoto(props.place.name, props.place.address ?? (props.area || undefined))
    photo.value = r?.url ?? null
  }, { rootMargin: '200px' })
  io.observe(root.value)
})
onBeforeUnmount(() => io?.disconnect())

const liked = ref(isFavoritePlace(props.place.placeId))
const pop = ref(false)
function like() {
  liked.value = toggleFavoritePlace(props.place, { area: props.area, icon: kind.value.icon })
  pop.value = false
  requestAnimationFrame(() => { pop.value = liked.value })
}
</script>

<template>
  <li ref="root" class="place">
    <span class="thumb" :class="'tone-' + kind.tone" aria-hidden="true">
      <RdvIcon class="thumb__icon" :name="kind.icon" :size="28" />
      <img v-if="photo" class="thumb__img" :class="{ ok: photoOk }" :src="photo" alt="" loading="lazy"
        referrerpolicy="no-referrer" @load="photoOk = true" @error="photo = null" />
      <span v-if="number" class="thumb__num">{{ number }}</span>
    </span>
    <div class="body">
      <strong class="name">{{ place.name }}</strong>
      <span v-if="place.walkMinutes == null" class="meta">{{ place.detailCategory || place.category || (area && `${area} 근처`) }}</span>
      <span v-else class="meta"><b class="cat">{{ place.detailCategory || place.category }}</b> 도보 {{ place.walkEstimated === false ? '' : '약 ' }}{{ place.walkMinutes }}분</span>
      <span class="links">
        <a v-if="page" :href="page" target="_blank" rel="noopener noreferrer">가게 정보</a>
        <a v-if="directions" :href="directions" target="_blank" rel="noopener noreferrer">길찾기</a>
        <a v-if="tel" :href="tel">전화</a>
      </span>
    </div>
    <button type="button" class="heart" :class="{ on: liked, pop }" :aria-pressed="String(liked)"
            :aria-label="liked ? `${place.name} 좋아요 취소` : `${place.name} 좋아요`" @click="like">
      <svg width="24" height="24" viewBox="0 0 24 24" aria-hidden="true">
        <path d="M12 20.5s-7.5-4.6-9.3-9.3C1.4 7.7 3.6 4.5 7 4.5c2 0 3.4 1.1 5 3 1.6-1.9 3-3 5-3 3.4 0 5.6 3.2 4.3 6.7-1.8 4.7-9.3 9.3-9.3 9.3z" />
      </svg>
      <span class="burst" aria-hidden="true"><i v-for="n in 6" :key="n"></i></span>
    </button>
  </li>
</template>

<style scoped>
.place { display: grid; grid-template-columns: 64px 1fr auto; gap: 12px; align-items: center; padding: 12px 0; border-top: 1px solid var(--color-border); }
.place:first-child { border-top: 0; }
.thumb { position: relative; width: 64px; height: 64px; border-radius: var(--radius-sm); display: grid; place-items: center; overflow: visible; color: rgb(0 0 0 / .55); }
.thumb__icon { opacity: .8; }
.thumb__img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; border-radius: inherit; opacity: 0; transition: opacity .3s; }
.thumb__img.ok { opacity: 1; }
.thumb__num { position: absolute; z-index: 1; top: -6px; left: -6px; min-width: 22px; height: 22px; padding: 0 6px; border-radius: 11px; display: grid; place-items: center; font-size: 11px; font-weight: 800; color: #fff; background: var(--color-primary); border: 2px solid var(--color-surface); }
.tone-food { background: linear-gradient(140deg, #ffe7d6, #ffd0b5); }
.tone-cafe { background: linear-gradient(140deg, #f3e6d8, #e6cdb2); }
.tone-bar { background: linear-gradient(140deg, #fff3c4, #ffd86b); }
.tone-play { background: linear-gradient(140deg, #ffe0f0, #ffb8dc); }
.tone-board { background: linear-gradient(140deg, #e8e0ff, #cbb8ff); }
.tone-park { background: linear-gradient(140deg, #dcf6e6, #aee8c6); }
.tone-sport { background: linear-gradient(140deg, #dceeff, #b3d8ff); }
.tone-study { background: linear-gradient(140deg, #e6ecf5, #c9d5e6); }
.tone-etc { background: var(--color-fill); }
.body { display: grid; gap: 2px; min-width: 0; }
.name { font-size: 16px; font-weight: 700; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.meta { font-size: 13px; color: var(--color-text-muted); }
.cat { color: var(--color-text); font-weight: 700; }
.links { display: flex; flex-wrap: wrap; gap: 2px 12px; margin-top: 2px; }
.links a { font-size: 13px; font-weight: 600; text-decoration: none; color: var(--color-accent-text); padding: 4px 0; }
.links a:hover { text-decoration: underline; text-underline-offset: 3px; }

@media (max-width: 767px) {
  .place { grid-template-columns: 52px 1fr auto; gap: 10px; }
  .thumb { width: 52px; height: 52px; }
  .links { column-gap: 12px; margin: -2px 0 -6px; }
  /* 손가락으로 누르기 쉽게 위아래로 넓힌다 */
  .links a { padding: 8px 0; }
}

/* 작은 폰의 후보 카드 안: 거리와 전화 링크가 다음 줄로 떨어지지 않게 */
@media (max-width: 400px) {
  .place { grid-template-columns: 44px 1fr 36px; gap: 8px; }
  .thumb { width: 44px; height: 44px; }
  .place .heart { width: 40px; margin-right: -4px; }
  .links { column-gap: 9px; }
}

/* 하트: 누르면 커졌다 돌아오며 작은 점이 퍼진다 */
.heart { position: relative; width: 44px; height: 44px; padding: 0; display: grid; place-items: center; border: 0; border-radius: 50%; background: none; box-shadow: none; }
.heart svg { fill: none; stroke: var(--color-text-subtle); stroke-width: 1.8; transition: fill .2s, stroke .2s; }
.heart.on svg { fill: #ff4f7a; stroke: #ff4f7a; }
.heart.pop svg { animation: heart-pop .45s cubic-bezier(.2,1.6,.4,1); }
.burst { position: absolute; inset: 0; pointer-events: none; }
.burst i { position: absolute; left: 50%; top: 50%; width: 5px; height: 5px; margin: -2.5px; border-radius: 50%; background: #ff4f7a; opacity: 0; }
.heart.pop .burst i { animation: burst .55s ease-out forwards; }
.heart.pop .burst i:nth-child(1) { --dx: 0px; --dy: -20px; }
.heart.pop .burst i:nth-child(2) { --dx: 17px; --dy: -10px; background: #a855f7; }
.heart.pop .burst i:nth-child(3) { --dx: 17px; --dy: 10px; }
.heart.pop .burst i:nth-child(4) { --dx: 0px; --dy: 20px; background: #ffb547; }
.heart.pop .burst i:nth-child(5) { --dx: -17px; --dy: 10px; }
.heart.pop .burst i:nth-child(6) { --dx: -17px; --dy: -10px; background: #a855f7; }
@keyframes heart-pop { 0% { transform: scale(.6); } 60% { transform: scale(1.25); } 100% { transform: scale(1); } }
@keyframes burst { 0% { opacity: 1; transform: translate(0, 0) scale(1); } 100% { opacity: 0; transform: translate(var(--dx), var(--dy)) scale(.4); } }
@media (prefers-reduced-motion: reduce) { .heart.pop svg, .heart.pop .burst i { animation: none; } }
</style>
