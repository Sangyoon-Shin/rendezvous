<script setup>
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import {
  acceptFriend, addGroup, deleteGroup, dropFriendRequest, fetchFriends, renameGroup, requestFriend, setGroupMembers,
} from '@/api/friendApi'
import { useAuthStore } from '@/stores/auth'
import RdvIcon from '@/components/app/RdvIcon.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import FirstTip from '@/components/app/FirstTip.vue'
import PersonTile from '@/components/app/PersonTile.vue'
import UserAvatar from '@/components/app/UserAvatar.vue'
import { FRIEND_SORTS, sortFriends } from '@/utils/friends'
import { dateLabel } from '@/utils/schedule'
import { friendAvatarUrl } from '@/api/memberApi'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'

/**
 * 친구 (W-4, specs/002-friends). 12-21 상윤: 친구 · 그룹을 탭으로 나누고, 목록에는 이름 · 그룹 · 만난 횟수만.
 * 친구를 누르면 친구 화면(FriendView)에서 만난 기록을 보고 즐겨찾기 · 그룹 · 삭제를 한다.
 * 그룹 설정 창에서는 이름을 바꾸고 친구를 얼굴로 골라 넣고 뺀다 (12-22 상윤). 친구 추가(내 코드 · 코드로 요청 · 보낸 요청)는 오른쪽 위 버튼의 창에서.
 * "자주 만난 친구"(올해 함께 확정된 모임 수, 서로 +1)는 친구 탭 위에 작게. 그룹 · 순위는 나만 본다.
 */
const auth = useAuthStore()
const data = ref(null)
const error = ref(null)
const info = ref('')
const busy = ref(false)
// 탭은 주소에 남긴다: 친구 화면에 다녀와도 보던 탭 그대로
const route = useRoute()
const router = useRouter()
const tab = computed({
  get: () => (route.query.tab === 'groups' ? 'groups' : 'friends'),
  set: (v) => router.replace({ query: v === 'groups' ? { tab: 'groups' } : {} }),
})
const SORT_KEY = 'rdv-friend-sort'
const sort = ref('name')
try { sort.value = localStorage.getItem(SORT_KEY) || 'name' } catch { /* 저장소를 못 쓰면 이름순 */ }
watch(sort, (v) => { try { localStorage.setItem(SORT_KEY, v) } catch { /* 무시 */ } })
const filter = ref('ALL')

const adding = ref(false)
const codeInput = ref('')
const showCode = ref(false)

const currentGroup = ref(null) // 설정 창을 연 그룹
const groupName = ref('')
const members = ref([]) // 그룹 설정 창에서 고른 친구 코드
const openGroups = ref([])
const toggleGroup = (id) => {
  openGroups.value = openGroups.value.includes(id) ? openGroups.value.filter((x) => x !== id) : [...openGroups.value, id]
}
const newGroup = ref('')

async function load() {
  data.value = await fetchFriends()
}
watch(() => auth.loggedIn, (v) => { if (v) load().catch((e) => (error.value = e)) }, { immediate: true })

async function act(fn, done = '') {
  busy.value = true
  error.value = null
  info.value = ''
  try {
    await fn()
    await load()
    info.value = done
    return true
  } catch (e) {
    error.value = e
    return false
  } finally {
    busy.value = false
  }
}

const all = computed(() => sortFriends(data.value?.friends ?? [], sort.value))
const friends = computed(() => (filter.value === 'FAV' ? all.value.filter((f) => f.favorite) : all.value))
const top3 = computed(() => (data.value?.friends ?? []).filter((f) => f.met > 0).slice(0, 3))
const favCount = computed(() => all.value.filter((f) => f.favorite).length)
const groupLabel = (id) => data.value?.groups.find((g) => g.id === id)?.name ?? ''
const groupsOf = (f) => f.groups.map(groupLabel).filter(Boolean)
const metText = (f) => (sort.value === 'recent' && f.lastMet ? `${dateLabel(f.lastMet)}에 만남` : `${f.met}번 만남`)
const membersOf = (g) => all.value.filter((f) => f.groups.includes(g.id))
// 그룹 설정 창: 이미 든 친구부터 (창을 연 때의 순서를 지켜 눌러도 자리가 바뀌지 않는다)
const everyone = computed(() => {
  const id = currentGroup.value?.id
  return sortFriends(data.value?.friends ?? [], 'name').sort((a, b) => b.groups.includes(id) - a.groups.includes(id))
})
const initial = (name) => name.replace(/^데모-/, '').slice(0, 1)

// ---------------- 친구 추가
async function send() {
  let msg = ''
  const ok = await act(async () => {
    const r = await requestFriend(codeInput.value.trim())
    codeInput.value = ''
    msg = r.status === 'FRIENDS' ? `${r.person.nickname}님과 친구가 됐어요` : `${r.person.nickname}님에게 요청을 보냈어요`
  })
  if (ok) info.value = msg
}
async function copyCode() {
  try {
    await navigator.clipboard.writeText(data.value.code)
    info.value = '내 친구 코드를 복사했어요'
  } catch {
    info.value = `내 친구 코드: ${data.value.code}`
  }
}

// ---------------- 그룹
const makeGroup = async () => {
  const name = newGroup.value.trim()
  if (name && (await act(() => addGroup(name), `"${name}" 그룹을 만들었어요`))) newGroup.value = ''
}
function openGroup(g) {
  currentGroup.value = g
  groupName.value = g.name
  members.value = membersOf(g).map((f) => f.code)
}
const toggleMember = (code) => {
  members.value = members.value.includes(code) ? members.value.filter((c) => c !== code) : [...members.value, code]
}
async function saveGroup() {
  const g = currentGroup.value
  const name = groupName.value.trim()
  const before = membersOf(g).map((f) => f.code).sort().join()
  const ok = await act(async () => {
    if (name !== g.name) await renameGroup(g.id, name)
    if (members.value.slice().sort().join() !== before) await setGroupMembers(g.id, members.value)
  }, '그룹을 저장했어요')
  if (ok) currentGroup.value = null
}
async function removeGroup() {
  const g = currentGroup.value
  if (!confirm(`"${g.name}" 그룹을 삭제할까요? 친구는 그대로 남아요.`)) return
  if (await act(() => deleteGroup(g.id), '그룹을 삭제했어요')) currentGroup.value = null
}
</script>

<template>
  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me/friends" />
  <template v-else-if="auth.loggedIn && data">
    <header class="head">
      <h1>친구</h1>
      <button type="button" class="head__add" @click="adding = true"><RdvIcon name="user-plus" :size="18" /> 친구 추가</button>
    </header>

    <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />
    <p v-if="info" class="toast" role="status">{{ info }}</p>

    <!-- 받은 요청은 있을 때만 맨 위에 -->
    <section v-if="data.received.length" class="requests">
      <h2>받은 친구 요청 <b>{{ data.received.length }}</b></h2>
      <ul>
        <li v-for="p in data.received" :key="p.code">
          <span class="avatar">{{ initial(p.nickname) }}</span>
          <strong>{{ p.nickname }}</strong>
          <span class="requests__btns">
            <BaseButton variant="ghost" :disabled="busy" @click="act(() => dropFriendRequest(p.code), '요청을 거절했어요')">거절</BaseButton>
            <BaseButton variant="primary" :disabled="busy" @click="act(() => acceptFriend(p.code), `${p.nickname}님과 친구가 됐어요`)">수락</BaseButton>
          </span>
        </li>
      </ul>
    </section>

    <nav class="tabs" role="tablist" aria-label="친구, 그룹">
      <button type="button" role="tab" :aria-selected="tab === 'friends'" @click="tab = 'friends'">친구 <span>{{ all.length }}</span></button>
      <button type="button" role="tab" :aria-selected="tab === 'groups'" @click="tab = 'groups'">그룹 <span>{{ data.groups.length }}</span></button>
    </nav>

    <!-- 친구 탭 -->
    <template v-if="tab === 'friends'">
      <section v-if="top3.length" class="top" aria-label="올해 자주 만난 친구">
        <h2>올해 자주 만난 친구</h2>
        <ol>
          <li v-for="f in top3" :key="f.code">
            <RouterLink :to="`/me/friends/${f.code}`" class="badge">
              <span class="badge__slot" aria-hidden="true"></span>
              <UserAvatar :src="friendAvatarUrl(f.code)" :name="f.nickname" :size="64" class="badge__face" />
              <strong class="badge__name">{{ f.nickname }}</strong>
              <span>{{ f.met }}번 만났어요</span>
            </RouterLink>
          </li>
        </ol>
      </section>

      <div class="bar">
        <div class="filter" role="group" aria-label="보기">
          <button type="button" :aria-pressed="filter === 'ALL'" @click="filter = 'ALL'">전체</button>
          <button type="button" :aria-pressed="filter === 'FAV'" @click="filter = 'FAV'">즐겨찾기 {{ favCount }}</button>
        </div>
        <div class="sort" role="group" aria-label="정렬">
          <button v-for="o in FRIEND_SORTS" :key="o.value" type="button" :aria-pressed="String(sort === o.value)" @click="sort = o.value">{{ o.label }}</button>
        </div>
      </div>

      <FirstTip v-if="all.length" tip="friend-settings" class="gap tip-below">친구를 누르면 언제 어디서 만났는지 볼 수 있어요. 즐겨찾기와 그룹도 거기서 정해요.</FirstTip>

      <ul v-if="friends.length" class="list">
        <li v-for="f in friends" :key="f.code">
          <RouterLink :to="`/me/friends/${f.code}`" class="row">
            <UserAvatar :src="friendAvatarUrl(f.code)" :name="f.nickname" :size="44" />
            <span class="row__main">
              <strong>{{ f.nickname }}<RdvIcon v-if="f.favorite" class="row__star" name="star" :size="14" label="즐겨찾기" /></strong>
              <span v-if="groupsOf(f).length" class="row__groups"><span v-for="g in groupsOf(f)" :key="g">{{ g }}</span></span>
            </span>
            <span class="row__meta">{{ metText(f) }}</span>
            <RdvIcon class="row__chev" name="chevron" :size="18" />
          </RouterLink>
        </li>
      </ul>
      <div v-else class="empty">
        <RdvMascot mood="wave" :size="64" />
        <p>{{ filter === 'FAV' ? '즐겨찾기한 친구가 없어요. 친구를 눌러 즐겨찾기를 켜 보세요.' : '아직 친구가 없어요. 오른쪽 위 "친구 추가"에서 코드로 요청해 보세요.' }}</p>
      </div>
    </template>

    <!-- 그룹 탭 -->
    <template v-else>
      <!-- 12-21 상윤: 그룹을 누르면 펼쳐져 멤버 목록. 이름 바꾸기 · 삭제는 오른쪽 설정 버튼 -->
      <FirstTip v-if="data.groups.length" tip="friend-groups" class="gap">그룹을 누르면 친구들이 펼쳐져요. 모임에 초대할 때 그룹째 한 번에 부를 수 있어요.</FirstTip>
      <ul v-if="data.groups.length" class="list">
        <li v-for="g in data.groups" :key="g.id" class="group">
          <div class="group__head">
            <button type="button" class="row group__toggle" :aria-expanded="String(openGroups.includes(g.id))" @click="toggleGroup(g.id)">
              <span class="row__main"><strong>{{ g.name }} <b class="group__count">{{ g.count }}</b></strong></span>
              <span class="group__faces" aria-hidden="true">
                <UserAvatar v-for="f in membersOf(g).slice(0, 5)" :key="f.code" :src="friendAvatarUrl(f.code)" :name="f.nickname" :size="36" />
              </span>
              <RdvIcon class="group__chev" name="chevron-down" :size="18" />
            </button>
            <button type="button" class="group__set" :aria-label="g.name + ' 그룹 설정'" @click="openGroup(g)"><RdvIcon name="sliders" :size="18" /></button>
          </div>
          <ul v-if="openGroups.includes(g.id)" class="group__members">
            <li v-for="f in membersOf(g)" :key="f.code">
              <RouterLink :to="`/me/friends/${f.code}`" class="member">
                <UserAvatar :src="friendAvatarUrl(f.code)" :name="f.nickname" :size="32" />
                <span>{{ f.nickname }}</span>
                <span class="member__met">{{ metText(f) }}</span>
              </RouterLink>
            </li>
            <li v-if="!membersOf(g).length" class="group__empty">아직 넣은 친구가 없어요. 오른쪽 설정 버튼에서 골라 넣어 보세요.</li>
          </ul>
        </li>
      </ul>
      <div v-else class="empty"><p>그룹을 만들어 친구를 묶어 보세요. 모임에 그룹째 초대할 수 있어요.</p></div>
      <form class="new-group" @submit.prevent="makeGroup">
        <input v-model="newGroup" type="text" maxlength="12" placeholder="새 그룹 이름 (예: 대학 동기, SSAFY)" aria-label="새 그룹 이름" />
        <BaseButton type="submit" variant="primary" :disabled="busy || !newGroup.trim()">만들기</BaseButton>
      </form>
    </template>

    <!-- 친구 추가 창 -->
    <BaseModal :open="adding" title="친구 추가" @close="adding = false">
      <form class="sheet" @submit.prevent="send">
        <label for="friend-code" class="sheet__label">친구 코드로 요청</label>
        <div class="sheet__inline">
          <input id="friend-code" v-model="codeInput" type="text" maxlength="9" placeholder="친구에게 받은 8자 코드" autocomplete="off" />
          <BaseButton type="submit" variant="primary" :disabled="busy || codeInput.trim().length < 8">요청</BaseButton>
        </div>
        <div class="sheet__code">
          <button type="button" class="sheet__toggle" :aria-expanded="String(showCode)" @click="showCode = !showCode">
            내 친구 코드 {{ showCode ? '숨기기' : '보기' }}
          </button>
          <div v-if="showCode" class="code-row">
            <strong class="code">{{ data.code }}</strong>
            <BaseButton variant="ghost" @click="copyCode"><RdvIcon name="copy" :size="15" /> 복사</BaseButton>
          </div>
        </div>
        <div v-if="data.sent.length" class="sheet__sent">
          <p class="sheet__label">보낸 요청</p>
          <ul>
            <li v-for="p in data.sent" :key="p.code">
              <span>{{ p.nickname }} <span class="muted">수락 기다리는 중</span></span>
              <BaseButton variant="link" :disabled="busy" @click="act(() => dropFriendRequest(p.code), '요청을 취소했어요')">취소</BaseButton>
            </li>
          </ul>
        </div>
      </form>
    </BaseModal>

    <!-- 그룹 설정 창 -->
    <BaseModal :open="Boolean(currentGroup)" title="그룹 설정" @close="currentGroup = null">
      <form v-if="currentGroup" class="sheet" @submit.prevent="saveGroup">
        <label for="group-name" class="sheet__label">그룹 이름</label>
        <input id="group-name" v-model="groupName" type="text" maxlength="12" />
        <div class="sheet__block">
          <p class="sheet__label">친구 {{ members.length }}명</p>
          <div v-if="everyone.length" class="people">
            <PersonTile v-for="f in everyone" :key="f.code" :name="f.nickname" :src="friendAvatarUrl(f.code)" :picked="members.includes(f.code)" @click="toggleMember(f.code)" />
          </div>
          <p v-else class="muted">친구를 추가하면 여기서 골라 넣을 수 있어요.</p>
        </div>
        <BaseButton type="submit" variant="primary" block :disabled="busy || !groupName.trim()">저장</BaseButton>
        <button type="button" class="sheet__danger" :disabled="busy" @click="removeGroup">그룹 삭제</button>
      </form>
    </BaseModal>
  </template>
</template>

<style scoped>
.head { display: flex; align-items: center; justify-content: space-between; margin: 4px 0 20px; }
.head h1 { margin: 0; font-size: var(--font-title); font-weight: 800; line-height: 1.3; }
.head__add { display: inline-flex; align-items: center; gap: 6px; min-height: 40px; padding: 0 14px; border: 0; border-radius: var(--radius-sm); background: var(--color-fill); font-size: 14px; font-weight: 600; color: var(--color-text); }
.head__add:hover { background: var(--color-border); }
.gap { margin-bottom: 12px; }
.muted { color: var(--color-text-muted); }
.toast { margin: 0 0 12px; padding: 10px 14px; border-radius: 12px; background: var(--color-fill); font-size: 14px; }

.avatar { flex: none; width: 40px; height: 40px; border-radius: 50%; display: grid; place-items: center; background: var(--color-fill); font-weight: 700; color: var(--color-text); }

.requests { margin-bottom: 20px; padding: 16px; border: 1px solid var(--color-border); border-radius: 16px; background: var(--color-surface); }
.requests h2 { margin: 0 0 10px; font-size: 15px; font-weight: 700; }
.requests h2 b { color: var(--color-primary); }
.requests ul { list-style: none; margin: 0; padding: 0; display: grid; gap: 10px; }
.requests li { display: flex; align-items: center; gap: 12px; }
.requests__btns { margin-left: auto; display: flex; gap: 6px; }
/* 거절과 수락은 색만 다르고 크기는 같게 (12-22) */
.requests__btns :deep(.btn) { min-width: 68px; min-height: 44px; padding: 8px 16px; font-size: 15px; font-weight: 700; }

/* 탭: 밑줄 */
.tabs { display: flex; gap: 24px; border-bottom: 1px solid var(--color-border); margin-bottom: 20px; }
.tabs button { position: relative; padding: 10px 0 12px; border: 0; border-radius: 0; background: none; font-size: 17px; font-weight: 600; color: var(--color-text-muted); }
.tabs button span { font-weight: 500; }
.tabs button[aria-selected='true'] { color: var(--color-accent-text); font-weight: 800; }
.tabs button[aria-selected='true']::after { content: ''; position: absolute; left: 0; right: 0; bottom: -1px; height: 2px; background: var(--color-accent); }

.top { margin-bottom: 20px; }
.top h2 { margin: 0 0 10px; }
.top h2 { font-size: 15px; font-weight: 700; }
.top ol { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
/* 자주 만난 친구: 목에 거는 이름표 모양 */
.badge { display: grid; justify-items: center; gap: 2px; min-width: 0; height: 100%; padding: 10px 10px 16px; border: 1px solid var(--color-border); border-radius: var(--radius-md); background: linear-gradient(var(--color-pick-band) 58px, var(--color-surface) 58px); text-align: center; text-decoration: none; color: var(--color-text); font-size: 14px; }
.badge:hover { border-color: var(--color-accent); }
.badge__slot { width: 36px; height: 6px; margin-bottom: 8px; border-radius: 3px; background: var(--color-bg); box-shadow: inset 0 0 0 1px var(--color-border-strong); }
.badge__face { box-shadow: 0 0 0 4px var(--color-surface); }
.badge__name { max-width: 100%; margin-top: 8px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 18px; font-weight: 800; letter-spacing: -0.02em; }

.bar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px 16px; margin-bottom: 8px; }
.filter { display: flex; gap: 6px; margin: 0; }
.sort { display: flex; gap: 16px; }
.sort button { min-height: 44px; padding: 0; border: 0; border-radius: 0; background: none; font-size: 14px; font-weight: 600; color: var(--color-text); }
.sort button[aria-pressed='true'] { font-weight: 800; color: var(--color-accent-text); text-decoration: underline; text-decoration-thickness: 2px; text-underline-offset: 6px; }
.filter button { min-height: 40px; padding: 0 14px; border: 0; border-radius: var(--radius-sm); background: var(--color-fill); font-size: 14px; font-weight: 600; color: var(--color-text); }
.filter button[aria-pressed='true'] { background: var(--color-accent); color: var(--color-on-accent); }

.list { list-style: none; margin: 0; padding: 0; }
.list li + li { border-top: 1px solid var(--color-border); }
.row { width: 100%; display: flex; align-items: center; gap: 12px; padding: 14px 4px; border: 0; border-radius: 0; background: none; text-align: left; text-decoration: none; color: var(--color-text); }
.row:hover { background: var(--color-hover-bg); }
.row__main { flex: 1; display: grid; gap: 2px; min-width: 0; }
.row__main strong { display: inline-flex; align-items: center; gap: 4px; font-size: 16px; font-weight: 700; }
.row__groups { display: flex; flex-wrap: wrap; gap: 4px; margin-top: 2px; }
.row__groups span { padding: 2px 8px; border: 1px solid var(--color-border-strong); border-radius: 8px; font-size: 13px; font-weight: 600; color: var(--color-text); }
.row__star { color: #f5a524; fill: #f5a524; }
.row__meta { font-size: 13px; color: var(--color-text-muted); }
.row__chev { color: var(--color-text-subtle); }

.empty { display: grid; justify-items: center; gap: 10px; padding: 32px 0; text-align: center; color: var(--color-text-muted); }
.empty p { margin: 0; }
.new-group { display: flex; gap: 8px; margin-top: 16px; }
.new-group input { flex: 1; min-width: 0; }
.new-group :deep(.btn) { min-height: var(--control-height); border-radius: var(--radius-md); }

/* 설정 창 */
.sheet { display: grid; gap: 14px; }
.sheet__label { margin: 0; font-size: 14px; font-weight: 700; }
.sheet__inline { display: flex; gap: 8px; }
.sheet__inline input { flex: 1; min-width: 0; }
.sheet__inline :deep(.btn) { min-height: var(--control-height); border-radius: var(--radius-md); }
.sheet__code { padding-top: 4px; }
.sheet__toggle { border: 0; background: none; padding: 0; min-height: 32px; font-size: 14px; font-weight: 600; color: var(--color-text-muted); }
.code-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 12px 14px; border-radius: 12px; background: var(--color-fill); }
.code { font-size: 22px; letter-spacing: 0.12em; font-variant-numeric: tabular-nums; }
.sheet__sent ul { list-style: none; margin: 6px 0 0; padding: 0; display: grid; gap: 4px; }
.sheet__sent li { display: flex; align-items: center; justify-content: space-between; font-size: 14px; }
.sheet__block { display: grid; gap: 8px; }
.sheet__danger { justify-self: center; border: 0; background: none; min-height: 40px; padding: 0 8px; font-size: 14px; font-weight: 600; color: var(--color-bad); }
.sheet__danger:hover { text-decoration: underline; }
@media (max-width: 600px) { .badge__name { font-size: 15px; } .badge { font-size: 13px; padding-inline: 6px; } .group__faces > :nth-child(n + 4) { display: none; } }
.group__head { display: flex; align-items: center; }
.group__toggle { flex: 1; }
.group__chev { color: var(--color-text-subtle); transition: transform .2s; }
.group__toggle[aria-expanded='true'] .group__chev { transform: rotate(180deg); }
.group__set { flex: none; width: 40px; height: 40px; margin-left: 4px; padding: 0; border: 0; border-radius: 12px; background: none; display: grid; place-items: center; color: var(--color-text-muted); }
.group__set:hover { background: var(--color-fill); color: var(--color-text); }
.group__count { font-weight: 700; color: var(--color-accent-text); }
.group__faces { display: flex; gap: 4px; }
.people { display: grid; grid-template-columns: repeat(auto-fill, minmax(84px, 1fr)); gap: 6px; max-height: 330px; overflow-y: auto; }
.group__members { list-style: none; margin: 0 0 12px; padding: 6px; border-radius: 14px; background: var(--color-fill); display: grid; gap: 2px; }
.member { width: 100%; display: flex; align-items: center; gap: 10px; padding: 8px 10px; border: 0; border-radius: 10px; background: none; text-align: left; font-size: 15px; font-weight: 600; text-decoration: none; color: var(--color-text); }
.member:hover { background: var(--color-surface); }
.member__met { margin-left: auto; font-size: 13px; font-weight: 500; color: var(--color-text-muted); }
.group__empty { padding: 10px; font-size: 14px; color: var(--color-text-muted); }
.tip-below { margin-top: 20px; }
</style>
