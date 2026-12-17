<script setup>
import { computed, ref } from 'vue'
import { directionsUrl, placePageUrl, telHref } from './placeLinks'
import { isFavoritePlace, toggleFavoritePlace } from './placeFavorites'

/**
 * 가게 한 곳 (R-43): 이름 · 분류 · 도보, 주소 · 전화, 카카오맵(리뷰·영업시간) · 길찾기 링크.
 * W-9.6 (상윤 12-17): 글 목록 대신 왼쪽 그림 칸 + 오른쪽 하트. 카카오 장소 검색은 사진을 주지 않아 분류별 그림 칸을 쓴다.
 * 하트(좋아요)는 이 브라우저에만 저장한다 — 카카오 결과는 서버에 저장하지 않는다 (명세서 17.4).
 */
const props = defineProps({
  place: { type: Object, required: true },
  /** "역에서" | "상권 중심에서" */
  from: { type: String, default: '역에서' },
  /** 지도 표시 번호 (없으면 표시 안 함) */
  number: { type: Number, default: null },
})

const page = computed(() => placePageUrl(props.place))
const directions = computed(() => directionsUrl(props.place))
const tel = computed(() => telHref(props.place.phone))

const KINDS = [
  [/카페|커피|디저트|베이커리/, '☕', 'cafe'],
  [/술|호프|주점|포차|바|와인|이자카야/, '🍺', 'bar'],
  [/노래|오락|PC|게임/, '🎤', 'play'],
  [/보드|방탈출/, '🎲', 'board'],
  [/공원|산책|숲/, '🌳', 'park'],
  [/볼링|당구|탁구|스포츠|클라이밍/, '🎳', 'sport'],
  [/스터디|독서|도서/, '📚', 'study'],
  [/음식|식당|한식|중식|일식|양식|고기|분식|치킨|국밥|면/, '🍽️', 'food'],
]
const kind = computed(() => {
  const text = `${props.place.category ?? ''} ${props.place.detailCategory ?? ''}`
  const hit = KINDS.find(([re]) => re.test(text))
  return hit ? { emoji: hit[1], tone: hit[2] } : { emoji: '📍', tone: 'etc' }
})

const liked = ref(isFavoritePlace(props.place.placeId))
const pop = ref(false)
function like() {
  liked.value = toggleFavoritePlace(props.place)
  pop.value = false
  requestAnimationFrame(() => { pop.value = liked.value })
}
</script>

<template>
  <li class="place">
    <span class="thumb" :class="'tone-' + kind.tone" aria-hidden="true">
      <span class="thumb__emoji">{{ kind.emoji }}</span>
      <span v-if="number" class="thumb__num">{{ number }}</span>
    </span>
    <div class="body">
      <strong class="name">{{ place.name }}</strong>
      <span class="meta">{{ place.detailCategory || place.category }} · {{ from }} 도보 {{ place.walkEstimated === false ? '' : '약 ' }}{{ place.walkMinutes }}분</span>
      <span v-if="place.address" class="addr">{{ place.address }}</span>
      <span class="links">
        <a v-if="page" :href="page" target="_blank" rel="noopener noreferrer">리뷰 · 영업시간</a>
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
.place { display: grid; grid-template-columns: 64px 1fr auto; gap: 14px; align-items: center; padding: 12px 0; border-top: 1px solid var(--color-border); }
.place:first-child { border-top: 0; }
.thumb { position: relative; width: 64px; height: 64px; border-radius: 16px; display: grid; place-items: center; }
.thumb__emoji { font-size: 30px; line-height: 1; }
.thumb__num { position: absolute; top: -6px; left: -6px; min-width: 22px; height: 22px; padding: 0 6px; border-radius: 11px; display: grid; place-items: center; font-size: 11px; font-weight: 800; color: #fff; background: var(--color-text); border: 2px solid var(--color-surface); }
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
.addr { font-size: 12px; color: #b0b8c1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.links { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 6px; }
.links a { font-size: 12px; font-weight: 600; text-decoration: none; color: var(--color-text); padding: 4px 10px; border-radius: 999px; background: var(--color-fill); }
.links a:hover { background: var(--color-border); }

/* 하트: 누르면 커졌다 돌아오며 작은 점이 퍼진다 */
.heart { position: relative; width: 44px; height: 44px; padding: 0; display: grid; place-items: center; border: 0; border-radius: 50%; background: none; box-shadow: none; }
.heart svg { fill: none; stroke: #b0b8c1; stroke-width: 1.8; transition: fill .2s, stroke .2s; }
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
