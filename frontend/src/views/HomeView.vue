<script setup>
import { RouterLink } from 'vue-router'

/**
 * 홈 (W-9.6). 상윤 12-17: 추천 결과 예시 그림은 빼고, 첫 화면에 생기를 — 부드러운 색 바탕, 3단계 사용법 카드,
 * 목적으로 바로 시작하기. 버튼은 무채색(잉크), 색은 바탕 · 카드에만.
 */
const STEPS = [
  { n: 1, emoji: '🔗', title: '링크 만들기', body: '목적과 후보 날짜만 고르면 초대 링크가 나와요.', tone: 'pink' },
  { n: 2, emoji: '🗓️', title: '각자 입력', body: '친구들은 앱 없이 출발지와 되는 시간을 넣어요.', tone: 'violet' },
  { n: 3, emoji: '📍', title: '공평한 곳 추천', body: '가장 먼 사람도 감당할 수 있는 동네를 골라 드려요.', tone: 'mint' },
]
const PURPOSES = [
  { emoji: '🍚', label: '식사' }, { emoji: '🍻', label: '술자리' }, { emoji: '☕', label: '카페 · 수다' }, { emoji: '🎤', label: '노래방 · 놀거리' },
  { emoji: '🎲', label: '보드게임 · 방탈출' }, { emoji: '📚', label: '스터디' }, { emoji: '🎳', label: '실내 스포츠' }, { emoji: '✏️', label: '직접 쓰기' },
]
</script>

<template>
  <section class="hero" aria-labelledby="home-title">
    <span class="blob blob--a" aria-hidden="true"></span>
    <span class="blob blob--b" aria-hidden="true"></span>
    <div class="hero__body">
      <p class="hero__eyebrow">친구들 중간에서 만나요</p>
      <h1 id="home-title">다 같이 가기 편한<br /><span class="hero__accent">약속 장소</span>를 찾아요</h1>
      <p class="hero__lead">각자 출발지와 되는 시간만 넣으면, 이동시간과 모임 목적을 함께 따져 만날 동네를 골라 드려요.</p>
      <div class="hero__actions">
        <RouterLink to="/meetings/new" class="btn-main">모임 만들고 초대하기 <span aria-hidden="true">→</span></RouterLink>
        <RouterLink to="/prototype" class="btn-sub">혼자 빠르게 찾아보기</RouterLink>
      </div>
      <p class="hero__area"><span aria-hidden="true">🚇</span> 서울 · 경기 · 인천 지하철 638역 기준</p>
    </div>
  </section>

  <section class="steps" aria-labelledby="steps-title">
    <h2 id="steps-title">이렇게 써요</h2>
    <ol>
      <li v-for="s in STEPS" :key="s.n" :class="'tone-' + s.tone">
        <span class="step__emoji" aria-hidden="true">{{ s.emoji }}</span>
        <span class="step__n">STEP {{ s.n }}</span>
        <strong>{{ s.title }}</strong>
        <p>{{ s.body }}</p>
      </li>
    </ol>
  </section>

  <section class="purposes" aria-labelledby="purposes-title">
    <h2 id="purposes-title">어떤 모임이에요?</h2>
    <div class="purposes__grid">
      <RouterLink v-for="p in PURPOSES" :key="p.label" to="/meetings/new" class="purpose">
        <span class="purpose__emoji" aria-hidden="true">{{ p.emoji }}</span>
        <span>{{ p.label }}</span>
      </RouterLink>
    </div>
  </section>
</template>

<style scoped>
.hero { position: relative; overflow: hidden; border-radius: 28px; padding: 48px 40px; background: var(--color-surface); isolation: isolate; }
.blob { position: absolute; border-radius: 50%; filter: blur(48px); opacity: .55; z-index: -1; pointer-events: none; }
.blob--a { width: 340px; height: 340px; right: -60px; top: -80px; background: #ff9ec8; }
.blob--b { width: 300px; height: 300px; right: 140px; bottom: -150px; background: #b79bff; }
:root[data-theme='dark'] .blob { opacity: .28; }
.hero__body { max-width: 560px; }
.hero__eyebrow { margin: 0 0 10px; display: inline-block; padding: 6px 12px; border-radius: 999px; font-size: 13px; font-weight: 700; color: var(--color-brand-text); background: rgb(139 92 246 / .1); }
h1 { margin: 0; font-size: clamp(30px, 5vw, 46px); line-height: 1.25; letter-spacing: -0.035em; }
.hero__accent { background-image: var(--gradient-brand); -webkit-background-clip: text; background-clip: text; color: transparent; }
.hero__lead { margin: 16px 0 0; font-size: 16px; line-height: 1.7; color: var(--color-text-muted); max-width: 46ch; }
.hero__actions { display: flex; flex-wrap: wrap; gap: 10px; margin-top: 28px; }
.btn-main, .btn-sub { display: inline-flex; align-items: center; gap: 8px; min-height: 52px; padding: 0 22px; border-radius: 16px; font-weight: 700; font-size: 16px; text-decoration: none; transition: transform .12s; }
.btn-main { background: var(--color-accent); color: var(--color-on-accent); box-shadow: inset 0 1px 0 rgb(255 255 255 / .14), 0 12px 24px -12px rgb(0 0 0 / .55); }
.btn-sub { background: var(--color-surface); color: var(--color-text); border: 1px solid var(--color-border); }
.btn-main:active, .btn-sub:active { transform: scale(.98); }
.hero__area { margin: 18px 0 0; font-size: 13px; color: var(--color-text-muted); }

h2 { margin: 0 0 14px; font-size: 20px; letter-spacing: -0.02em; }
.steps, .purposes { margin-top: 36px; }
.steps ol { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; }
.steps li { position: relative; border-radius: 22px; padding: 20px; display: grid; gap: 4px; align-content: start; }
.tone-pink { background: rgb(255 79 154 / .09); }
.tone-violet { background: rgb(139 92 246 / .10); }
.tone-mint { background: rgb(18 184 134 / .10); }
.step__emoji { font-size: 30px; line-height: 1; margin-bottom: 8px; }
.step__n { font-size: 11px; font-weight: 800; letter-spacing: .08em; color: var(--color-text-muted); }
.steps strong { font-size: 17px; }
.steps p { margin: 0; font-size: 14px; color: var(--color-text-muted); line-height: 1.55; }

.purposes__grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; }
.purpose { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 6px; min-height: 96px; border-radius: 20px; background: var(--color-surface); text-decoration: none; font-size: 14px; font-weight: 600; color: var(--color-text); transition: transform .15s, box-shadow .15s; }
.purpose:hover { transform: translateY(-2px); box-shadow: 0 10px 24px -14px rgb(0 0 0 / .35); }
.purpose__emoji { font-size: 28px; line-height: 1; }

@media (max-width: 767px) {
  .hero { padding: 32px 22px; border-radius: 24px; }
  .blob--a { width: 220px; height: 220px; right: -70px; top: -60px; }
  .blob--b { width: 200px; height: 200px; right: 40px; bottom: -120px; }
  .hero__actions { flex-direction: column; }
  .btn-main, .btn-sub { justify-content: center; }
  .steps ol { grid-template-columns: 1fr; }
  .steps li { grid-template-columns: auto 1fr; column-gap: 14px; }
  .step__emoji { grid-row: span 3; margin: 0; align-self: center; }
  .purposes__grid { grid-template-columns: repeat(4, 1fr); gap: 8px; }
  .purpose { min-height: 84px; font-size: 12px; border-radius: 18px; text-align: center; }
}
</style>
