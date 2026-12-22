<script setup>
import ConfettiBurst from '@/components/app/ConfettiBurst.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { dateEn, dateLabel, rangeLabel, timeEn, timeLeft } from '@/utils/schedule'
import WriterRangi from './WriterRangi.vue'
import StampPrint from './StampPrint.vue'
import StampRangi from './StampRangi.vue'
import { HIT_SECONDS, playTicket } from './stampScene'

/**
 * 모임 화면 맨 위 약속 요약 (specs/003-schedule US6, FR-030): 확정된 날짜, 시간과 장소.
 * 둘 다 확정되면 공연 입장권 모양 (12-22 상윤): 본권(장소, 날짜, 시간) + 절취선 + 반쪽 표(D-day, 남은 시간).
 * 랑이가 흰 로고 도장을 찍고 티켓 위에 올라선다. 아직이면 시간, 장소 두 칸으로 보여 준다. 방식이 없는 예전 모임에서는 아무것도 보이지 않는다.
 */
const props = defineProps({
  schedule: { type: Object, default: null },
  placeName: { type: String, default: '' },
  title: { type: String, default: '' },
  people: { type: Number, default: 0 },
  /** 아직 도장을 찍기 전: 도장과 랑이를 숨겨 두고 play() 를 기다린다 */
  waiting: { type: Boolean, default: false },
})
const time = computed(() => props.schedule?.confirmedTime)
const done = computed(() => Boolean(time.value && props.placeName))
const steps = computed(() => [
  { label: '시간', value: time.value ? `${dateLabel(time.value.date)} ${rangeLabel(time.value)}` : '' },
  { label: '장소', value: props.placeName },
])

// 남은 시간: 1초마다 다시 센다
const now = ref(new Date())
const left = computed(() => (done.value ? timeLeft(time.value, now.value) : null))
const dday = computed(() => (left.value.days > 0 ? `D-${left.value.days}` : 'D-Day'))
let clock

// 글씨를 쓰고 도장 찍는 장면: 확정 창에서 "약속 보기"를 누른 뒤 한 번(waiting → play), 그 뒤로는 "도장 다시 찍기"로.
// 평소에는 이미 찍혀 있고 랑이가 티켓 위에 서 있다
const stage = ref(null)
const writer = ref(null)
const actor = ref(null)
const spot = ref(null)
const body = ref(null)
const print = ref(null)
const cast = ref(null)
const puffs = ref([])
const playing = ref(false)
const shots = ref(0)
let scene
async function play() {
  if (playing.value || !actor.value || matchMedia('(prefers-reduced-motion: reduce)').matches) return
  playing.value = true
  shots.value++
  scene = playTicket({ stage: stage.value, writer: writer.value, lines: [...stage.value.querySelectorAll('.facts dt, .facts dd, .left')], actor: actor.value, spot: spot.value, body: body.value, print: print.value, cast: cast.value, puffs: puffs.value })
  await scene.done
  playing.value = false
}
defineExpose({ play })

onMounted(() => { clock = setInterval(() => { now.value = new Date() }, 1000) })
onBeforeUnmount(() => {
  clearInterval(clock)
  scene?.stop()
})
</script>

<template>
  <div v-if="schedule?.mode" class="wrap" role="status">
    <div v-if="done" ref="stage" class="stage" :class="{ 'stage--waiting': waiting }">
      <ConfettiBurst v-if="shots" :key="shots" wide :after="HIT_SECONDS" />
      <button v-if="!waiting" type="button" class="again" :disabled="playing" @click="play">도장 다시 찍기</button>
      <div ref="body" class="body">
        <div class="glow" />
        <div class="ticket">
          <div class="main">
            <span v-if="title" class="title">{{ title }}</span>
            <strong class="place">{{ placeName }}</strong>
            <dl class="facts" lang="en">
              <div><dt>Date</dt><dd>{{ dateEn(time.date) }}</dd></div>
              <div><dt>Time</dt><dd>{{ timeEn(time.start) }}</dd></div>
              <div v-if="people"><dt>Guests</dt><dd>{{ people }}</dd></div>
            </dl>
          </div>
          <div class="stub">
            <strong v-if="left.state === 'past'" class="left left--text">지난 약속</strong>
            <strong v-else-if="left.state === 'now'" class="left left--text">지금 만나는 중</strong>
            <template v-else>
              <strong class="left" :class="{ 'left--long': dday.length > 3 }">{{ dday }}</strong>
              <div class="clock" aria-hidden="true">
                <div v-for="[value, unit] in [[left.hours, 'Hrs'], [left.minutes, 'Min'], [left.seconds, 'Sec']]" :key="unit">
                  <span class="flip" :class="{ 'flip--long': value.length > 2 }"><b :key="value">{{ value }}</b></span>{{ unit }}
                </div>
              </div>
            </template>
          </div>
        </div>
        <div ref="print" class="spot"><StampPrint /></div>
      </div>
      <div ref="spot" class="spot spot--fx" aria-hidden="true">
        <div ref="cast" class="cast" />
        <i v-for="n in 10" :key="n" ref="puffs" class="puff" />
      </div>
      <div ref="writer" class="writer"><WriterRangi :busy="playing" /></div>
      <div ref="actor" class="actor"><StampRangi :idle="!playing && !waiting" /></div>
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
/* 붓 든 랑이가 화면 끝을 넘어도 페이지가 옆으로 밀리지 않게, 화면 여백까지만 그린다 */
.wrap { --edge: 20px; margin-inline: calc(var(--edge) * -1); padding-inline: var(--edge); overflow-x: clip; }
@media (min-width: 640px) { .wrap { --edge: 24px; } }
@media (min-width: 1101px) { .wrap { --edge: calc((100vw - 1032px) / 2 - 10px); } }
.steps { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 10px; }
.step { position: relative; display: grid; gap: 2px; padding: 14px 44px 14px 18px; border: 1px solid var(--color-border); border-radius: var(--radius-md); background: var(--color-surface); }
.step__label { font-size: 13px; color: var(--color-text-muted); }
.step strong { font-size: 16px; font-weight: 600; color: var(--color-text-muted); }
.step--ok { border: 2px solid var(--color-primary); padding: 13px 43px 13px 17px; background: color-mix(in srgb, var(--color-primary) 6%, var(--color-surface)); }
.step--ok strong { font-weight: 700; color: var(--color-text); }
.step__check { position: absolute; right: 16px; top: 50%; transform: translateY(-50%); color: var(--color-primary); }

/* 티켓 위쪽은 랑이가 올라설 자리 */
.stage { --spot: 122px; position: relative; margin-top: 74px; perspective: 1100px; }
.body { position: relative; transform-origin: 50% 60%; }
.glow { position: absolute; inset: 30% 4% 12px; border-radius: 30px; box-shadow: 0 20px 32px rgb(124 58 237 / .4); }

/* 입장권: 좁으면 위아래(반쪽 표가 아래), 넓으면 좌우. 그라데이션은 예전 약속 카드 그대로 */
.ticket {
  --stub: 96px;
  position: relative; display: grid; grid-template-rows: 1fr var(--stub);
  border-radius: 20px; overflow: hidden; color: #fff; background: var(--gradient-splash);
  -webkit-mask: radial-gradient(circle 11px at 0 calc(100% - var(--stub)), transparent 97%, #000) left / 51% 100% no-repeat,
                radial-gradient(circle 11px at 100% calc(100% - var(--stub)), transparent 97%, #000) right / 51% 100% no-repeat;
          mask: radial-gradient(circle 11px at 0 calc(100% - var(--stub)), transparent 97%, #000) left / 51% 100% no-repeat,
                radial-gradient(circle 11px at 100% calc(100% - var(--stub)), transparent 97%, #000) right / 51% 100% no-repeat;
}
.main { display: grid; align-content: space-between; gap: 4px; min-width: 0; min-height: 212px; padding: 22px 22px 20px; }
.title { padding-right: 142px; font-size: 15px; font-weight: 700; }
.place { padding-right: 142px; font-size: 34px; font-weight: 900; line-height: 1.15; letter-spacing: -0.04em; overflow-wrap: anywhere; word-break: keep-all; }
/* 날짜, 시작 시각, 인원과 남은 시간의 단위는 영어 필기체 (D-106) */
.facts { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 10px 8px; margin: 0; font-family: var(--font-ticket); }
/* Playball 은 굵기가 하나라 작은 글자는 테두리로 진하게 한다 */
.facts dt { font-size: 16px; line-height: 1.2; -webkit-text-stroke: .5px; }
.facts dd { margin: 4px 0 0; font-size: min(23px, 6.4cqi); line-height: 1.15; white-space: nowrap; }
.stub { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 0 20px; border-top: 2px dashed rgb(255 255 255 / .6); background: rgb(59 7 100 / .16); }
.left { font-family: var(--font-ticket); font-size: 38px; font-weight: 400; line-height: 1; white-space: nowrap; -webkit-text-stroke: 1px; }
.left--long { font-size: min(34px, 9cqi); }
.left--text { font-family: var(--font-sans); font-size: 20px; font-weight: 900; letter-spacing: -0.03em; -webkit-text-stroke: 0; }

/* 남은 시간: 넘어가는 숫자판 */
.clock { display: flex; gap: 7px; font-variant-numeric: tabular-nums; }
.clock > div { text-align: center; font-family: var(--font-ticket); font-size: 15px; line-height: 1.6; -webkit-text-stroke: .4px; }
.flip { position: relative; display: grid; place-items: center; min-width: 48px; height: 44px; padding: 0 6px; border-radius: 9px; overflow: hidden; background: #2e1065; font-family: var(--font-sans); -webkit-text-stroke: 0; font-size: 24px; line-height: 1; }
.flip::after { content: ""; position: absolute; inset: 50% 0 auto; height: 1.5px; background: #12062b; }
.flip--long { font-size: 20px; }
.flip b { font-weight: 900; animation: flip .32s ease-out; }
@keyframes flip { from { transform: perspective(200px) rotateX(-70deg); } }

.spot { position: absolute; top: 20px; right: 24px; width: var(--spot); height: var(--spot); pointer-events: none; }
.actor { position: absolute; right: calc(24px + var(--spot) * .22); bottom: calc(100% - 3px); width: calc(var(--spot) * .56); transform-origin: 50% 94%; pointer-events: none; }
.cast { position: absolute; inset: 20% 4% 0; border-radius: 50%; background: radial-gradient(closest-side, rgb(45 10 90 / .55), transparent); opacity: 0; }
.puff { position: absolute; left: 50%; top: 60%; width: 14px; height: 14px; margin: -7px; border-radius: 50%; background: #fff; opacity: 0; }
/* 회전과 크기의 중심이 붓끝 (WriterRangi 의 14, 140 / 190, 158) */
.writer { position: absolute; left: 0; top: 0; z-index: 1; width: 122px; opacity: 0; transform-origin: 7.37% 88.6%; pointer-events: none; }
.stage--waiting :is(.actor, .body > .spot, .facts, .left) { visibility: hidden; }

/* 티켓 바로 위 빈자리: 좁으면 왼쪽, 넓으면 랑이 오른쪽 */
.again { position: absolute; left: 4px; bottom: 100%; min-height: 44px; padding: 0 4px; border: 0; background: none; color: var(--color-primary); font-size: 14px; font-weight: 700; text-decoration: underline; text-underline-offset: 4px; transition: opacity .2s; }
.again:hover { text-decoration-thickness: 2px; }
.again:disabled { opacity: 0; }
@media (prefers-reduced-motion: reduce) { .flip b { animation: none; } .again { display: none; } }

@container (min-width: 640px) {
  .writer { width: 178px; }
  .stage { --spot: 172px; margin-top: 104px; }
  .ticket {
    --stub: 232px;
    grid-template: 1fr / 1fr var(--stub);
    -webkit-mask: radial-gradient(circle 13px at calc(100% - var(--stub)) 0, transparent 97%, #000) top / 100% 51% no-repeat,
                  radial-gradient(circle 13px at calc(100% - var(--stub)) 100%, transparent 97%, #000) bottom / 100% 51% no-repeat;
            mask: radial-gradient(circle 13px at calc(100% - var(--stub)) 0, transparent 97%, #000) top / 100% 51% no-repeat,
                  radial-gradient(circle 13px at calc(100% - var(--stub)) 100%, transparent 97%, #000) bottom / 100% 51% no-repeat;
  }
  .main { min-height: 224px; padding: 30px 236px 28px 34px; }
  .title, .place { padding-right: 0; }
  .title { font-size: 16px; }
  .place { font-size: 48px; }
  .facts { justify-content: flex-start; gap: 10px 36px; }
  .facts dt { font-size: 22px; -webkit-text-stroke-width: .7px; }
  .facts dd { font-size: 35px; }
  /* 태블릿 세로: 도장 옆 자리가 좁다 */
  @container (max-width: 859px) { .facts { gap: 6px 22px; } .facts dt { font-size: 15px; } .facts dd { margin-top: 0; font-size: 23px; } }
  .stub { flex-direction: column; justify-content: center; gap: 18px; border-top: 0; border-left: 2px dashed rgb(255 255 255 / .6); }
  .left { font-size: 58px; -webkit-text-stroke-width: 1.4px; }
  .left--long { font-size: 52px; }
  .left--text { font-size: 24px; }
  .clock { gap: 8px; }
  .clock > div { font-size: 18px; }
  .flip { min-width: 56px; height: 54px; font-size: 29px; }
  .flip--long { font-size: 23px; }
  .spot { top: 50%; right: 264px; margin-top: calc(var(--spot) / -2); }
  .again { left: auto; right: 4px; }
  .actor { right: calc(264px + var(--spot) * .22); }
}
</style>
