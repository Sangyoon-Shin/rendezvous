<script setup>
import { RouterLink } from 'vue-router'
import RdvMascot from '@/components/app/RdvMascot.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'

/**
 * 홈 (12-19 개편 2차, 상윤: ufree 참고, 위치 찾기가 메인).
 * 첫 화면 = 큰 제목 + 지도 그림(사람마다 다른 색 경로가 가운데로 모이고 그 자리에 랑이) + 모임 만들기.
 * 아래로 "이렇게 써요"(3단계 그림) · 자주 묻는 질문.
 */
const ROUTES = [
  { key: 'A', station: '홍대입구역', min: 24, color: '#ff4f9a', d: 'M120 118 C170 130 190 170 230 182 S285 196 300 204', at: [120, 118], label: [24, 86] },
  { key: 'B', station: '강남역', min: 26, color: '#f97316', d: 'M368 318 C350 290 330 262 318 238 S303 214 300 204', at: [368, 318], label: [322, 336] },
  { key: 'C', station: '잠실역', min: 31, color: '#3b82f6', d: 'M528 266 C480 262 430 250 390 236 S322 212 300 204', at: [528, 266], label: [454, 284] },
  { key: 'D', station: '혜화역', min: 25, color: '#8b5cf6', d: 'M340 56 C346 92 330 126 320 150 S304 188 300 204', at: [340, 56], label: [354, 40] },
]
const STEPS = [
  { key: 'make', title: '모임 만들기' },
  { key: 'share', title: '링크 공유' },
  { key: 'best', title: 'BEST 장소 확정' },
]
const FAQ = [
  { q: '무료로 이용할 수 있나요?', a: '네. 모임을 만드는 방장만 카카오로 로그인하고, 참여하는 친구들은 로그인 없이 링크로 들어와요.' },
  { q: '참여하는 사람도 앱을 설치해야 하나요?', a: '아니요. 받은 링크를 열면 웹에서 바로 출발역과 되는 시간을 넣을 수 있어요.' },
  { q: '중간 장소는 어떻게 정해지나요?', a: '각자의 출발역에서 실제 대중교통 경로로 이동시간을 계산해요. 가장 오래 걸리는 사람의 시간이 짧으면서 모임 목적에 맞는 동네를 골라 드려요.' },
  { q: '어느 지역까지 찾을 수 있나요?', a: '서울 · 경기 · 인천 수도권 지하철 638개 역을 기준으로 찾아요.' },
  { q: '만날 시간도 같이 정할 수 있나요?', a: '후보 날짜를 고르면 각자 되는 시간을 칠하고, 모두 겹치는 시간을 한눈에 보여 드려요.' },
  { q: '내 출발지가 다른 사람에게 보이나요?', a: '다른 참여자에게는 "○○역 근처"까지만 보여요. 정확한 위치는 저장하지 않아요.' },
  { q: '추천받은 장소에서 투표도 할 수 있나요?', a: '네. 후보마다 "여기 좋아요"로 투표하고, 방장이 한 곳으로 확정하면 모두에게 약속 카드가 보여요.' },
]
</script>

<template>
  <section class="hero" aria-labelledby="home-title">
    <div class="hero__text">
      <h1 id="home-title">친구들과<br /><mark class="hl">딱 중간</mark>에서 만나기</h1>
      <p class="hero__lead">출발역만 모으면, 모두에게 공평한 약속 장소를 찾아 드려요</p>
      <div class="hero__cta hero__cta--wide">
        <RouterLink to="/meetings/new" class="btn-big"><RdvIcon name="plus" :size="20" :stroke="2.4" /> 모임 만들기</RouterLink>
        <RouterLink to="/prototype" class="btn-text">출발역만 넣고 바로 찾기 <RdvIcon name="chevron" :size="16" /></RouterLink>
      </div>
    </div>

    <div class="map" role="img" aria-label="네 친구의 출발역에서 각자 다른 색 경로가 모여 가운데 역을 추천하는 지도 그림">
      <svg viewBox="0 0 600 380" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
        <rect width="600" height="380" class="map__ground" />
        <!-- 공원 · 강 -->
        <g class="map__park">
          <ellipse cx="420" cy="110" rx="70" ry="38" /><ellipse cx="92" cy="300" rx="64" ry="34" /><ellipse cx="250" cy="70" rx="40" ry="22" />
        </g>
        <path class="map__river" d="M-10 252 C80 226 150 270 230 248 S360 208 430 232 S540 270 610 236" />
        <!-- 옅은 노선망 -->
        <g class="map__net">
          <ellipse cx="300" cy="200" rx="190" ry="120" stroke="#3fb15a" />
          <path d="M40 160 C150 170 260 150 360 170 S520 190 600 160" stroke="#f39c32" />
          <path d="M200 -10 C230 90 260 160 270 240 S300 360 300 390" stroke="#4a76d6" />
          <path d="M600 90 C500 120 420 150 360 200 S240 300 160 390" stroke="#a875c6" />
          <path d="M-10 90 C90 110 180 100 250 130" stroke="#d2a53a" />
        </g>
        <!-- 사람마다 다른 색 경로 -->
        <g class="map__routes">
          <path v-for="(r, i) in ROUTES" :key="r.key" :d="r.d" :stroke="r.color" pathLength="1"
            :style="{ animationDelay: 0.12 * i + 's' }" />
        </g>
        <circle class="map__glow" cx="300" cy="204" r="46" />
        <g v-for="r in ROUTES" :key="'n' + r.key">
          <circle :cx="r.at[0]" :cy="r.at[1]" r="8" fill="#fff" :stroke="r.color" stroke-width="4" />
        </g>
      </svg>
      <span v-for="r in ROUTES" :key="'l' + r.key" class="map__label"
        :style="{ left: (r.label[0] / 6) + '%', top: (r.label[1] / 3.8) + '%' }">
        <b>{{ r.key }}: {{ r.station }}</b> {{ r.min }}분
      </span>
      <RdvMascot class="map__mascot" mood="wave" :size="76" />
      <div class="map__callout">
        <p><RdvIcon name="pin" :size="16" class="map__callout-pin" /> <b>추천 중간 지점: 공덕</b></p>
        <span>평균 이동 26분 · 모두가 공평한 장소</span>
      </div>
    </div>

    <div class="hero__cta hero__cta--narrow">
      <RouterLink to="/meetings/new" class="btn-big"><RdvIcon name="plus" :size="20" :stroke="2.4" /> 모임 만들기</RouterLink>
      <RouterLink to="/prototype" class="btn-text">출발역만 넣고 바로 찾기 <RdvIcon name="chevron" :size="16" /></RouterLink>
    </div>
  </section>

  <section class="block" aria-labelledby="how-title">
    <h2 id="how-title">이렇게 써요</h2>
    <p class="block__lead">랑데부는 가입 없이 참여하는 무료 약속 장소 추천 서비스예요. 링크 하나로 각자 출발역을 모으고, 모두에게 공평한 곳에서 만나 보세요.</p>
    <ol class="how">
      <template v-for="(s, i) in STEPS" :key="s.key">
        <li class="how__step">
          <!-- 단계 그림: 얇은 선이 아닌 말랑한 입체 느낌 (그라데이션 + 하이라이트) -->
          <svg v-if="s.key === 'make'" viewBox="0 0 96 96" class="how__art" aria-hidden="true">
            <defs><linearGradient id="how-phone" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#f6f4f0" /><stop offset="1" stop-color="#dcd7cf" /></linearGradient></defs>
            <ellipse cx="48" cy="88" rx="22" ry="4" fill="#000" opacity=".08" />
            <rect x="26" y="10" width="44" height="74" rx="10" transform="rotate(8 48 47)" fill="url(#how-phone)" />
            <rect x="31" y="20" width="34" height="50" rx="6" transform="rotate(8 48 47)" fill="#fff" />
            <path d="M50 36c0-5 3.6-8 7.6-8s7.6 3 7.6 8c0 6-7.6 13-7.6 13s-7.6-7-7.6-13Z" transform="rotate(8 48 47) translate(-10 4)" fill="#8b5cf6" />
            <circle cx="47.6" cy="40" r="2.6" transform="rotate(8 48 47)" fill="#fff" />
          </svg>
          <svg v-else-if="s.key === 'share'" viewBox="0 0 96 96" class="how__art" aria-hidden="true">
            <ellipse cx="48" cy="84" rx="26" ry="4" fill="#000" opacity=".08" />
            <rect x="12" y="34" width="40" height="26" rx="13" transform="rotate(-20 32 47)" fill="none" stroke="#ff8fc0" stroke-width="10" />
            <rect x="44" y="38" width="40" height="26" rx="13" transform="rotate(-20 64 51)" fill="none" stroke="#8fb8ff" stroke-width="10" />
            <path d="M24 40c4-6 10-9 16-9" transform="rotate(-20 32 47)" stroke="#fff" stroke-width="3" stroke-linecap="round" fill="none" opacity=".7" />
          </svg>
          <svg v-else viewBox="0 0 96 96" class="how__art" aria-hidden="true">
            <defs><linearGradient id="how-pin" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ff7ab6" /><stop offset="1" stop-color="#7c3aed" /></linearGradient></defs>
            <ellipse cx="48" cy="86" rx="16" ry="4" fill="#000" opacity=".1" />
            <path d="M48 8c17 0 28 12 28 27 0 20-21 34-26 45-1 2-3 2-4 0-5-11-26-25-26-45C20 20 31 8 48 8Z" fill="url(#how-pin)" />
            <path d="m36 36 8 8 16-16" stroke="#fff" stroke-width="7" stroke-linecap="round" stroke-linejoin="round" fill="none" />
            <ellipse cx="34" cy="20" rx="7" ry="4" transform="rotate(-30 34 20)" fill="#fff" opacity=".45" />
          </svg>
          <strong>{{ s.title }}</strong>
        </li>
        <li v-if="i < STEPS.length - 1" class="how__arrow" aria-hidden="true"><RdvIcon name="chevron" :size="22" /></li>
      </template>
    </ol>
  </section>

  <section class="block" aria-labelledby="faq-title">
    <h2 id="faq-title">자주 묻는 질문</h2>
    <div class="faq">
      <details v-for="(f, i) in FAQ" :key="f.q" class="faq__item" :open="i === 0">
        <summary>{{ f.q }}<RdvIcon name="chevron-down" :size="20" class="faq__chev" /></summary>
        <p>{{ f.a }}</p>
      </details>
    </div>
  </section>
</template>

<style scoped>
/* 첫 화면: 모바일은 제목 → 지도 → 버튼, 웹은 왼쪽 글 · 오른쪽 지도 */
.hero { display: grid; gap: 24px; padding: 16px 0 8px; }
h1 { margin: 0; font-size: clamp(36px, 9vw, 60px); font-weight: 800; line-height: 1.2; letter-spacing: -0.04em; }
.hero__lead { margin: 16px 0 0; font-size: clamp(16px, 4.2vw, 20px); color: var(--color-text-muted); line-height: 1.55; }
.hero__cta { display: grid; gap: 4px; }
.hero__cta--wide { display: none; margin-top: 36px; max-width: 420px; }
.btn-big { display: flex; align-items: center; justify-content: center; gap: 8px; min-height: 58px; border-radius: 18px; font-size: 17px; font-weight: 700; text-decoration: none;
  background: var(--color-accent); color: var(--color-on-accent); transition: transform .12s, background-color .15s; }
.btn-big:hover { background: var(--color-accent-hover); }
.btn-big:active { transform: scale(.98); }
.btn-text { display: flex; align-items: center; justify-content: center; gap: 2px; min-height: 48px; font-size: 15px; font-weight: 600; color: var(--color-text-muted); text-decoration: none; }
.btn-text:hover { color: var(--color-text); }

/* 지도 그림 */
.map { position: relative; aspect-ratio: 600 / 380; border-radius: 28px; overflow: hidden; border: 1px solid var(--color-border); background: #f4f3ef; box-shadow: 0 30px 60px -36px rgb(60 20 90 / .35); }
.map > svg { position: absolute; inset: 0; width: 100%; height: 100%; }
.map__ground { fill: #f4f3ef; }
.map__park ellipse { fill: #e2efd9; }
.map__river { fill: none; stroke: #cfe2f5; stroke-width: 26; stroke-linecap: round; }
.map__net path, .map__net ellipse { fill: none; stroke-width: 2.4; opacity: .35; }
.map__routes path { fill: none; stroke-width: 7; stroke-linecap: round; stroke-linejoin: round; stroke-dasharray: 1; stroke-dashoffset: 1; animation: draw 1.1s cubic-bezier(.4,0,.2,1) forwards; }
@keyframes draw { to { stroke-dashoffset: 0; } }
.map__glow { fill: rgb(255 79 154 / .18); animation: glow 2.4s ease-in-out infinite; transform-origin: 300px 204px; }
@keyframes glow { 50% { transform: scale(1.2); opacity: .6; } }
.map__label { position: absolute; padding: 4px 10px; border-radius: 10px; background: rgb(255 255 255 / .94); box-shadow: 0 4px 12px -6px rgb(0 0 0 / .3); font-size: clamp(10px, 2.6vw, 13px); color: #6e6e69; white-space: nowrap; }
.map__label b { color: #161616; font-weight: 700; }
.map__mascot { position: absolute; left: 50%; top: 53.7%; transform: translate(-50%, -96%); animation: drop .7s .5s both cubic-bezier(.3,1.4,.5,1); }
@keyframes drop { from { transform: translate(-50%, -160%); opacity: 0; } to { transform: translate(-50%, -96%); opacity: 1; } }
.map__callout { position: absolute; left: 4%; bottom: 6%; padding: 10px 14px; border-radius: 14px; background: #fff; box-shadow: 0 10px 24px -12px rgb(0 0 0 / .35); animation: pop .4s 1.2s both cubic-bezier(.3,1.5,.5,1); }
.map__callout p { margin: 0; display: flex; align-items: center; gap: 4px; font-size: clamp(12px, 3vw, 15px); color: #161616; }
.map__callout-pin { color: #ff4f9a; }
.map__callout span { font-size: clamp(10px, 2.5vw, 12px); color: #6e6e69; }
@keyframes pop { from { transform: scale(.6); opacity: 0; } to { transform: none; opacity: 1; } }

/* 아래 칸 */
.block { margin-top: 64px; }
h2 { margin: 0; font-size: 24px; font-weight: 700; letter-spacing: -0.03em; }
.block__lead { margin: 10px 0 0; font-size: 16px; line-height: 1.6; color: var(--color-text-muted); }
.how { list-style: none; margin: 28px 0 0; padding: 0; display: grid; grid-template-columns: 1fr auto 1fr auto 1fr; align-items: center; }
.how__step { display: grid; justify-items: center; gap: 12px; text-align: center; }
.how__step strong { font-size: 16px; font-weight: 700; }
.how__art { width: clamp(64px, 18vw, 96px); height: auto; }
.how__arrow { color: var(--color-text-muted); display: grid; place-items: center; margin-bottom: 28px; }

.faq { margin-top: 18px; border-top: 1px solid var(--color-border); }
.faq__item { border-bottom: 1px solid var(--color-border); }
.faq summary { list-style: none; display: flex; justify-content: space-between; align-items: center; gap: 12px; padding: 20px 0; font-size: 17px; font-weight: 600; cursor: pointer; }
.faq summary::-webkit-details-marker { display: none; }
.faq__chev { color: var(--color-text-muted); transition: transform .2s; }
.faq__item[open] .faq__chev { transform: rotate(180deg); }
.faq__item p { margin: -6px 0 20px; font-size: 15px; line-height: 1.65; color: var(--color-text-muted); }

@media (min-width: 768px) {
  .hero { grid-template-columns: 0.9fr 1.1fr; align-items: center; gap: 40px; min-height: 540px; }
  .hero__cta--wide { display: grid; }
  .hero__cta--narrow { display: none; }
  .btn-text { justify-content: flex-start; padding-left: 4px; }
  .block { margin-top: 96px; }
  h2 { font-size: 28px; }
  .block__lead { font-size: 18px; }
  .how { max-width: 900px; margin-inline: auto; margin-top: 40px; }
}
@media (prefers-reduced-motion: reduce) {
  .map__routes path { animation: none; stroke-dashoffset: 0; }
  .map__mascot, .map__callout, .map__glow { animation: none; }
}
</style>
