<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { fetchMyMeetings } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
import FirstTip from '@/components/app/FirstTip.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'
import { countdown, hourLabel, todaySeoul } from '@/utils/schedule'
import { groupMeetings } from '@/utils/departure'
import RdvMascot from '@/components/app/RdvMascot.vue'

/**
 * 내 모임 (001-member US5, 006-departure-time US4, W-9.6 디자인): 탭(다가오는 약속 · 정하는 중 · 지난 약속) +
 * 다가오는 약속은 시간 · 장소가 모두 정해진 것(남은 시간 표시)과 장소가 남은 것으로 나눈다 (12-22).
 * 왼쪽 날짜 칸 · 가운데 이름 · 오른쪽 화살표의 카드 목록. 눌러서 맞는 권한으로 연다.
 */
const auth = useAuthStore()
const meetings = ref(null)
const error = ref(null)
const tab = ref('upcoming')

watch(() => auth.loggedIn, async (loggedIn) => {
  if (!loggedIn) return
  try {
    meetings.value = await fetchMyMeetings()
    const g = groupMeetings(meetings.value, todaySeoul())
    if (!g.upcoming.length && g.deciding.length) tab.value = 'deciding'
  } catch (e) {
    error.value = e
  }
}, { immediate: true })

// 남은 시간은 1초마다. 날짜가 넘어가면 묶음도 다시 나눈다
const now = ref(new Date())
const timer = setInterval(() => { now.value = new Date() }, 1000)
onBeforeUnmount(() => clearInterval(timer))
const today = computed(() => todaySeoul(now.value))
const groups = computed(() => (meetings.value ? groupMeetings(meetings.value, today.value) : null))
const TABS = [['upcoming', '다가오는 약속'], ['deciding', '정하는 중'], ['past', '지난 약속']]
const items = computed(() => groups.value?.[tab.value] ?? [])
const sections = computed(() => (tab.value !== 'upcoming' ? [{ key: tab.value, items: items.value }] : [
  { key: 'fixed', title: '시간과 장소 모두 확정', items: items.value.filter((m) => m.confirmedStationName) },
  { key: 'date', title: '장소만 정하면 돼요', items: items.value.filter((m) => !m.confirmedStationName) },
].filter((s) => s.items.length)))
const left = (m) => countdown(m.timeDate, m.timeStart, now.value)
const WEEK = ['일', '월', '화', '수', '목', '금', '토']
function day(iso) {
  const d = new Date(iso + 'T00:00:00')
  return { m: d.getMonth() + 1, d: d.getDate(), w: WEEK[d.getDay()] }
}
const ROLE = { HOST: ['주최', 'host'], INVITED: ['초대받음', 'invited'], PARTICIPANT: ['참여', 'part'] }
const EMPTY = { upcoming: '다가오는 약속이 없어요', deciding: '정하는 중인 모임이 없어요', past: '지난 약속이 없어요' }
/** "식사, 오후 6시, 종각" */
const detail = (m) => [m.purposeLabel, m.timeStart && hourLabel(m.timeStart),
  m.confirmedStationName || (tab.value === 'deciding' && '장소 정하는 중')].filter(Boolean).join(', ')
</script>

<template>
  <h1 class="title">내 모임</h1>

  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me/meetings" />
  <template v-else-if="auth.loggedIn">
    <BaseAlert v-if="error" tone="error" :title="error.message" />
    <template v-else-if="groups">
      <div class="tabs" role="tablist" aria-label="모임 구분">
        <button v-for="[k, l] in TABS" :key="k" type="button" role="tab" class="tab" :aria-selected="String(tab === k)" @click="tab = k">
          {{ l }} <span class="count">{{ groups[k].length }}</span>
        </button>
      </div>

      <FirstTip v-if="items.length" tip="my-meetings" class="tip-gap">모임을 누르면 이어서 할 수 있어요. 시간이나 장소가 아직이면 "정하는 중"에 있어요.</FirstTip>

      <template v-if="items.length">
      <section v-for="s in sections" :key="s.key" class="group">
      <h2 v-if="s.title">{{ s.title }} <span>{{ s.items.length }}</span></h2>
      <ul class="list">
        <li v-for="m in s.items" :key="m.shareToken">
          <RouterLink :to="'/m/' + m.shareToken" class="card" >
            <span v-if="m.timeDate" class="date" :class="{ on: s.key === 'fixed' }">
              <small>{{ day(m.timeDate).m }}월</small><b>{{ day(m.timeDate).d }}</b><small>{{ day(m.timeDate).w }}</small>
            </span>
            <span v-else class="date date--tbd" aria-hidden="true"><RdvIcon name="calendar" :size="20" /><small>미정</small></span>
            <span class="body">
              <span class="row1"><strong>{{ m.title || '이름 없는 모임' }}</strong><span class="role" :class="ROLE[m.role]?.[1]">{{ ROLE[m.role]?.[0] }}</span></span>
              <span class="row2">
                {{ detail(m) }}
              </span>
            </span>
            <span v-if="s.key === 'fixed'" class="dday"><b>{{ left(m).dday }}</b><small>{{ left(m).left ? `${left(m).left} 남음` : '약속 시간이에요' }}</small></span>
            <svg class="chev" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M9 5l7 7-7 7" /></svg>
          </RouterLink>
        </li>
      </ul>
      </section>
      </template>
      <div v-else class="empty">
        <RdvMascot mood="idle" :size="72" />
        <p>{{ EMPTY[tab] }}</p>
        <RouterLink v-if="tab !== 'past'" to="/meetings/new" class="cta">+ 모임 만들기</RouterLink>
      </div>
    </template>
  </template>
</template>

<style scoped>
.title { margin: 4px 0 20px; font-size: var(--font-title); font-weight: 800; line-height: 1.3; }
.tabs { display: flex; gap: 6px; margin-bottom: 16px; overflow-x: auto; scrollbar-width: none; }
.tab { flex: none; border: 0; box-shadow: none; min-height: 40px; padding: 0 14px; border-radius: var(--radius-sm); background: var(--color-fill); color: var(--color-text); font-weight: 600; font-size: 14px; }
.tab[aria-selected='true'] { background: var(--color-accent); color: var(--color-on-accent); }
.count { font-variant-numeric: tabular-nums; margin-left: 2px; }

.group + .group { margin-top: 28px; }
.group h2 { margin: 0 0 10px; font-size: 17px; font-weight: 700; }
.group h2 span { color: var(--color-accent-text); }
.dday { flex: none; display: grid; justify-items: end; line-height: 1.3; font-variant-numeric: tabular-nums; }
.dday b { font-size: 24px; font-weight: 800; letter-spacing: -0.02em; color: var(--color-accent-text); }
.dday small { font-size: 13px; font-weight: 600; }
@media (max-width: 400px) { .tabs { gap: 4px; } .tab { padding: 0 10px; font-size: 13px; } }
@media (max-width: 600px) {
  .card:has(.dday) { flex-wrap: wrap; }
  .card:has(.dday) .body { flex-basis: calc(100% - 110px); }
  .dday { order: 1; flex-basis: 100%; display: flex; align-items: baseline; justify-content: space-between; padding-top: 10px; border-top: 1px solid var(--color-border); }
}
.list { list-style: none; margin: 0; padding: 0; display: grid; gap: 10px; }
.card { display: flex; align-items: center; gap: 14px; padding: 14px 16px; border: 1px solid var(--color-border); border-radius: var(--radius-lg); background: var(--color-surface); text-decoration: none; color: inherit; transition: transform .12s, border-color .15s; }
.card:hover { border-color: var(--color-accent); }
.card:active { transform: scale(.99); }
.date { flex: none; width: 56px; height: 64px; border-radius: 16px; display: grid; place-items: center; align-content: center; background: var(--color-fill); line-height: 1.1; }
.date b { font-size: 22px; letter-spacing: -0.03em; font-variant-numeric: tabular-nums; }
.date small { font-size: 11px; font-weight: 600; }
.date.on { background: var(--color-primary); color: #fff; }
.date--tbd { font-size: 20px; gap: 2px; }
.body { flex: 1; min-width: 0; display: grid; gap: 3px; }
.row1 { display: flex; align-items: center; gap: 8px; min-width: 0; }
.row1 strong { font-size: 16px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.row2 { font-size: 13px; color: var(--color-text-muted); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.role { flex: none; font-size: 11px; font-weight: 700; padding: 2px 8px; border-radius: 6px; background: var(--color-fill); color: var(--color-text-muted); }
.role.host { color: var(--color-accent-text); }
.role.invited { background: var(--color-pick-band); color: var(--color-accent-text); }
.chev { flex: none; color: var(--color-text-subtle); }
.empty { text-align: center; padding: 40px 16px; border-radius: var(--radius-lg); background: var(--color-surface); border: 1px solid var(--color-border); display: grid; gap: 8px; justify-items: center; }
.empty p { margin: 0; color: var(--color-text-muted); font-weight: 600; }
.cta { margin-top: 6px; padding: 10px 18px; border-radius: var(--radius-sm); background: var(--color-accent); color: var(--color-on-accent); font-weight: 700; text-decoration: none; }
.tip-gap { margin: 18px 0 16px; }
</style>
