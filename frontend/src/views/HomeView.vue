<script setup>
import { RouterLink } from 'vue-router'
import RdvMascot from '@/components/app/RdvMascot.vue'

/**
 * 홈 (12-19 디자인 개편, 상윤: "위치 찾기가 메인이니 홈에서 어필").
 * 첫 화면 = 친구들 출발역에서 선이 모여 가운데 역에 랑이가 내려앉는 그림 + 큰 제목 + 모임 만들기.
 * 아래로 사용법 3단계, 계산 예시, 목적 바로가기.
 */
const FRIENDS = [
  { name: '지영', station: '잠실', min: 26, x: 82, y: 18, color: '#ff7ab6', line: '#00a84d' },
  { name: '민수', station: '사당', min: 24, x: 70, y: 86, color: '#60a5fa', line: '#0052a4' },
  { name: '하은', station: '여의도', min: 21, x: 14, y: 72, color: '#fbbf24', line: '#996cac' },
  { name: '서준', station: '홍대입구', min: 18, x: 18, y: 16, color: '#34d399', line: '#77c4a3' },
]
const STEPS = [
  { n: 1, title: '모임 링크 만들기', body: '목적과 후보 날짜만 고르면 초대 링크가 나와요.' },
  { n: 2, title: '각자 출발역 넣기', body: '친구들은 앱 설치 없이 링크로 출발역과 되는 시간을 넣어요.' },
  { n: 3, title: '공평한 곳 받기', body: '가장 먼 사람도 무리 없는 동네를 목적에 맞게 골라 드려요.' },
]
const EXAMPLES = [
  { tag: '이동 시간 공평', place: '신용산', rows: [['잠실', 31], ['사당', 22], ['홍대입구', 24]] },
  { tag: '술자리 하기 좋은', place: '을지로3가', rows: [['잠실', 28], ['사당', 29], ['홍대입구', 23]] },
]
const PURPOSES = [
  { emoji: '🍚', label: '식사' }, { emoji: '🍻', label: '술자리' }, { emoji: '☕', label: '카페' }, { emoji: '🎤', label: '노래방' },
  { emoji: '🎲', label: '보드게임' }, { emoji: '📚', label: '스터디' }, { emoji: '🎳', label: '실내 스포츠' }, { emoji: '✏️', label: '직접 쓰기' },
]
</script>

<template>
  <section class="hero" aria-labelledby="home-title">
    <div class="hero__text">
      <h1 id="home-title">친구들 사이<br /><mark class="hl">딱 가운데</mark>에서 만나기</h1>
      <p class="hero__lead">각자 출발역만 넣으면, 모두에게 공평한 약속 장소를 찾아 드려요</p>
      <div class="hero__cta hero__cta--wide">
        <RouterLink to="/meetings/new" class="btn-big" data-tour="create-hero"><span aria-hidden="true">＋</span> 모임 만들기</RouterLink>
        <RouterLink to="/prototype" class="btn-soft">출발역만 넣고 바로 찾기</RouterLink>
      </div>
    </div>

    <div class="stage" role="img" aria-label="네 친구의 출발역에서 선이 모여 가운데 역을 추천하는 그림">
      <div class="stage__disc"></div>
      <div class="map">
        <svg class="map__lines" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
          <path v-for="(f, i) in FRIENDS" :key="f.name" :d="`M${f.x} ${f.y} L50 52`" :stroke="f.line"
                :style="{ animationDelay: 0.15 * i + 's' }" />
        </svg>
        <div v-for="f in FRIENDS" :key="f.name" class="friend" :style="{ left: f.x + '%', top: f.y + '%' }">
          <span class="friend__dot" :style="{ background: f.color }">{{ f.name.slice(0, 1) }}</span>
          <span class="friend__tag">{{ f.station }} <b>{{ f.min }}분</b></span>
        </div>
        <div class="center">
          <span class="center__best"><span aria-hidden="true">🏆</span> BEST · 평균 22분</span>
          <RdvMascot class="center__mascot" mood="wave" :size="78" />
          <span class="center__spot"></span>
          <span class="center__name">공덕</span>
        </div>
      </div>
    </div>

    <div class="hero__cta hero__cta--narrow">
      <RouterLink to="/meetings/new" class="btn-big"><span aria-hidden="true">＋</span> 모임 만들기</RouterLink>
      <RouterLink to="/prototype" class="btn-soft">출발역만 넣고 바로 찾기</RouterLink>
    </div>
    <p class="hero__foot">무료 · 앱 설치 없음 · 수도권 지하철 638역</p>
  </section>

  <section class="block" aria-labelledby="how-title">
    <h2 id="how-title">이렇게 찾아요</h2>
    <ol class="steps">
      <li v-for="s in STEPS" :key="s.n">
        <span class="steps__n">{{ s.n }}</span>
        <div>
          <strong>{{ s.title }}</strong>
          <p>{{ s.body }}</p>
        </div>
      </li>
    </ol>
  </section>

  <section class="block" aria-labelledby="ex-title">
    <h2 id="ex-title">이렇게 골라 드려요</h2>
    <div class="examples">
      <article v-for="e in EXAMPLES" :key="e.place" class="ex">
        <p class="ex__tag">{{ e.tag }}</p>
        <p class="ex__place">{{ e.place }}</p>
        <ul>
          <li v-for="[from, m] in e.rows" :key="from"><span>{{ from }}</span><b>{{ m }}분</b></li>
        </ul>
      </article>
    </div>
    <p class="block__note">실제 대중교통 경로로 계산해요. 위 숫자는 예시예요.</p>
  </section>

  <section class="block" aria-labelledby="purposes-title">
    <h2 id="purposes-title">어떤 모임이에요?</h2>
    <div class="purposes">
      <RouterLink v-for="p in PURPOSES" :key="p.label" to="/meetings/new" class="purpose">
        <span class="purpose__emoji" aria-hidden="true">{{ p.emoji }}</span>
        <span>{{ p.label }}</span>
      </RouterLink>
    </div>
  </section>
</template>

<style scoped>
/* 첫 화면: 모바일은 제목 → 그림 → 버튼, 웹은 왼쪽 글 · 오른쪽 그림 */
.hero { display: grid; gap: 8px; padding: 12px 0 8px; }
h1 { margin: 0; font-size: clamp(34px, 8.6vw, 56px); font-weight: 800; line-height: 1.22; letter-spacing: -0.045em; }
.hero__lead { margin: 14px 0 0; font-size: clamp(16px, 4.2vw, 19px); color: var(--color-text-muted); line-height: 1.55; }
.hero__cta { display: grid; gap: 10px; }
.hero__cta--wide { display: none; margin-top: 32px; max-width: 420px; }
.hero__foot { margin: 10px 0 0; text-align: center; font-size: 13px; color: var(--color-text-muted); }
.btn-big, .btn-soft { display: flex; align-items: center; justify-content: center; gap: 8px; min-height: 58px; border-radius: 18px; font-size: 17px; font-weight: 700; text-decoration: none; transition: transform .12s, background-color .15s; }
.btn-big { background: var(--color-accent); color: var(--color-on-accent); }
.btn-big:hover { background: var(--color-accent-hover); }
.btn-soft { min-height: 52px; font-size: 15px; background: var(--color-fill); color: var(--color-text); }
.btn-soft:hover { background: var(--color-border); }
.btn-big:active, .btn-soft:active { transform: scale(.98); }

/* 그림: 옅은 원 + 지도 카드 */
.stage { position: relative; display: grid; place-items: center; padding: 26px 0 18px; }
.stage__disc { position: absolute; width: min(92vw, 440px); aspect-ratio: 1; border-radius: 50%; background: radial-gradient(circle, rgb(255 122 182 / .16), rgb(139 92 246 / .10) 60%, transparent 72%); }
.map { position: relative; width: min(86vw, 380px); aspect-ratio: 1 / .9; border-radius: 32px; background:
    linear-gradient(var(--color-surface), var(--color-surface)) padding-box;
  border: 1px solid var(--color-border); box-shadow: 0 30px 60px -30px rgb(60 20 90 / .35); overflow: visible; }
.map::before { content: ''; position: absolute; inset: 0; border-radius: inherit; opacity: .55;
  background-image: linear-gradient(var(--color-border) 1px, transparent 1px), linear-gradient(90deg, var(--color-border) 1px, transparent 1px);
  background-size: 28px 28px; mask-image: radial-gradient(circle at 50% 50%, #000 40%, transparent 85%); }
.map__lines { position: absolute; inset: 0; width: 100%; height: 100%; }
.map__lines path { fill: none; stroke-width: 1.6; stroke-linecap: round; stroke-dasharray: 3 2.4; vector-effect: non-scaling-stroke; stroke-width: 4;
  opacity: .85; animation: flow 1.4s linear infinite; }
@keyframes flow { to { stroke-dashoffset: -20; } }

.friend { position: absolute; transform: translate(-50%, -50%); display: grid; justify-items: center; gap: 4px; }
.friend__dot { width: 38px; height: 38px; border-radius: 50%; display: grid; place-items: center; color: #fff; font-weight: 800; font-size: 15px; border: 3px solid var(--color-surface); box-shadow: 0 6px 14px -6px rgb(0 0 0 / .35); }
.friend__tag { padding: 3px 9px; border-radius: 999px; background: var(--color-surface); border: 1px solid var(--color-border); font-size: 12px; white-space: nowrap; color: var(--color-text-muted); }
.friend__tag b { color: var(--color-text); }

.center { position: absolute; left: 50%; top: 52%; transform: translate(-50%, -78%); display: grid; justify-items: center; }
.center__best { margin-bottom: 4px; padding: 5px 11px; border-radius: 999px; background: var(--color-accent); color: var(--color-on-accent); font-size: 12px; font-weight: 800; white-space: nowrap; animation: pop .5s .9s both cubic-bezier(.3,1.6,.5,1); }
.center__mascot { animation: drop .7s .3s both cubic-bezier(.3,1.4,.5,1); }
.center__spot { width: 56px; height: 14px; margin-top: -10px; border-radius: 50%; background: radial-gradient(rgb(139 92 246 / .45), transparent 70%); }
.center__name { margin-top: 2px; padding: 3px 12px; border-radius: 10px; background: #fff; border: 2px solid #7c3aed; color: #191f28; font-size: 13px; font-weight: 800; }
@keyframes drop { from { transform: translateY(-60px); opacity: 0; } to { transform: none; opacity: 1; } }
@keyframes pop { from { transform: scale(.4); opacity: 0; } to { transform: none; opacity: 1; } }

/* 아래 칸 */
.block { margin-top: 44px; }
h2 { margin: 0 0 14px; font-size: 22px; font-weight: 800; letter-spacing: -0.03em; }
.block__note { margin: 10px 0 0; font-size: 13px; color: var(--color-text-muted); }
.steps { list-style: none; margin: 0; padding: 0; display: grid; gap: 10px; }
.steps li { display: flex; gap: 14px; align-items: flex-start; padding: 18px; border-radius: 22px; background: var(--color-surface); border: 1px solid var(--color-border); }
.steps__n { flex: none; width: 30px; height: 30px; border-radius: 50%; display: grid; place-items: center; background: var(--color-accent); color: var(--color-on-accent); font-weight: 800; font-size: 14px; }
.steps strong { font-size: 16px; }
.steps p { margin: 2px 0 0; font-size: 14px; color: var(--color-text-muted); line-height: 1.55; }

.examples { display: grid; gap: 10px; }
.ex { padding: 18px 20px; border-radius: 22px; background: var(--color-fill); }
.ex__tag { margin: 0; font-size: 13px; color: var(--color-text-muted); }
.ex__place { margin: 2px 0 10px; padding-bottom: 10px; border-bottom: 1px solid var(--color-border-strong); font-size: 20px; font-weight: 800; letter-spacing: -0.02em; }
.ex ul { list-style: none; margin: 0; padding: 0; display: grid; gap: 6px; font-size: 15px; }
.ex li { display: flex; justify-content: space-between; }

.purposes { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; }
.purpose { display: grid; justify-items: center; align-content: center; gap: 6px; min-height: 88px; border-radius: 20px; background: var(--color-surface); border: 1px solid var(--color-border); text-decoration: none; font-size: 13px; font-weight: 600; color: var(--color-text); transition: transform .15s, border-color .15s; }
.purpose:hover { transform: translateY(-2px); border-color: var(--color-border-strong); }
.purpose__emoji { font-size: 28px; line-height: 1; }

@media (min-width: 768px) {
  .hero { grid-template-columns: 1.05fr 1fr; align-items: center; gap: 24px; min-height: 560px; padding-top: 24px; }
  .hero__cta--wide { display: grid; }
  .hero__cta--narrow { display: none; }
  .hero__foot { grid-column: 1 / -1; }
  .map { width: 440px; }
  .stage__disc { width: 520px; }
  .steps, .examples { grid-template-columns: repeat(auto-fit, minmax(0, 1fr)); grid-auto-flow: column; }
  .purposes { grid-template-columns: repeat(8, 1fr); }
}
@media (prefers-reduced-motion: reduce) {
  .map__lines path, .center__mascot, .center__best { animation: none; }
}
</style>
