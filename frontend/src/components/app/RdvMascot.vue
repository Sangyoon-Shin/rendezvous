<script setup>
/**
 * 랑데부 캐릭터 "랑이" — 지도 핀 모양 몸통에 얼굴 (12-19 디자인 개편).
 * mood: idle(기본) | search(돋보기 들고 두리번, 위치 찾는 중) | cheer(두 팔 들고 폴짝, 결과 나옴) | wave(손 흔들기)
 * holding: 없음 | calendar(시간 정하는 곳) | map(위치 정하는 곳) | yes(가능하다는 O 팻말) — 오른손에 든다
 * 움직임 줄이기 설정이면 움직이지 않는다. 장식이라 aria-hidden.
 */
import { computed } from 'vue'

const props = defineProps({
  mood: { type: String, default: 'idle' },
  size: { type: Number, default: 96 },
  holding: { type: String, default: '' },
})

let seq = 0
const uid = `rdv-m-${Date.now().toString(36)}-${seq++}-${Math.random().toString(36).slice(2, 6)}`
const body = `${uid}-body`
const shine = `${uid}-shine`

const armsUp = computed(() => props.mood === 'cheer' && !props.holding)
// 물건을 들면 오른쪽으로 그림이 넓어진다
const box = computed(() => (props.holding ? '0 0 150 134' : '0 0 120 134'))
const widthScale = computed(() => (props.holding ? 1.25 : 1))
</script>

<template>
  <span class="mascot" :class="'mascot--' + mood" :style="{ width: size * widthScale + 'px', height: size * 1.12 + 'px' }" aria-hidden="true">
    <svg :viewBox="box" width="100%" height="100%">
      <defs>
        <linearGradient :id="body" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stop-color="#ffc0dd" />
          <stop offset=".55" stop-color="#dcc2ff" />
          <stop offset="1" stop-color="#b79cff" />
        </linearGradient>
        <radialGradient :id="shine" cx=".32" cy=".24" r=".5">
          <stop offset="0" stop-color="#fff" stop-opacity=".55" />
          <stop offset="1" stop-color="#fff" stop-opacity="0" />
        </radialGradient>
      </defs>

      <ellipse class="mascot__shadow" cx="60" cy="128" rx="22" ry="4.5" fill="#000" opacity=".12" />

      <g class="mascot__figure">
        <!-- 팔 (몸통 뒤) -->
        <g v-if="armsUp">
          <ellipse cx="12" cy="34" rx="7" ry="12" transform="rotate(-28 12 34)" fill="#ffc9e1" stroke="#fff" stroke-width="2" />
          <ellipse cx="108" cy="34" rx="7" ry="12" transform="rotate(28 108 34)" fill="#c7adff" stroke="#fff" stroke-width="2" />
        </g>
        <g v-else>
          <g class="mascot__left-arm"><ellipse cx="9" cy="70" rx="7" ry="11" transform="rotate(30 9 70)" fill="#ffc9e1" stroke="#fff" stroke-width="2" /></g>
          <g v-if="!holding" class="mascot__right-arm"><ellipse cx="111" cy="70" rx="7" ry="11" transform="rotate(-30 111 70)" fill="#c7adff" stroke="#fff" stroke-width="2" /></g>
        </g>

        <!-- 몸통: 통통한 지도 핀 (12-19: 형 의견으로 파스텔 베리 — 연분홍 → 연보라) -->
        <path d="M60 6C89 6 108 27 108 54c0 30-27 50-42 70-3 4-9 4-12 0C39 104 12 84 12 54 12 27 31 6 60 6Z" :fill="`url(#${body})`" stroke="#a98af0" stroke-opacity=".35" stroke-width="2" />
        <path d="M60 6C89 6 108 27 108 54c0 30-27 50-42 70-3 4-9 4-12 0C39 104 12 84 12 54 12 27 31 6 60 6Z" :fill="`url(#${shine})`" />
        <ellipse cx="38" cy="26" rx="9" ry="5" transform="rotate(-30 38 26)" fill="#fff" opacity=".45" />

        <!-- 얼굴 -->
        <g class="mascot__face">
          <template v-if="mood === 'cheer'">
            <path d="M38 52q6-8 12 0M70 52q6-8 12 0" stroke="#2b1640" stroke-width="4" stroke-linecap="round" fill="none" />
            <path d="M48 64h24q-2 14-12 14t-12-14Z" fill="#2b1640" />
            <path d="M54 72q6 4 12 0" stroke="#ff8fbf" stroke-width="4" stroke-linecap="round" fill="none" />
          </template>
          <template v-else>
            <g class="mascot__eyes">
              <ellipse cx="44" cy="52" rx="5" ry="6.5" fill="#2b1640" />
              <ellipse cx="76" cy="52" rx="5" ry="6.5" fill="#2b1640" />
              <circle cx="46" cy="49.5" r="1.8" fill="#fff" />
              <circle cx="78" cy="49.5" r="1.8" fill="#fff" />
            </g>
            <path d="M52 66q8 8 16 0" stroke="#2b1640" stroke-width="4" stroke-linecap="round" fill="none" />
          </template>
          <ellipse cx="33" cy="63" rx="6" ry="3.6" fill="#ff9cc6" opacity=".75" />
          <ellipse cx="87" cy="63" rx="6" ry="3.6" fill="#ff9cc6" opacity=".75" />
        </g>

        <!-- 달력 들기 (시간) -->
        <g v-if="holding === 'calendar'" class="mascot__item" transform="rotate(8 118 86)">
          <rect x="96" y="64" width="44" height="42" rx="8" fill="#fff" stroke="#e7e1f3" stroke-width="2" />
          <path d="M96 72a8 8 0 0 1 8-8h28a8 8 0 0 1 8 8v4H96Z" fill="#8b5cf6" />
          <rect x="105" y="59" width="5" height="10" rx="2.5" fill="#ffc83d" />
          <rect x="126" y="59" width="5" height="10" rx="2.5" fill="#ffc83d" />
          <g fill="#ece8f5">
            <rect x="102" y="82" width="8" height="7" rx="2" /><rect x="114" y="82" width="8" height="7" rx="2" />
            <rect x="102" y="93" width="8" height="7" rx="2" /><rect x="126" y="93" width="8" height="7" rx="2" />
          </g>
          <rect x="126" y="82" width="8" height="7" rx="2" fill="#ff7ab6" />
          <rect x="114" y="93" width="8" height="7" rx="2" fill="#ff7ab6" />
        </g>
        <!-- 지도 들기 (위치) -->
        <g v-if="holding === 'map'" class="mascot__item" transform="rotate(-6 118 86)">
          <path d="M94 66l15-5 15 5 15-5v40l-15 5-15-5-15 5Z" fill="#fff" stroke="#e7e1f3" stroke-width="2" stroke-linejoin="round" />
          <path d="M109 61v40m15-35v40" stroke="#e7e1f3" stroke-width="2" />
          <path d="M94 88c8-4 14 2 22-2s14-6 23-3" stroke="#9cc7ff" stroke-width="4" fill="none" stroke-linecap="round" />
          <circle cx="102" cy="74" r="4" fill="#bfe8c8" />
          <path d="M100 98c6-8 14-12 22-16" stroke="#ff7ab6" stroke-width="2.5" stroke-dasharray="3 3" fill="none" stroke-linecap="round" />
          <path d="M127 74c0-3 2-5 4.5-5s4.5 2 4.5 5c0 3.5-4.5 8-4.5 8s-4.5-4.5-4.5-8Z" fill="#8b5cf6" />
          <circle cx="131.5" cy="74" r="1.6" fill="#fff" />
        </g>
        <!-- O 팻말 들기 (모두 가능) -->
        <g v-if="holding === 'yes'" class="mascot__item" transform="rotate(6 120 96)">
          <rect x="117" y="66" width="6" height="50" rx="3" fill="#a98af0" />
          <rect x="97" y="22" width="46" height="48" rx="11" fill="#fff" stroke="#d9cdf5" stroke-width="2.5" />
          <circle cx="120" cy="46" r="13" fill="none" stroke="#c6f22e" stroke-width="7" />
        </g>
        <!-- 든 팔 (물건 앞) -->
        <ellipse v-if="holding" :cx="holding === 'yes' ? 110 : 100" cy="86" rx="7" ry="10" :transform="holding === 'yes' ? 'rotate(-60 110 86)' : 'rotate(-60 100 86)'" fill="#c7adff" stroke="#fff" stroke-width="2" />

        <!-- 돋보기 (찾는 중) -->
        <g v-if="mood === 'search'" class="mascot__lens">
          <path d="M104 84l12 14" stroke="#2b1640" stroke-width="6" stroke-linecap="round" />
          <circle cx="96" cy="74" r="13" fill="#fff" fill-opacity=".55" stroke="#2b1640" stroke-width="5" />
          <path d="M90 69q3-4 8-3" stroke="#fff" stroke-width="3" stroke-linecap="round" fill="none" />
        </g>
      </g>

      <!-- 반짝이 (결과 나옴) -->
      <g v-if="mood === 'cheer'" class="mascot__sparks">
        <path d="M8 14l3 7 7 3-7 3-3 7-3-7-7-3 7-3Z" fill="#ffc83d" />
        <path d="M110 8l2 5 5 2-5 2-2 5-2-5-5-2 5-2Z" fill="#ff7ab6" />
        <circle cx="114" cy="40" r="3" fill="#8b5cf6" />
        <circle cx="4" cy="46" r="2.5" fill="#34d399" />
      </g>
    </svg>
  </span>
</template>

<style scoped>
.mascot { display: inline-block; flex: none; line-height: 0; }
.mascot svg { overflow: visible; }
.mascot__figure { transform-origin: 60px 124px; }
.mascot--idle .mascot__figure { animation: breathe 3.2s ease-in-out infinite; }
.mascot--search .mascot__figure { animation: hunt 1.6s ease-in-out infinite; }
.mascot--search .mascot__eyes { animation: look 1.6s ease-in-out infinite; }
.mascot--search .mascot__shadow { animation: shadow 1.6s ease-in-out infinite; transform-origin: 60px 128px; }
.mascot--cheer .mascot__figure { animation: hop .9s cubic-bezier(.3,.7,.4,1) infinite; }
.mascot--cheer .mascot__shadow { animation: shadow .9s cubic-bezier(.3,.7,.4,1) infinite; transform-origin: 60px 128px; }
.mascot--cheer .mascot__sparks { animation: twinkle 1.2s ease-in-out infinite; transform-origin: 60px 60px; }
.mascot--wave .mascot__right-arm { animation: wave 1s ease-in-out infinite; transform-origin: 104px 78px; }
/* 12-21: 왼팔도 반대 방향으로 엇갈려 흔든다 */
.mascot--wave .mascot__left-arm { animation: wave-left 1s ease-in-out .5s infinite; transform-origin: 16px 78px; }
.mascot--wave .mascot__figure { animation: breathe 3.2s ease-in-out infinite; }

@keyframes breathe { 0%, 100% { transform: scale(1, 1); } 50% { transform: scale(1.02, .98); } }
@keyframes hunt { 0%, 100% { transform: translateY(0) rotate(-5deg); } 50% { transform: translateY(-6px) rotate(5deg); } }
@keyframes look { 0%, 100% { transform: translateX(-3px); } 50% { transform: translateX(3px); } }
@keyframes hop { 0%, 100% { transform: translateY(0) scale(1.04, .96); } 45% { transform: translateY(-16px) scale(.97, 1.03); } }
@keyframes shadow { 0%, 100% { transform: scale(1); opacity: .12; } 45%, 50% { transform: scale(.75); opacity: .07; } }
@keyframes twinkle { 0%, 100% { opacity: .4; transform: scale(.94); } 50% { opacity: 1; transform: scale(1.04); } }
@keyframes wave { 0%, 100% { transform: rotate(0deg); } 50% { transform: rotate(-50deg); } }
@keyframes wave-left { 0%, 100% { transform: rotate(0deg); } 50% { transform: rotate(50deg); } }

@media (prefers-reduced-motion: reduce) {
  .mascot * { animation: none !important; }
}
</style>
