<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import { computed, ref, watch } from 'vue'
import {
  acceptFriend, addGroup, deleteGroup, dropFriendRequest, fetchFriends, renameGroup, requestFriend, setFavorite, setFriendGroups, unfriend,
} from '@/api/friendApi'
import { useAuthStore } from '@/stores/auth'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'

/**
 * 친구 (W-4, specs/002-friends): 친구 코드로 요청 · 수락. 친구 목록 · 즐겨찾기 · 그룹을 따로 관리하고,
 * "자주 만난 친구" 순위(올해 함께 확정된 모임 수, 같은 모임 참여자끼리 서로 +1)는 재미로 위에 따로 보여 준다. 친구에게는 닉네임과 코드만 보이고, 그룹 · 순위는 나만 본다.
 */
const auth = useAuthStore()
const data = ref(null)
const error = ref(null)
const info = ref('')
const busy = ref(false)
const codeInput = ref('')
const newGroup = ref('')
const group = ref('ALL')
const editing = ref(null) // 그룹을 고치는 친구 코드
const picked = ref([])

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
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}

// 목록은 즐겨찾기 먼저, 그다음 이름 순. 순위는 위 "자주 만난 친구"에서 따로
const friends = computed(() => {
  const all = [...(data.value?.friends ?? [])].sort((a, b) => (b.favorite - a.favorite) || a.nickname.localeCompare(b.nickname, 'ko'))
  if (group.value === 'ALL') return all
  if (group.value === 'FAV') return all.filter((f) => f.favorite)
  return all.filter((f) => f.groups.includes(group.value))
})
const top3 = computed(() => (data.value?.friends ?? []).filter((f) => f.met > 0).slice(0, 3))
const favCount = computed(() => (data.value?.friends ?? []).filter((f) => f.favorite).length)
const toggleFavorite = (f) => act(() => setFavorite(f.code, !f.favorite))
const groupName = (id) => data.value?.groups.find((g) => g.id === id)?.name ?? ''

async function send() {
  let msg = ''
  await act(async () => {
    const r = await requestFriend(codeInput.value.trim())
    codeInput.value = ''
    msg = r.status === 'FRIENDS' ? `${r.person.nickname}님과 친구가 됐어요` : `${r.person.nickname}님에게 요청을 보냈어요`
  })
  if (!error.value) info.value = msg
}
const copyCode = async () => {
  try {
    await navigator.clipboard.writeText(data.value.code)
    info.value = '내 친구 코드를 복사했어요'
  } catch {
    info.value = `내 친구 코드: ${data.value.code}`
  }
}
function startEdit(f) {
  editing.value = f.code
  picked.value = [...f.groups]
}
const saveGroups = (f) => act(async () => { await setFriendGroups(f.code, picked.value); editing.value = null }, `${f.nickname}님의 그룹을 저장했어요`)
const makeGroup = (name) => act(async () => { await addGroup(name); newGroup.value = '' }, `"${name}" 그룹을 만들었어요`)
const rename = (g) => {
  const name = prompt('새 그룹 이름 (12자까지)', g.name)
  if (name && name.trim() !== g.name) act(() => renameGroup(g.id, name.trim()), '이름을 바꿨어요')
}
const removeGroup = (g) => { if (confirm(`"${g.name}" 그룹을 지울까요? 친구는 그대로예요.`)) act(() => deleteGroup(g.id), '그룹을 지웠어요').then(() => { if (group.value === g.id) group.value = 'ALL' }) }
const remove = (f) => { if (confirm(`${f.nickname}님과 친구를 끊을까요?`)) act(() => unfriend(f.code), '친구를 끊었어요') }
</script>

<template>
  <PageHeader eyebrow="친구" title="친구 · 그룹">
    <p>카카오로 로그인한 사람끼리만 친구가 돼요. 친구에게는 닉네임만 보이고, 출발지 · 내 장소는 보이지 않아요. 그룹과 순위는 나만 봐요.</p>
  </PageHeader>

  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me/friends" />
  <template v-else-if="auth.loggedIn && data">
    <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />
    <BaseAlert v-if="info" tone="info" :title="info" class="gap" />

    <BasePanel title="친구 추가" class="gap">
      <!-- 12-21 상윤: 내 코드는 바로 보이지 않고 눌러서 연다 -->
      <details class="my-code">
        <summary><RdvIcon name="user-plus" :size="18" />내 친구 코드 보기<RdvIcon class="my-code__chev" name="chevron-down" :size="18" /></summary>
        <div class="code-row">
          <strong class="code">{{ data.code }}</strong>
          <BaseButton variant="ghost" @click="copyCode"><RdvIcon name="copy" :size="15" /> 복사</BaseButton>
        </div>
      </details>
      <form class="add" @submit.prevent="send">
        <label class="sr-only" for="friend-code">친구 코드</label>
        <input id="friend-code" v-model="codeInput" type="text" maxlength="9" placeholder="친구 코드 8자" autocomplete="off" />
        <BaseButton type="submit" variant="primary" :disabled="busy || codeInput.trim().length < 8">요청 보내기</BaseButton>
      </form>
      <div v-if="data.received.length" class="requests">
        <h4>받은 요청 {{ data.received.length }}</h4>
        <ul>
          <li v-for="p in data.received" :key="p.code">
            <strong>{{ p.nickname }}</strong>
            <span class="actions">
              <BaseButton variant="ghost" :disabled="busy" @click="act(() => dropFriendRequest(p.code), '거절했어요')">거절</BaseButton>
              <BaseButton variant="primary" :disabled="busy" @click="act(() => acceptFriend(p.code), `${p.nickname}님과 친구가 됐어요`)">수락</BaseButton>
            </span>
          </li>
        </ul>
      </div>
      <div v-if="data.sent.length" class="requests">
        <h4>보낸 요청 {{ data.sent.length }}</h4>
        <ul>
          <li v-for="p in data.sent" :key="p.code">
            <span>{{ p.nickname }} <span class="muted small">수락 기다리는 중</span></span>
            <BaseButton variant="link" :disabled="busy" @click="act(() => dropFriendRequest(p.code), '요청을 취소했어요')">취소</BaseButton>
          </li>
        </ul>
      </div>
    </BasePanel>

    <BasePanel v-if="top3.length" title="올해 자주 만난 친구" class="gap">
      <ol class="podium">
        <li v-for="(f, n) in top3" :key="f.code" :class="'p' + (n + 1)">
          <span class="rank">{{ n + 1 }}위</span>
          <span class="initial" aria-hidden="true">{{ f.nickname.replace(/^데모-/, '').slice(0, 1) }}</span>
          <strong>{{ f.nickname }}</strong>
          <span class="muted small">{{ f.met }}번 만남</span>
          <!-- 1위 대비 만난 횟수 -->
          <span class="bar" aria-hidden="true"><i :style="{ width: Math.max(8, (f.met / (top3[0].met || 1)) * 100) + '%' }"></i></span>
        </li>
      </ol>
    </BasePanel>

    <BasePanel :title="`친구 ${data.friends.length}명`" class="gap">
      <div class="chips" role="group" aria-label="보기">
        <BaseButton variant="ghost" :pressed="group === 'ALL'" @click="group = 'ALL'">전체 {{ data.friends.length }}</BaseButton>
        <BaseButton variant="ghost" :pressed="group === 'FAV'" @click="group = 'FAV'"><RdvIcon name="star" :size="15" /> 즐겨찾기 {{ favCount }}</BaseButton>
        <BaseButton v-for="g in data.groups" :key="g.id" variant="ghost" :pressed="group === g.id" @click="group = g.id">{{ g.name }} {{ g.count }}</BaseButton>
      </div>
      <ol v-if="friends.length" class="friends">
        <li v-for="f in friends" :key="f.code">
          <button type="button" class="star" :class="{ on: f.favorite }" :aria-pressed="String(f.favorite)"
                  :aria-label="f.favorite ? `${f.nickname} 즐겨찾기 끄기` : `${f.nickname} 즐겨찾기`" :disabled="busy" @click="toggleFavorite(f)">
            <svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8L12 16.9l-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z" /></svg>
          </button>
          <div class="who">
            <strong>{{ f.nickname }}</strong>
            <span class="tags"><BaseBadge v-for="id in f.groups" :key="id">{{ groupName(id) }}</BaseBadge></span>
          </div>
          <span class="met">{{ f.met }}번 만남</span>
          <span class="actions">
            <BaseButton variant="link" :disabled="busy" @click="startEdit(f)">그룹</BaseButton>
            <BaseButton variant="danger" :disabled="busy" @click="remove(f)">끊기</BaseButton>
          </span>
          <div v-if="editing === f.code" class="edit">
            <label v-for="g in data.groups" :key="g.id" class="check"><input v-model="picked" type="checkbox" :value="g.id" /> {{ g.name }}</label>
            <span v-if="!data.groups.length" class="muted small">아래에서 그룹을 먼저 만들어 주세요.</span>
            <BaseButton variant="primary" :disabled="busy" @click="saveGroups(f)">저장</BaseButton>
            <BaseButton variant="ghost" @click="editing = null">닫기</BaseButton>
          </div>
        </li>
      </ol>
      <div v-else class="friends-empty">
        <RdvMascot v-if="group === 'ALL'" mood="wave" :size="64" />
        <p class="muted">{{ group === 'ALL' ? '아직 친구가 없어요. 위에서 친구 코드로 요청해 보세요.' : group === 'FAV' ? '별을 눌러 즐겨찾기를 추가해 보세요.' : '이 그룹에 넣은 친구가 없어요.' }}</p>
      </div>
    </BasePanel>

    <BasePanel title="그룹 관리">
      <ul v-if="data.groups.length" class="groups">
        <li v-for="g in data.groups" :key="g.id">
          <strong>{{ g.name }}</strong><span class="muted small">{{ g.count }}명</span>
          <span class="actions">
            <BaseButton variant="link" :disabled="busy" @click="rename(g)">이름 바꾸기</BaseButton>
            <BaseButton variant="danger" :disabled="busy" @click="removeGroup(g)">지우기</BaseButton>
          </span>
        </li>
      </ul>
      <form class="add" @submit.prevent="makeGroup(newGroup.trim())">
        <label class="sr-only" for="group-name">새 그룹 이름</label>
        <input id="group-name" v-model="newGroup" type="text" maxlength="12" placeholder="예: 동네친구, 대학친구, 직장, SSAFY (12자까지)" />
        <BaseButton type="submit" variant="primary" :disabled="busy || !newGroup.trim()"><RdvIcon name="plus" :size="16" :stroke="2.4" /> 만들기</BaseButton>
      </form>
    </BasePanel>
  </template>
</template>

<style scoped>
.friends-empty { display: grid; justify-items: center; gap: 8px; padding: 12px 0; text-align: center; }
.friends-empty p { margin: 0; }
.gap { margin-bottom: var(--space-4); }
.muted { color: var(--color-text-muted); }
.small { font-size: var(--font-sm); }
.my-code { border-radius: var(--radius-md); background: var(--color-fill); }
.my-code summary { list-style: none; display: flex; align-items: center; gap: 8px; padding: 14px 16px; font-weight: 600; cursor: pointer; }
.my-code summary::-webkit-details-marker { display: none; }
.my-code__chev { margin-left: auto; color: var(--color-text-muted); transition: transform .2s; }
.my-code[open] .my-code__chev { transform: rotate(180deg); }
.code-row { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); padding: 0 16px 14px; }
.code { font-size: 22px; letter-spacing: 0.12em; font-variant-numeric: tabular-nums; }
.add { display: flex; gap: var(--space-2); margin-top: var(--space-3); }
.add input { flex: 1; min-width: 0; }
.add :deep(.btn) { min-height: var(--control-height); border-radius: var(--radius-md); }
.requests { margin-top: var(--space-4); }
.requests h4 { margin: 0 0 var(--space-2); font-size: 14px; }
.requests ul, .groups { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--space-2); }
.requests li, .groups li { display: flex; align-items: center; gap: var(--space-2); flex-wrap: wrap; }
.groups li { padding: 10px 6px 10px 14px; border-radius: 16px; background: var(--color-fill); }
.groups li .actions { margin-left: auto; display: flex; gap: 2px; }
.actions { margin-left: auto; display: inline-flex; gap: var(--space-2); }
.chips { display: flex; flex-wrap: wrap; gap: var(--space-2); align-items: center; margin-bottom: var(--space-3); }
.friends { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--space-1); }
.friends li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--space-3); padding: var(--space-2) 0; border-bottom: 1px solid var(--color-border); }
.star { border: 0; background: none; box-shadow: none; padding: 4px; width: 32px; height: 32px; display: grid; place-items: center; border-radius: 50%; }
.star svg { fill: none; stroke: var(--color-text-subtle); stroke-width: 1.8; stroke-linejoin: round; transition: transform .2s, fill .2s, stroke .2s; }
.star.on svg { fill: #ffc93d; stroke: #f5a700; transform: scale(1.08); }
.star:active svg { transform: scale(.85); }
.podium { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(3, 1fr); gap: var(--space-2); }
/* 12-21 상윤: 메달 대신 순위 글자 + 이니셜 원 + 1위 대비 막대 */
.podium li { position: relative; display: grid; justify-items: center; gap: 4px; padding: 18px 12px 14px; border-radius: var(--radius-md); background: var(--color-fill); text-align: center; }
.podium li.p1 { background: var(--color-surface); box-shadow: inset 0 0 0 2px var(--color-primary); }
.rank { position: absolute; top: 10px; left: 12px; font-size: 13px; font-weight: 800; color: var(--color-text-muted); }
.p1 .rank { color: var(--color-primary); }
.initial { width: 44px; height: 44px; border-radius: 50%; display: grid; place-items: center; margin-bottom: 4px; font-size: 18px; font-weight: 800; color: var(--color-primary); background: var(--color-pick-band); }
.p1 .initial { background: var(--color-primary); color: #fff; }
.bar { width: 100%; height: 6px; margin-top: 6px; border-radius: 3px; background: var(--color-border); overflow: hidden; }
.bar i { display: block; height: 100%; border-radius: inherit; background: var(--color-primary); }
.who { display: grid; gap: 2px; min-width: 0; }
.tags { display: flex; gap: 4px; flex-wrap: wrap; }
.met { font-variant-numeric: tabular-nums; color: var(--color-text-muted); }
.met strong { color: var(--color-text); font-size: 17px; }
.edit { flex-basis: 100%; display: flex; flex-wrap: wrap; gap: var(--space-2); align-items: center; padding: var(--space-2) 0 var(--space-2) 36px; }
.check { display: inline-flex; gap: 4px; align-items: center; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
</style>
