<script setup>
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { fetchFriends, fetchSharedMeetings, setFavorite, setFriendGroups, unfriend } from '@/api/friendApi'
import { friendAvatarUrl } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
import { dateLong, hourLabel, todaySeoul } from '@/utils/schedule'
import NameTag from '@/components/app/NameTag.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import UserAvatar from '@/components/app/UserAvatar.vue'
import FirstTip from '@/components/app/FirstTip.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import MeetingCalendar from '@/components/friend/MeetingCalendar.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'

/**
 * 친구 한 명 (12-22 상윤): 즐겨찾기와 그룹, 만난 날 달력, 어디서 누구와 만났는지. 모두 나만 본다.
 * 즐겨찾기와 그룹은 누르는 즉시 저장한다.
 */
const PAGE_SIZE = 5
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const code = computed(() => String(route.params.code))

const friend = ref(null)
const groups = ref([])
const meetings = ref(null)
const error = ref(null)
const busy = ref(false)

async function loadFriend() {
  const data = await fetchFriends()
  groups.value = data.groups
  friend.value = data.friends.find((f) => f.code === code.value) ?? null
  if (!friend.value) error.value = { message: '친구를 찾을 수 없어요.' }
}
async function load() {
  error.value = null
  friend.value = meetings.value = null
  try {
    await loadFriend()
    if (friend.value) meetings.value = await fetchSharedMeetings(code.value)
  } catch (e) {
    error.value = e
  }
}
watch([() => auth.loggedIn, code], ([on]) => { if (on) load() }, { immediate: true })

async function act(fn) {
  busy.value = true
  error.value = null
  try {
    await fn()
    return true
  } catch (e) {
    error.value = e
    return false
  } finally {
    busy.value = false
  }
}
const toggleFavorite = () => act(async () => {
  await setFavorite(code.value, !friend.value.favorite)
  await loadFriend()
})
const toggleGroup = (id) => act(async () => {
  const now = friend.value.groups
  await setFriendGroups(code.value, now.includes(id) ? now.filter((x) => x !== id) : [...now, id])
  await loadFriend()
})
async function remove() {
  if (!confirm(`${friend.value.nickname}님을 친구에서 삭제할까요? 그룹에서도 빠져요.`)) return
  if (await act(() => unfriend(code.value))) router.replace('/me/friends')
}

// ---------------- 함께한 약속
const today = todaySeoul()
const day = ref(null)
const page = ref(1)
watch([day, code], () => { page.value = 1 })
watch(code, () => { day.value = null })
const listed = computed(() => (day.value ? meetings.value.filter((m) => m.date === day.value) : meetings.value))
const pages = computed(() => Math.max(1, Math.ceil(listed.value.length / PAGE_SIZE)))
const shown = computed(() => listed.value.slice((page.value - 1) * PAGE_SIZE, page.value * PAGE_SIZE))
function when(m) {
  const year = m.date.slice(0, 4) === today.slice(0, 4) ? '' : m.date.slice(0, 4) + '년 '
  return year + dateLong(m.date) + (m.start ? ' ' + hourLabel(m.start) : '')
}
</script>

<template>
  <LoginRequired v-if="auth.checked && !auth.loggedIn" :redirect="route.fullPath" />
  <template v-else>
    <RouterLink to="/me/friends" class="back"><RdvIcon name="chevron-left" :size="20" /> 친구</RouterLink>
    <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />

    <template v-if="friend">
      <BasePanel class="gap">
        <div class="who">
          <UserAvatar :src="friendAvatarUrl(friend.code)" :name="friend.nickname" :size="76" />
          <div class="who__text">
            <h1>{{ friend.nickname }}</h1>
            <p>올해 함께한 약속 <b>{{ friend.met }}번</b></p>
          </div>
          <button type="button" class="fav" :aria-pressed="String(friend.favorite)" :disabled="busy" @click="toggleFavorite">
            <RdvIcon name="star" :size="18" /> 즐겨찾기
          </button>
        </div>
        <div v-if="groups.length" class="groups" role="group" aria-label="그룹">
          <strong>그룹</strong>
          <button v-for="g in groups" :key="g.id" type="button" class="chip" :aria-pressed="String(friend.groups.includes(g.id))" :disabled="busy" @click="toggleGroup(g.id)">
            <RdvIcon v-if="friend.groups.includes(g.id)" name="check" :size="14" :stroke="2.4" />{{ g.name }}
          </button>
        </div>
      </BasePanel>

      <FirstTip v-if="meetings?.length" tip="friend-days" holding="calendar" class="gap">달력에서 색칠된 날을 누르면 그날 만난 약속만 볼 수 있어요.</FirstTip>
      <div v-if="meetings?.length" class="cols">
        <BasePanel title="만난 날"><MeetingCalendar :key="code" v-model="day" :dates="meetings.map((m) => m.date)" /></BasePanel>
        <BasePanel :title="day ? dateLong(day) : '함께한 약속'">
          <template v-if="day" #actions><BaseButton variant="ghost" @click="day = null">전체 보기</BaseButton></template>
          <ul class="list">
            <li v-for="(m, i) in shown" :key="m.date + i">
              <div class="top">
                <strong class="place"><RdvIcon name="pin" :size="18" /> {{ m.place }}</strong>
                <span v-if="m.date > today" class="soon">다가오는 약속</span>
                <RouterLink v-if="m.shareToken" :to="`/m/${m.shareToken}`" class="open">모임 보기</RouterLink>
              </div>
              <p>{{ when(m) }}, {{ m.title || m.purposeLabel }}</p>
              <div class="with">
                <template v-if="m.with.length">
                  <NameTag v-for="(p, n) in m.with" :key="n" :name="p.nickname" :src="p.code ? friendAvatarUrl(p.code) : null" />
                  <span>함께</span>
                </template>
                <span v-else>둘이서</span>
              </div>
            </li>
          </ul>
          <nav v-if="pages > 1" class="pager" aria-label="쪽 넘기기">
            <BaseButton variant="ghost" class="pager__btn" aria-label="이전 쪽" :disabled="page === 1" @click="page--"><RdvIcon name="chevron-left" :size="18" /></BaseButton>
            <span role="status">{{ page }} / {{ pages }}</span>
            <BaseButton variant="ghost" class="pager__btn" aria-label="다음 쪽" :disabled="page === pages" @click="page++"><RdvIcon name="chevron" :size="18" /></BaseButton>
          </nav>
        </BasePanel>
      </div>
      <BasePanel v-else-if="meetings" class="none">
        <p>아직 함께한 약속이 없어요</p>
        <RouterLink to="/meetings/new" class="cta">모임 만들기</RouterLink>
      </BasePanel>

      <button type="button" class="danger" :disabled="busy" @click="remove">친구 삭제</button>
    </template>
  </template>
</template>

<style scoped>
.back { display: inline-flex; align-items: center; gap: 4px; min-height: 44px; margin-left: -4px; font-weight: 700; color: var(--color-text); text-decoration: none; }
.gap { margin-bottom: 16px; }
.who { display: flex; flex-wrap: wrap; align-items: center; gap: 12px 18px; }
.who__text { flex: 1; min-width: 150px; }
.who h1 { margin: 0; font-size: 26px; font-weight: 800; letter-spacing: -0.03em; overflow-wrap: anywhere; }
.who p { margin: 2px 0 0; }
.who b { color: var(--color-accent-text); }
.fav { display: inline-flex; align-items: center; gap: 6px; min-height: 44px; padding: 0 16px; border: 1px solid var(--color-border-strong); border-radius: var(--radius-sm); background: none; font-weight: 700; color: var(--color-text); }
.fav[aria-pressed='true'] { border-color: #f5a524; }
.fav[aria-pressed='true'] :deep(svg) { color: #f5a524; fill: #f5a524; }
.groups { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.groups strong { margin-right: 4px; font-size: 14px; }
.chip { display: inline-flex; align-items: center; gap: 4px; min-height: 40px; padding: 0 14px; border: 0; border-radius: var(--radius-sm); background: var(--color-fill); font-size: 14px; font-weight: 600; color: var(--color-text); }
.chip[aria-pressed='true'] { background: var(--color-accent); color: var(--color-on-accent); }

.cols { display: grid; gap: 16px; }
@media (min-width: 1024px) { .cols { grid-template-columns: 336px minmax(0, 1fr); align-items: start; } }
.list { list-style: none; margin: 0; padding: 0; }
.list li { padding: 16px 0; }
.list li:first-child { padding-top: 0; }
.list li + li { border-top: 1px solid var(--color-border); }
.list p { margin: 2px 0 10px; }
.top { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 10px; }
.place { display: inline-flex; align-items: center; gap: 4px; font-size: 18px; font-weight: 800; }
.place :deep(svg) { color: var(--color-accent-text); }
.soon { padding: 3px 8px; border-radius: 8px; background: var(--color-pick-band); font-size: 13px; font-weight: 700; color: var(--color-accent-text); }
.open { margin-left: auto; font-size: 14px; font-weight: 700; color: var(--color-accent-text); }
.with { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; font-size: 14px; font-weight: 600; }
.pager { display: flex; align-items: center; justify-content: center; gap: 16px; font-weight: 700; font-variant-numeric: tabular-nums; }
.pager__btn { width: 44px; min-height: 44px; padding: 0; }
.none { justify-items: center; text-align: center; }
.none p { margin: 0 0 12px; font-weight: 600; }
.cta { display: inline-block; padding: 10px 18px; border-radius: var(--radius-sm); background: var(--color-accent); color: var(--color-on-accent); font-weight: 700; text-decoration: none; }
.danger { display: block; margin: 20px auto 0; min-height: 44px; border: 0; background: none; font-size: 14px; font-weight: 600; color: var(--color-bad); }
.danger:hover { text-decoration: underline; }
</style>
