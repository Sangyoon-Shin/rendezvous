<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'

/**
 * 사용법 (12-19, 상윤: 홈은 첫 화면만, "이렇게 써요" · 자주 묻는 질문은 상단 메뉴 "사용법" 독립 페이지로).
 */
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
  { q: '조건을 말로 적어도 되나요?', a: '네. "더 하고 싶은 말"에 "환승 적은 곳이 좋아", "10시 전엔 집에 가야 해"처럼 적으면 이동 조건 · 되는 시간 · 귀가 마감으로 정리해 보여 주고, 확인한 뒤에 저장해요.' },
  { q: '늦어도 언제 출발해야 하는지 알 수 있나요?', a: '만날 시간과 장소가 모두 확정되면 모임 화면에 사람마다 늦어도 출발할 시각과 집 도착 예상이 보여요. 귀가 마감을 넣으면 지킬 수 있는지도 알려 드려요.' },
  { q: '장소를 정한 뒤에 친구가 더 들어오면요?', a: '확정한 뒤 참여자가 바뀌면 모임 화면에 알려 드려요. 방장이 다시 추천받아 새 결과에서 장소를 다시 확정할 수 있어요.' },
  { q: '내 출발지가 다른 사람에게 보이나요?', a: '다른 참여자에게는 "○○역 근처"까지만 보여요. 정확한 위치는 저장하지 않아요.' },
  { q: '추천받은 장소에서 투표도 할 수 있나요?', a: '네. 후보마다 "여기 좋아요"로 투표하고, 방장이 한 곳으로 확정하면 모두에게 약속 카드가 보여요.' },
]
</script>

<template>
  <header class="guide-head">
    <div>
      <h1>사용법</h1>
      <p>링크 하나로 출발역을 모으고, 모두에게 공평한 곳에서 만나요.</p>
    </div>
    <RdvMascot mood="wave" :size="72" />
  </header>

  <section class="sect sect--first" aria-labelledby="how-title">
    <h2 id="how-title">이렇게 써요</h2>
    <p class="sect__lead">랑데부는 가입 없이 참여하는 무료 약속 장소 추천 서비스예요. 링크 하나로 각자 출발역을 모으고, 모두에게 공평한 곳에서 만나 보세요.</p>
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


  <section class="sect" aria-labelledby="faq-title">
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
.guide-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; margin: 8px 0 8px; }
.guide-head h1 { margin: 0; font-size: clamp(30px, 6vw, 44px); font-weight: 800; letter-spacing: -0.04em; }
.guide-head p { margin: 8px 0 0; font-size: 17px; color: var(--color-text-muted); }
.sect--first { margin-top: 40px !important; }
/* 아래 칸 */
.sect { margin-top: 64px; }
h2 { margin: 0; font-size: 24px; font-weight: 700; letter-spacing: -0.03em; }
.sect__lead { margin: 10px 0 0; font-size: 16px; line-height: 1.6; color: var(--color-text-muted); }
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
  .sect { margin-top: 80px; }
  h2 { font-size: 28px; }
  .sect__lead { font-size: 18px; }
  .how { max-width: 900px; margin-inline: auto; margin-top: 40px; }
}
</style>
