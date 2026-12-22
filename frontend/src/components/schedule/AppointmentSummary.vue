<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed } from 'vue'
import { dateLabel, rangeLabel, timeLabel } from '@/utils/schedule'

/**
 * 모임 화면 맨 위 약속 요약 (specs/003-schedule US6, FR-030): 확정된 날짜 · 시간과 장소.
 * W-9.6: 둘 다 확정되면 베리 그라데이션 "티켓" 카드(왼쪽 날짜 · 가운데 절취선 · 오른쪽 시간과 장소),
 * 아직이면 시간 · 장소 두 칸으로 보여 주고, 정해진 칸만 색 테두리를 두른다 (12-22). 방식이 없는 예전 모임에서는 아무것도 보이지 않는다.
 */
const props = defineProps({
  schedule: { type: Object, default: null },
  placeName: { type: String, default: '' },
})
const time = computed(() => props.schedule?.confirmedTime)
const WEEK = ['일', '월', '화', '수', '목', '금', '토']
const day = computed(() => {
  if (!time.value?.date) return null
  const d = new Date(time.value.date + 'T00:00:00')
  return { month: d.getMonth() + 1, date: d.getDate(), week: WEEK[d.getDay()] }
})
const done = computed(() => Boolean(time.value && props.placeName))
const steps = computed(() => [
  { label: '시간', value: time.value ? `${dateLabel(time.value.date)} ${rangeLabel(time.value)}` : '' },
  { label: '장소', value: props.placeName },
])
</script>

<template>
  <div v-if="schedule?.mode" class="ticket" :class="{ 'is-done': done }" role="status">
    <template v-if="done">
      <div class="ticket__date" aria-hidden="true">
        <span class="month">{{ day.month }}월</span>
        <span class="d">{{ day.date }}</span>
        <span class="week">{{ day.week }}요일</span>
      </div>
      <div class="ticket__cut" aria-hidden="true"></div>
      <div class="ticket__info">
        <span class="badge">약속 확정</span>
        <strong class="place">{{ placeName }}</strong>
        <span class="time">{{ timeLabel(time) }}</span>
      </div>
    </template>
    <template v-else>
      <div v-for="x in steps" :key="x.label" class="step" :class="{ 'step--ok': x.value }">
        <span class="step__label">{{ x.label }}</span>
        <strong>{{ x.value || '아직 안 정했어요' }}</strong>
        <RdvIcon v-if="x.value" name="check" :size="18" :stroke="2.6" class="step__check" />
      </div>
    </template>
  </div>
</template>

<style scoped>
.ticket:not(.is-done) { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 10px; }
.step { position: relative; display: grid; gap: 2px; padding: 14px 44px 14px 18px; border: 1px solid var(--color-border); border-radius: var(--radius-md); background: var(--color-surface); }
.step__label { font-size: 13px; color: var(--color-text-muted); }
.step strong { font-size: 16px; font-weight: 600; color: var(--color-text-muted); }
.step--ok { border: 2px solid var(--color-primary); padding: 13px 43px 13px 17px; background: color-mix(in srgb, var(--color-primary) 6%, var(--color-surface)); }
.step--ok strong { font-weight: 700; color: var(--color-text); }
.step__check { position: absolute; right: 16px; top: 50%; transform: translateY(-50%); color: var(--color-primary); }
.badge { justify-self: start; font-size: 11px; font-weight: 800; letter-spacing: .04em; padding: 4px 10px; border-radius: 999px; background: rgb(255 255 255 / .22); color: #fff; }

/* 확정 티켓: 양옆에 반원 홈, 가운데 점선 절취선 */
.ticket.is-done {
  position: relative;
  display: grid;
  border-radius: 22px;
  border: 0;
  padding: 0;
  grid-template-columns: 96px 0 1fr;
  gap: 0;
  color: #fff;
  background: var(--color-primary);
  box-shadow: 0 18px 36px -20px rgb(124 58 237 / .8);
  overflow: hidden;
  -webkit-mask: radial-gradient(circle 12px at 96px 0, transparent 98%, #000) top / 100% 51% no-repeat,
                radial-gradient(circle 12px at 96px 100%, transparent 98%, #000) bottom / 100% 51% no-repeat;
          mask: radial-gradient(circle 12px at 96px 0, transparent 98%, #000) top / 100% 51% no-repeat,
                radial-gradient(circle 12px at 96px 100%, transparent 98%, #000) bottom / 100% 51% no-repeat;
}
.ticket__date { display: grid; place-items: center; align-content: center; padding: 18px 8px; background: rgb(255 255 255 / .12); text-align: center; }
.ticket__date .month, .ticket__date .week { font-size: 12px; font-weight: 700; opacity: .9; }
.ticket__date .d { font-size: 38px; font-weight: 800; line-height: 1.05; letter-spacing: -0.04em; font-variant-numeric: tabular-nums; }
.ticket__cut { border-left: 2px dashed rgb(255 255 255 / .5); margin: 16px 0; }
.ticket__info { display: grid; gap: 4px; align-content: center; padding: 18px 20px; min-width: 0; }
.place { font-size: 22px; letter-spacing: -0.03em; line-height: 1.25; overflow-wrap: anywhere; }
.time { font-size: 14px; font-weight: 600; opacity: .95; }
</style>
