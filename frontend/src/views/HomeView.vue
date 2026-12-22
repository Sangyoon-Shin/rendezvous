<script setup>
import { RouterLink } from 'vue-router'
import RdvMascot from '@/components/app/RdvMascot.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { useAuthStore } from '@/stores/auth'

/**
 * 홈 (12-19 개편 3차, 상윤): 첫 화면 하나로 꽉 채운다. 왼쪽 큰 제목 · 모임 만들기, 오른쪽(웹) · 아래(폰)는
 * 가장자리로 갈수록 투명해지는 지도 위에 사람마다 다른 색 경로가 출발역에서 뻗어 나와 가운데로 모이고, 그 자리에 랑이.
 * "이렇게 써요" · 자주 묻는 질문은 상단 메뉴 "사용법"(GuideView) 으로 옮겼다.
 */
const auth = useAuthStore()
const CENTER = [430, 300]
const ROUTES = [
  { key: 'a', station: '홍대입구', min: 24, from: '#ff9a5c', to: '#ff4f9a', start: [150, 140],
    d: 'M150 140 C220 150 255 205 325 238 S400 285 430 300', label: [96, 100] },
  { key: 'b', station: '여의도', min: 21, from: '#a78bfa', to: '#7c3aed', start: [110, 470],
    d: 'M110 470 C150 405 205 382 280 362 S392 322 430 300', label: [60, 505] },
  { key: 'c', station: '혜화', min: 25, from: '#c084fc', to: '#8b5cf6', start: [570, 86],
    d: 'M570 86 C548 145 505 172 484 212 S446 270 430 300', label: [588, 70] },
  { key: 'd', station: '잠실', min: 31, from: '#ffb056', to: '#ff6fae', start: [840, 430],
    d: 'M840 430 C760 470 676 462 600 402 S482 322 430 300', label: [760, 470] },
]
// 옅은 도로망 (굵은 길 · 가는 길) — 실제 지도가 아닌 그림
const ROADS = [
  'M-20 210 C140 190 300 230 470 200 S760 160 940 190', 'M-20 380 C180 360 320 400 520 370 S780 330 940 350',
  'M180 -20 C200 120 230 260 220 400 S200 560 210 600', 'M650 -20 C620 140 640 260 600 380 S560 520 580 600',
  'M-20 90 C160 110 330 70 520 110 S800 120 940 80', 'M380 -20 C400 120 360 220 420 330 S470 500 440 600',
  'M-20 520 C200 500 420 540 640 500 S860 470 940 500', 'M760 -20 C780 120 820 240 800 360 S820 520 840 600',
]
const MINOR = [
  'M60 -20 L120 600', 'M300 -20 L280 600', 'M520 -20 L560 600', 'M880 -20 L860 600',
  'M-20 150 L940 130', 'M-20 300 L940 280', 'M-20 450 L940 430',
]
const SUBWAY = [
  { c: '#00a84d', d: 'M-20 260 C200 250 360 330 520 300 S760 220 940 260' },
  { c: '#0052a4', d: 'M250 -20 C270 160 300 300 330 420 S360 560 370 600' },
  { c: '#996cac', d: 'M940 140 C760 180 620 260 470 330 S200 470 60 600' },
  { c: '#ef7c1c', d: 'M-20 120 C180 160 360 140 520 190 S800 300 940 320' },
]
</script>

<template>
  <section class="hero" aria-labelledby="home-title">
    <div class="hero__map" role="img" aria-label="네 친구의 출발역에서 각자 다른 색 경로가 뻗어 나와 가운데 역에서 만나는 지도 그림">
      <svg viewBox="0 0 900 560" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
        <defs>
          <linearGradient v-for="r in ROUTES" :id="'rg-' + r.key" :key="r.key" gradientUnits="userSpaceOnUse"
            :x1="r.start[0]" :y1="r.start[1]" :x2="CENTER[0]" :y2="CENTER[1]">
            <stop offset="0" :stop-color="r.from" /><stop offset="1" :stop-color="r.to" />
          </linearGradient>
          <filter id="glow" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="6" /></filter>
          <radialGradient id="spot"><stop offset="0" stop-color="#ff4f9a" stop-opacity=".35" /><stop offset="1" stop-color="#ff4f9a" stop-opacity="0" /></radialGradient>
        </defs>
        <rect width="900" height="560" class="m-ground" />
        <g class="m-park"><ellipse cx="700" cy="150" rx="90" ry="46" /><ellipse cx="120" cy="300" rx="70" ry="38" /><ellipse cx="470" cy="80" rx="54" ry="28" /><ellipse cx="560" cy="480" rx="80" ry="34" /></g>
        <path class="m-river" d="M-20 340 C120 300 220 360 340 330 S540 250 660 300 S830 380 940 330" />
        <g class="m-minor"><path v-for="(d, i) in MINOR" :key="'n' + i" :d="d" /></g>
        <g class="m-road"><path v-for="(d, i) in ROADS" :key="'r' + i" :d="d" /></g>
        <g class="m-subway"><path v-for="(s, i) in SUBWAY" :key="'s' + i" :d="s.d" :stroke="s.c" /></g>

        <circle class="m-spot" :cx="CENTER[0]" :cy="CENTER[1]" r="70" fill="url(#spot)" />
        <!-- 경로: 빛 번짐 한 겹 + 선 한 겹, 출발역에서 가운데로 그려진다 -->
        <g v-for="(r, i) in ROUTES" :key="'p' + r.key" class="m-route" :style="{ '--delay': 0.35 + i * 0.25 + 's' }">
          <path :d="r.d" :stroke="`url(#rg-${r.key})`" pathLength="1" class="m-route__glow" filter="url(#glow)" />
          <path :d="r.d" :stroke="`url(#rg-${r.key})`" pathLength="1" class="m-route__line" />
        </g>
        <g v-for="(r, i) in ROUTES" :key="'s' + r.key" class="m-start" :style="{ '--delay': 0.2 + i * 0.25 + 's' }">
          <circle :cx="r.start[0]" :cy="r.start[1]" r="11" fill="#fff" :stroke="r.from" stroke-width="5" />
        </g>
      </svg>
      <span v-for="(r, i) in ROUTES" :key="'l' + r.key" class="m-label"
        :style="{ '--x': r.label[0] / 9 + '%', top: r.label[1] / 5.6 + '%', '--delay': 0.3 + i * 0.25 + 's' }">
        <i :style="{ background: r.to }"></i>{{ r.station }} <b>{{ r.min }}분</b>
      </span>
      <div class="m-center" :style="{ left: CENTER[0] / 9 + '%', top: CENTER[1] / 5.6 + '%' }">
        <span class="m-center__bubble">여기서 만나요!</span>
        <RdvMascot class="m-center__mascot" mood="wave" :size="100" />
        <span class="m-center__name">공덕 평균 25분</span>
      </div>
    </div>

    <div class="hero__inner">
      <div class="hero__text">
        <h1 id="home-title">우리 <mark class="hl">어디서</mark><br />만날까?</h1>
        <p class="hero__lead">각자 출발역을 알려 주세요.<br />모두가 오기 좋은 곳을 찾아드려요.</p>
        <div class="hero__cta">
          <RouterLink to="/meetings/new" class="btn-big" data-tour="home-create"><RdvIcon name="plus" :size="20" :stroke="2.4" /> 모임 만들기</RouterLink>
          <RouterLink to="/prototype" class="btn-sub" data-tour="home-quick" aria-describedby="quick-help"><RdvIcon name="search" :size="18" :stroke="2.2" /> {{ auth.loggedIn ? '모임 없이' : '로그인 없이' }} 바로 찾아보기</RouterLink>
          <p id="quick-help" class="hero__help">나와 친구들이 출발하는 역을 넣으면,<br />다 같이 만나기 좋은 곳을 알려 드려요.</p>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped>
/* 첫 화면을 꽉: 본문 폭 밖까지 지도를 펼치고(전체 폭), 글은 본문 폭 안 왼쪽 */
.hero { position: relative; width: 100vw; margin-left: calc(50% - 50vw); margin-top: -28px; margin-bottom: -56px;
  min-height: calc(100dvh - 64px); display: grid; align-items: center; overflow: hidden; }
.hero__inner { position: relative; z-index: 1; width: 100%; max-width: 1080px; margin: 0 auto; padding: 48px 24px; pointer-events: none; }
.hero__text { max-width: 470px; pointer-events: auto; }
h1 { margin: 0; font-size: clamp(38px, 5.4vw, 66px); font-weight: 800; line-height: 1.17; letter-spacing: -0.045em; }
.hero__lead { margin: 20px 0 0; font-size: clamp(16px, 1.6vw, 20px); color: var(--color-text-muted); line-height: 1.6; }
.hero__cta { display: grid; gap: 10px; margin-top: 36px; max-width: 400px; }
.btn-big { display: flex; align-items: center; justify-content: center; gap: 8px; min-height: 60px; border-radius: var(--radius-sm); font-size: 18px; font-weight: 700; text-decoration: none;
  background: var(--color-primary); color: var(--color-on-primary);  transition: transform .12s, filter .15s; }
.btn-big:hover { background: var(--color-primary-hover); }
.btn-big:active { transform: scale(.98); }
/* 빠른 추천 입구: 위 메뉴에서 빼고 홈에서 보조 버튼으로 */
.btn-sub { display: flex; align-items: center; justify-content: center; gap: 8px; min-height: 52px; border-radius: var(--radius-sm); font-size: 16px; font-weight: 700; text-decoration: none;
  background: var(--color-fill); color: var(--color-text); transition: transform .12s, background-color .15s; }
.btn-sub:hover { background: var(--color-border); }
.btn-sub:active { transform: scale(.98); }
.hero__help { margin: 0; text-align: center; font-size: 14px; line-height: 1.55; color: var(--color-text-muted); }

/* 지도: 오른쪽 넓게, 가장자리로 갈수록 투명 */
.hero__map { position: absolute; top: 50%; right: 1vw; width: 60vw; max-width: 1060px; aspect-ratio: 900 / 560; transform: translateY(-50%); }
/* 투명해지는 건 지도 그림만 (역 이름표 · 랑이는 또렷하게) */
.hero__map svg { position: absolute; inset: 0; width: 100%; height: 100%;
  -webkit-mask-image: radial-gradient(ellipse 56% 54% at 50% 50%, #000 52%, transparent 100%);
  mask-image: radial-gradient(ellipse 56% 54% at 50% 50%, #000 52%, transparent 100%); }
.m-ground { fill: #f1f2f5; }
.m-park ellipse { fill: #e3f1e0; }
.m-river { fill: none; stroke: #d3e6f6; stroke-width: 34; stroke-linecap: round; }
.m-minor path { fill: none; stroke: #fff; stroke-width: 2; }
.m-road path { fill: none; stroke: #fff; stroke-width: 6; stroke-linecap: round; }
.m-subway path { fill: none; stroke-width: 2.4; opacity: .28; }
.m-spot { animation: spot 2.6s ease-in-out 2s infinite; transform-origin: 430px 300px; opacity: 0; animation-fill-mode: both; }
@keyframes spot { 0% { opacity: .6; transform: scale(.9); } 50% { opacity: 1; transform: scale(1.15); } 100% { opacity: .6; transform: scale(.9); } }
.m-route path { fill: none; stroke-linecap: round; stroke-linejoin: round; stroke-dasharray: 1; stroke-dashoffset: 1;
  animation: grow 1.5s cubic-bezier(.55,.05,.25,1) var(--delay) forwards; }
.m-route__line { stroke-width: 6; }
.m-route__glow { stroke-width: 14; opacity: .45; }
@keyframes grow { to { stroke-dashoffset: 0; } }
.m-start { opacity: 0; transform-box: fill-box; transform-origin: center; animation: pin .45s cubic-bezier(.3,1.6,.5,1) var(--delay) forwards; }
@keyframes pin { from { opacity: 0; transform: scale(.2); } to { opacity: 1; transform: none; } }
.m-label { position: absolute; left: var(--x); display: inline-flex; align-items: center; gap: 6px; padding: 6px 12px; border-radius: 12px; background: rgb(255 255 255 / .95);
  box-shadow: 0 8px 20px -10px rgb(40 20 70 / .35); font-size: 14px; color: #6e6e69; white-space: nowrap; opacity: 0;
  animation: fade .4s ease var(--delay) forwards; }
.m-label i { width: 8px; height: 8px; border-radius: 50%; }
.m-label b { color: #161616; }
@keyframes fade { from { opacity: 0; transform: translateY(6px); } to { opacity: 1; transform: none; } }
.m-center { position: absolute; transform: translate(-50%, -88%); display: grid; justify-items: center; }
.m-center__bubble { margin-bottom: 4px; padding: 7px 14px; border-radius: 999px; background: var(--color-primary); color: #fff; font-size: 14px; font-weight: 800; white-space: nowrap;
  box-shadow: 0 10px 22px -10px rgb(255 79 154 / .8); opacity: 0; animation: pop .5s cubic-bezier(.3,1.6,.5,1) 2.2s forwards; }
.m-center__mascot { opacity: 0; animation: drop .7s cubic-bezier(.3,1.4,.5,1) 1.8s forwards; }
.m-center__name { margin-top: 4px; padding: 4px 12px; border-radius: 10px; background: #fff; font-size: 13px; font-weight: 700; color: #161616; box-shadow: 0 6px 16px -8px rgb(0 0 0 / .3);
  opacity: 0; animation: fade .4s ease 2.3s forwards; }
@keyframes drop { from { opacity: 0; transform: translateY(-70px); } to { opacity: 1; transform: none; } }
@keyframes pop { from { opacity: 0; transform: scale(.4); } to { opacity: 1; transform: none; } }
:root[data-theme='dark'] .m-ground { fill: #1b1f26; }
:root[data-theme='dark'] .m-park ellipse { fill: #1f2d24; }
:root[data-theme='dark'] .m-river { stroke: #1d2b3a; }
:root[data-theme='dark'] .m-minor path, :root[data-theme='dark'] .m-road path { stroke: #262b33; }

/* 폰 · 좁은 화면: 글 위, 지도 아래 (반응형만 맞춰 둠) */
.br-wide { display: none; }
@media (min-width: 1024px) { .br-wide { display: inline; } }
@media (max-width: 899px) {
  .hero { min-height: 0; display: flex; flex-direction: column; }
  .hero__inner { padding: 20px 20px 0; }
  .hero__map { position: relative; order: 2; top: auto; transform: none; right: auto; flex: none; align-self: center; width: 140%; height: auto; margin-top: 8px; }
  /* 지도가 화면보다 넓어(140%) 양 끝 이름표가 잘리므로 보이는 폭 안으로 당긴다 */
  .m-label { font-size: 12px; padding: 4px 9px; left: clamp(16%, var(--x), 84% - 104px); }
}
@media (max-width: 767px) { .hero { margin-top: -12px; margin-bottom: 0; } }
/* 작은 폰은 지도가 낮아 말풍선이 위 설명 글에 닿는다 */
@media (max-width: 380px) { .hero__map { margin-top: 32px; } }
@media (prefers-reduced-motion: reduce) {
  .m-route path { animation: none; stroke-dashoffset: 0; }
  .m-start, .m-label, .m-center__bubble, .m-center__mascot, .m-center__name, .m-spot { animation: none; opacity: 1; }
}
</style>
