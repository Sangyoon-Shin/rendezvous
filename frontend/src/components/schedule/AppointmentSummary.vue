<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed, useId } from 'vue'
import { dateLabel, rangeLabel } from '@/utils/schedule'

/**
 * 모임 화면 맨 위 약속 요약 (specs/003-schedule US6, FR-030): 확정된 날짜, 시간과 장소.
 * 둘 다 확정되면 공연 입장권 모양 (12-22 상윤): 본권(장소, 날짜, 시간) + 절취선 + 반쪽 표(D-day, 바코드),
 * 그 위에 랑이 도장이 쾅 찍힌다. 아직이면 시간, 장소 두 칸으로 보여 준다. 방식이 없는 예전 모임에서는 아무것도 보이지 않는다.
 */
const props = defineProps({
  schedule: { type: Object, default: null },
  placeName: { type: String, default: '' },
  title: { type: String, default: '' },
  people: { type: Number, default: 0 },
})
const id = useId()
const time = computed(() => props.schedule?.confirmedTime)
const done = computed(() => Boolean(time.value && props.placeName))
const steps = computed(() => [
  { label: '시간', value: time.value ? `${dateLabel(time.value.date)} ${rangeLabel(time.value)}` : '' },
  { label: '장소', value: props.placeName },
])
const WEEK = ['일', '월', '화', '수', '목', '금', '토']
const day = computed(() => {
  const d = new Date(`${time.value.date}T00:00:00`)
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const left = Math.round((d - today) / 86400000)
  return {
    text: `${d.getMonth() + 1}월 ${d.getDate()}일 ${WEEK[d.getDay()]}요일`,
    left: left > 0 ? `D-${left}` : left === 0 ? '오늘' : '지난 약속',
    past: left < 0,
  }
})
/** 장식 바코드: 같은 약속이면 늘 같은 무늬 */
const bars = computed(() => {
  let seed = 7
  for (const ch of `${props.placeName}${time.value.date}${time.value.start}`) seed = (seed * 31 + ch.charCodeAt(0)) % 2147483647
  const out = []
  for (let x = 0; x < 100;) {
    seed = (seed * 48271) % 2147483647
    const w = 1 + (seed % 3)
    out.push({ x, w: Math.min(w, 100 - x) })
    x += w + 1 + ((seed >> 4) % 3)
  }
  return out
})
</script>

<template>
  <div v-if="schedule?.mode" class="wrap" role="status">
    <div v-if="done" class="ticket">
      <div class="main">
        <span v-if="title" class="title">{{ title }}</span>
        <strong class="place">{{ placeName }}</strong>
        <dl class="facts">
          <div><dt>날짜</dt><dd>{{ day.text }}</dd></div>
          <div><dt>시간</dt><dd>{{ rangeLabel(time) }}</dd></div>
          <div v-if="people"><dt>인원</dt><dd>{{ people }}명</dd></div>
        </dl>
        <svg class="stamp" viewBox="0 0 140 140" role="img" aria-label="약속 확정">
          <defs>
            <path :id="id + 'top'" d="M23 70a47 47 0 0 1 94 0" />
            <path :id="id + 'bottom'" d="M14.500 70a55.500 55.500 0 0 0 111 0" />
            <!-- 잉크가 덜 묻은 자국 -->
            <filter :id="id + 'ink'" x="0" y="0" width="100%" height="100%">
              <feTurbulence type="fractalNoise" baseFrequency=".3" numOctaves="2" seed="4" result="n" />
              <feColorMatrix in="n" values="0 0 0 0 0  0 0 0 0 0  0 0 0 0 0  0 0 0 -7 5.300" result="m" />
              <feComposite in="SourceGraphic" in2="m" operator="in" />
            </filter>
          </defs>
          <g :filter="`url(#${id}ink)`" fill="none" stroke="currentColor">
            <circle cx="70" cy="70" r="66" stroke-width="4" />
            <circle cx="70" cy="70" r="38" stroke-width="2" />
            <g fill="currentColor" stroke="none" class="stamp__text">
              <text><textPath :href="`#${id}top`" startOffset="50%" text-anchor="middle">약속 확정</textPath></text>
              <text class="stamp__brand"><textPath :href="`#${id}bottom`" startOffset="50%" text-anchor="middle">Rendezvous</textPath></text>
              <circle cx="18" cy="70" r="2.500" /><circle cx="122" cy="70" r="2.500" />
            </g>
            <!-- 랑이 얼굴 (한 색) -->
            <path d="M70 41c14 0 23 10 23 22.500 0 14-13 23-20.500 33-1.300 1.800-3.700 1.800-5 0C60 86.500 47 77.500 47 63.500 47 51 56 41 70 41Z" fill="currentColor" stroke="none" />
            <g class="stamp__face" stroke-width="3" stroke-linecap="round">
              <path d="M58 62q3-4.500 6 0M76 62q3-4.500 6 0" />
              <path d="M64.500 69.500q5.500 6 11 0" />
            </g>
          </g>
        </svg>
      </div>
      <div class="stub">
        <strong class="left" :class="{ 'left--past': day.past }">{{ day.left }}</strong>
        <svg class="bars" viewBox="0 0 100 30" preserveAspectRatio="none" aria-hidden="true">
          <rect v-for="b in bars" :key="b.x" :x="b.x" y="0" :width="b.w" height="30" fill="currentColor" />
        </svg>
      </div>
    </div>
    <div v-else class="steps">
      <div v-for="x in steps" :key="x.label" class="step" :class="{ 'step--ok': x.value }">
        <span class="step__label">{{ x.label }}</span>
        <strong>{{ x.value || '아직 안 정했어요' }}</strong>
        <RdvIcon v-if="x.value" name="check" :size="18" :stroke="2.6" class="step__check" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.wrap { container-type: inline-size; }
.steps { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 10px; }
.step { position: relative; display: grid; gap: 2px; padding: 14px 44px 14px 18px; border: 1px solid var(--color-border); border-radius: var(--radius-md); background: var(--color-surface); }
.step__label { font-size: 13px; color: var(--color-text-muted); }
.step strong { font-size: 16px; font-weight: 600; color: var(--color-text-muted); }
.step--ok { border: 2px solid var(--color-primary); padding: 13px 43px 13px 17px; background: color-mix(in srgb, var(--color-primary) 6%, var(--color-surface)); }
.step--ok strong { font-weight: 700; color: var(--color-text); }
.step__check { position: absolute; right: 16px; top: 50%; transform: translateY(-50%); color: var(--color-primary); }

/* 입장권: 좁으면 위아래(반쪽 표가 아래), 넓으면 좌우 */
.ticket {
  --stub: 84px;
  display: grid; grid-template-rows: 1fr var(--stub);
  border-radius: 20px; overflow: hidden; color: #fff; background: #5b21b6;
  -webkit-mask: radial-gradient(circle 11px at 0 calc(100% - var(--stub)), transparent 97%, #000) left / 51% 100% no-repeat,
                radial-gradient(circle 11px at 100% calc(100% - var(--stub)), transparent 97%, #000) right / 51% 100% no-repeat;
          mask: radial-gradient(circle 11px at 0 calc(100% - var(--stub)), transparent 97%, #000) left / 51% 100% no-repeat,
                radial-gradient(circle 11px at 100% calc(100% - var(--stub)), transparent 97%, #000) right / 51% 100% no-repeat;
}
.main { position: relative; display: grid; align-content: space-between; gap: 4px; min-width: 0; padding: 22px 22px 20px; }
.title { padding-right: 116px; font-size: 15px; font-weight: 700; }
.place { padding-right: 116px; font-size: 34px; font-weight: 900; line-height: 1.15; letter-spacing: -0.04em; overflow-wrap: anywhere; word-break: keep-all; }
.facts { display: flex; flex-wrap: wrap; gap: 12px 20px; margin: 34px 0 0; }
.facts dt { font-size: 13px; font-weight: 600; color: #ddd0ff; }
.facts dd { margin: 0; font-size: 16px; font-weight: 800; letter-spacing: -0.02em; white-space: nowrap; }
.stub { display: flex; align-items: center; justify-content: space-between; gap: 20px; padding: 0 22px; border-top: 2px dashed rgb(255 255 255 / .55); background: #4c1d95; }
.left { font-size: 30px; font-weight: 900; line-height: 1; letter-spacing: -0.03em; white-space: nowrap; }
.left--past { font-size: 18px; }
.bars { width: 128px; height: 40px; }

.stamp { position: absolute; top: 10px; right: 12px; width: 104px; height: 104px; color: var(--color-all); transform: rotate(-14deg); animation: stamp .42s .35s cubic-bezier(.5, 0, .9, .6) both; }
.stamp__text { font-size: 17px; font-weight: 900; letter-spacing: .06em; }
.stamp__brand { font-size: 13px; letter-spacing: .1em; }
.stamp__face { stroke: #5b21b6; }
@keyframes stamp {
  0% { transform: rotate(-26deg) scale(2.600); opacity: 0; }
  70% { transform: rotate(-14deg) scale(.92); opacity: 1; }
  100% { transform: rotate(-14deg) scale(1); opacity: 1; }
}
@media (prefers-reduced-motion: reduce) { .stamp { animation: none; } }

@container (min-width: 640px) {
  .ticket {
    --stub: 210px;
    grid-template: 1fr / 1fr var(--stub);
    -webkit-mask: radial-gradient(circle 13px at calc(100% - var(--stub)) 0, transparent 97%, #000) top / 100% 51% no-repeat,
                  radial-gradient(circle 13px at calc(100% - var(--stub)) 100%, transparent 97%, #000) bottom / 100% 51% no-repeat;
            mask: radial-gradient(circle 13px at calc(100% - var(--stub)) 0, transparent 97%, #000) top / 100% 51% no-repeat,
                  radial-gradient(circle 13px at calc(100% - var(--stub)) 100%, transparent 97%, #000) bottom / 100% 51% no-repeat;
  }
  .main { padding: 28px 200px 28px 32px; }
  .title, .place { padding-right: 0; }
  .title { font-size: 16px; }
  .place { font-size: 46px; }
  .facts { gap: 12px 40px; margin-top: 22px; }
  .facts dd { font-size: 20px; }
  .stub { flex-direction: column; justify-content: center; gap: 18px; border-top: 0; border-left: 2px dashed rgb(255 255 255 / .55); }
  .left { font-size: 44px; }
  .left--past { font-size: 24px; }
  .bars { width: 100%; height: 46px; }
  .stamp { top: 50%; right: 30px; width: 148px; height: 148px; margin-top: -74px; }
}
</style>
