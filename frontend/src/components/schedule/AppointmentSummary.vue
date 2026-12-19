<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed } from 'vue'
import { timeLabel } from '@/utils/schedule'

/**
 * 모임 화면 맨 위 약속 요약 (specs/003-schedule US6, FR-030): 확정된 날짜 · 시간과 장소.
 * W-9.6: 둘 다 확정되면 베리 그라데이션 "티켓" 카드(왼쪽 날짜 · 가운데 절취선 · 오른쪽 시간과 장소),
 * 아직이면 점선 카드에 무엇이 남았는지 보여 준다. 방식이 없는 예전 모임에서는 아무것도 보이지 않는다.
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
      <span class="badge badge--soft">약속 정하는 중</span>
      <div class="todo">
        <span :class="{ ok: time }"><i aria-hidden="true"><RdvIcon v-if="time" name="check" :size="12" :stroke="3" /><template v-else>1</template></i>{{ time ? timeLabel(time) : '시간 정하기' }}</span>
        <span :class="{ ok: placeName }"><i aria-hidden="true"><RdvIcon v-if="placeName" name="check" :size="12" :stroke="3" /><template v-else>2</template></i>{{ placeName || '장소 정하기' }}</span>
      </div>
    </template>
  </div>
</template>

<style scoped>
.ticket { border-radius: 22px; padding: 16px 18px; border: 1.5px dashed var(--color-border-strong); background: var(--color-surface); display: grid; gap: 10px; }
.badge { justify-self: start; font-size: 11px; font-weight: 800; letter-spacing: .04em; padding: 4px 10px; border-radius: 999px; background: rgb(255 255 255 / .22); color: #fff; }
.badge--soft { background: rgb(139 92 246 / .1); color: var(--color-brand-text); }
.todo { display: flex; flex-wrap: wrap; gap: 8px 16px; font-weight: 600; }
.todo span { display: inline-flex; align-items: center; gap: 8px; color: var(--color-text-muted); }
.todo span.ok { color: var(--color-text); }
.todo i { font-style: normal; width: 22px; height: 22px; border-radius: 50%; display: grid; place-items: center; font-size: 11px; font-weight: 800; background: var(--color-fill); }
.todo span.ok i { background: var(--color-good-bg); color: var(--color-good); }

/* 확정 티켓: 양옆에 반원 홈, 가운데 점선 절취선 */
.ticket.is-done {
  position: relative;
  border: 0;
  padding: 0;
  grid-template-columns: 96px 0 1fr;
  gap: 0;
  color: #fff;
  background: var(--gradient-splash);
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
