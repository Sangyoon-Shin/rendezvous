<script setup>
/**
 * 처음 쓰는 사람에게 사용법을 하나씩 비춰 주는 안내 (W-9.6, 상윤 12-17).
 * 화면을 어둡게 덮고 가리키는 자리(data-tour)만 둥글게 밝힌 뒤, 옆에 설명 카드를 띄운다.
 * 처음 온 기기에서 홈에 들어왔을 때 한 번(브라우저 저장), 마이페이지의 "화면 안내 다시 보기"로 언제든 다시 연다. Esc · ←/→ 로도 움직인다.
 */
import RdvMascot from '@/components/app/RdvMascot.vue'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'

const props = defineProps({ open: { type: Boolean, default: false } })
const emit = defineEmits(['close'])

const STEPS = [
  { target: null, title: '랑데부에 오신 걸 환영해요', body: '친구들 출발지와 되는 시간을 모아서, 가장 먼 사람도 감당할 수 있는 약속 장소를 골라 드려요. 30초면 둘러봐요.' },
  { target: 'home-create', title: '모임 만들기', body: '목적과 날짜만 고르면 초대 링크가 나와요. 친구들은 로그인 없이 참여해요. 다른 화면에서는 + 버튼으로 만들어요.' },
  { target: 'home-quick', title: '바로 찾아보기', body: '친구를 초대하지 않아도 돼요. 나와 친구들이 출발하는 역을 직접 넣으면 만나기 좋은 곳을 바로 보여 드려요.' },
  { target: 'meetings', title: '내 모임', body: '만든 모임, 참여한 모임, 친구가 초대한 모임을 여기서 이어서 해요. 시간 → 장소 투표 → 확정 순서예요.' },
  { target: 'friends', title: '친구와 그룹', body: '친구 코드로 친구를 맺고, 그룹 탭에서 동네친구, 대학친구처럼 묶어요. 올해 자주 만난 친구는 나만 볼 수 있어요.' },
  { target: 'my', title: '마이페이지', body: '집, 회사 같은 내 장소를 저장해 두면 출발지를 한 번에 골라요. 화면 테마는 오른쪽 위 버튼으로 바꿔요.' },
]

const i = ref(0)
const rect = ref(null)
const step = computed(() => STEPS[i.value])
const last = computed(() => i.value === STEPS.length - 1)

function measure() {
  const t = step.value.target
  // 폰은 아래 탭, 웹은 위 메뉴에 같은 data-tour 가 있다 — 지금 보이는 쪽을 비춘다
  const el = t && [...document.querySelectorAll(`[data-tour="${t}"]`)].find((e) => e.getClientRects().length && getComputedStyle(e).visibility !== 'hidden')
  if (!el) { rect.value = null; return }
  // 작은 폰: 버튼이 아래 탭에 가리거나 설명 카드(약 250px) 놓을 자리가 없으면 버튼을 위쪽으로 끌어올린다
  let r = el.getBoundingClientRect()
  const room = Math.max(r.top, window.innerHeight - r.bottom)
  if (t.startsWith('home-') && (r.top < 70 || r.bottom > window.innerHeight - 90 || room < 250)) {
    window.scrollBy({ top: r.top - 90, behavior: 'instant' })
    r = el.getBoundingClientRect()
  }
  const pad = 8
  rect.value = { left: r.left - pad, top: r.top - pad, width: r.width + pad * 2, height: r.height + pad * 2 }
}

const holeStyle = computed(() => rect.value
  ? { left: rect.value.left + 'px', top: rect.value.top + 'px', width: rect.value.width + 'px', height: rect.value.height + 'px' }
  : { left: '50%', top: '50%', width: '0px', height: '0px' })

/** 설명 카드: 가리키는 자리가 화면 아래쪽이면 위에, 위쪽이면 아래에. 가리킬 곳이 없으면 가운데 */
const cardStyle = computed(() => {
  if (!rect.value) return { left: '50%', top: '50%', transform: 'translate(-50%, -50%)' }
  const w = Math.min(320, window.innerWidth - 32)
  const cx = rect.value.left + rect.value.width / 2
  const left = Math.max(16, Math.min(window.innerWidth - w - 16, cx - w / 2))
  const below = rect.value.top + rect.value.height / 2 < window.innerHeight / 2
  return below
    ? { left: left + 'px', top: rect.value.top + rect.value.height + 14 + 'px', width: w + 'px' }
    : { left: left + 'px', bottom: window.innerHeight - rect.value.top + 14 + 'px', width: w + 'px' }
})

function go(n) {
  i.value = Math.max(0, Math.min(STEPS.length - 1, n))
  nextTick(measure)
}
function finish() {
  try { localStorage.setItem('rdv-tour', 'done') } catch { /* 저장 못 하면 다음에 또 보일 뿐 */ }
  emit('close')
}
function onKey(e) {
  if (e.key === 'Escape') finish()
  if (e.key === 'ArrowRight') last.value ? finish() : go(i.value + 1)
  if (e.key === 'ArrowLeft') go(i.value - 1)
}

watch(() => props.open, (v) => {
  if (v) {
    i.value = 0
    nextTick(measure)
    window.addEventListener('resize', measure)
    window.addEventListener('keydown', onKey)
  } else {
    window.removeEventListener('resize', measure)
    window.removeEventListener('keydown', onKey)
  }
}, { immediate: true })
onBeforeUnmount(() => { window.removeEventListener('resize', measure); window.removeEventListener('keydown', onKey) })
</script>

<template>
  <Teleport to="body">
    <div v-if="open" class="coach" role="dialog" aria-modal="true" :aria-label="`사용법 ${i + 1}/${STEPS.length}: ${step.title}`">
      <div class="coach__hole" :class="{ 'is-center': !rect }" :style="holeStyle" aria-hidden="true"></div>
      <div class="coach__card" :style="cardStyle">
        <div class="coach__top">
          <span class="coach__count">{{ i + 1 }} / {{ STEPS.length }}</span>
          <button type="button" class="coach__skip" @click="finish">건너뛰기</button>
        </div>
        <div class="coach__head">
          <RdvMascot class="coach__mascot" :mood="i === 0 ? 'wave' : last ? 'cheer' : 'idle'" :holding="step.target === 'home-create' ? 'calendar' : ''" :size="52" />
          <h3 class="coach__title">{{ step.title }}</h3>
        </div>
        <p class="coach__body">{{ step.body }}</p>
        <div class="coach__foot">
          <span class="coach__dots" aria-hidden="true"><i v-for="(_, n) in STEPS" :key="n" :class="{ on: n === i }"></i></span>
          <button v-if="i > 0" type="button" class="coach__btn coach__btn--ghost" @click="go(i - 1)">이전</button>
          <button type="button" class="coach__btn" @click="last ? finish() : go(i + 1)">{{ last ? '시작하기' : '다음' }}</button>
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.coach { position: fixed; inset: 0; z-index: 90; }
/* 밝힌 자리 바깥을 큰 그림자로 어둡게 덮는다 */
.coach__hole { position: fixed; border-radius: 20px; box-shadow: 0 0 0 9999px rgb(10 12 16 / .64); transition: all .32s cubic-bezier(.2,.8,.2,1); pointer-events: none; }
.coach__hole:not(.is-center)::after { content: ""; position: absolute; inset: -4px; border-radius: 24px; border: 2px solid #fff; animation: pulse 1.6s ease-out infinite; }
@keyframes pulse { 0% { opacity: .9; transform: scale(1); } 100% { opacity: 0; transform: scale(1.18); } }
.coach__card { position: fixed; width: min(320px, calc(100vw - 32px)); background: var(--color-surface); color: var(--color-text); border-radius: 20px; padding: 18px 18px 14px; box-shadow: var(--shadow-pop); transition: top .32s, bottom .32s, left .32s; }
.coach__top { display: flex; align-items: center; justify-content: space-between; }
.coach__count { font-size: 12px; font-weight: 700; color: var(--color-brand-text); font-variant-numeric: tabular-nums; }
.coach__skip { border: 0; background: none; padding: 4px; font-size: 13px; color: var(--color-text-muted); box-shadow: none; }
.coach__title { margin: 6px 0 4px; font-size: 18px; }
.coach__body { margin: 0; font-size: 14px; line-height: 1.6; color: var(--color-text-muted); }
.coach__foot { display: flex; align-items: center; gap: 8px; margin-top: 14px; }
.coach__dots { display: flex; gap: 5px; margin-right: auto; }
.coach__dots i { width: 6px; height: 6px; border-radius: 50%; background: var(--color-border-strong); transition: width .2s; }
.coach__dots i.on { width: 18px; border-radius: 3px; background: var(--color-accent); }
.coach__btn { border: 0; border-radius: 12px; padding: 9px 16px; font-weight: 700; font-size: 14px; background: var(--color-primary); color: var(--color-on-primary); }
.coach__btn--ghost { background: var(--color-fill); color: var(--color-text); }
@media (prefers-reduced-motion: reduce) { .coach__hole, .coach__card { transition: none; } .coach__hole::after { animation: none; } }
.coach__head { display: flex; align-items: center; gap: 10px; }
.coach__head .coach__title { margin: 0; }
</style>
