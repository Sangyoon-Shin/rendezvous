<script setup>
/**
 * 방장의 친구 초대 (W-4 US4, specs/002-friends). 로그인한 방장에게만 보인다.
 * 실수로 그룹 전체를 초대하지 않도록 두 길을 나눈다 (상윤 12-17):
 *  - 친구 골라서 초대: 그룹 칩은 목록을 거르기만 하고 아무도 고르지 않는다. 고른 사람만 초대.
 *  - 그룹 통째로 초대: 따로 된 버튼 → 명단을 보여 주고 한 번 더 확인한 뒤 초대.
 */
import { computed, onMounted, ref } from 'vue'
import { fetchFriends, inviteFriends } from '@/api/friendApi'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'

const props = defineProps({
  shareToken: { type: String, required: true },
  hostToken: { type: String, default: null },
})

const data = ref(null)
const filter = ref('ALL')
const picked = ref([])
const groupId = ref('')
const confirming = ref(false)
const busy = ref(false)
const error = ref(null)
const done = ref('')

onMounted(async () => {
  try {
    data.value = await fetchFriends()
  } catch (e) {
    if (e.status !== 401) error.value = e
  }
})

const shown = computed(() => (filter.value === 'ALL' ? data.value.friends : data.value.friends.filter((f) => f.groups.includes(filter.value))))
const groupMembers = computed(() => (groupId.value === '' ? [] : data.value.friends.filter((f) => f.groups.includes(Number(groupId.value)))))
const groupName = computed(() => data.value?.groups.find((g) => g.id === Number(groupId.value))?.name ?? '')

async function send(codes, what) {
  busy.value = true
  error.value = null
  done.value = ''
  try {
    const r = await inviteFriends(props.shareToken, codes, props.hostToken)
    done.value = `${what} ${r.invited}명을 초대했어요. 친구의 내 모임에 "초대받음"으로 보여요.`
    picked.value = []
    confirming.value = false
    groupId.value = ''
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div v-if="data && data.friends.length" class="invite">
    <h4>친구 골라서 초대</h4>
    <div v-if="data.groups.length" class="chips" role="group" aria-label="목록 거르기">
      <BaseButton variant="ghost" :pressed="filter === 'ALL'" @click="filter = 'ALL'">전체</BaseButton>
      <BaseButton v-for="g in data.groups" :key="g.id" variant="ghost" :pressed="filter === g.id" @click="filter = g.id">{{ g.name }}</BaseButton>
    </div>
    <p class="muted small">그룹을 눌러도 목록만 걸러져요. 초대할 사람을 하나씩 골라 주세요.</p>
    <div class="people">
      <label v-for="f in shown" :key="f.code" class="check"><input v-model="picked" type="checkbox" :value="f.code" /> {{ f.nickname }}</label>
    </div>
    <BaseButton variant="primary" :disabled="busy || !picked.length" @click="send(picked, '고른 친구')">
      {{ picked.length ? `고른 ${picked.length}명 초대하기` : '초대할 친구를 골라 주세요' }}
    </BaseButton>

    <template v-if="data.groups.length">
      <h4 class="sep">그룹 통째로 초대</h4>
      <div class="row">
        <label class="sr-only" for="invite-group">초대할 그룹</label>
        <select id="invite-group" v-model="groupId" @change="confirming = false">
          <option value="">그룹 고르기</option>
          <option v-for="g in data.groups" :key="g.id" :value="String(g.id)" :disabled="!g.count">{{ g.name }} ({{ g.count }}명)</option>
        </select>
        <BaseButton :disabled="busy || !groupMembers.length" @click="confirming = true">그룹 전체 초대…</BaseButton>
      </div>
      <div v-if="confirming" class="confirm" role="alertdialog" aria-labelledby="invite-confirm-title">
        <p id="invite-confirm-title"><strong>"{{ groupName }}" {{ groupMembers.length }}명을 모두 초대할까요?</strong></p>
        <p class="muted small">{{ groupMembers.map((f) => f.nickname).join(', ') }}</p>
        <div class="row">
          <BaseButton variant="ghost" @click="confirming = false">취소</BaseButton>
          <BaseButton variant="primary" :disabled="busy" @click="send(groupMembers.map((f) => f.code), `${groupName}`)">{{ groupMembers.length }}명 모두 초대</BaseButton>
        </div>
      </div>
    </template>

    <BaseAlert v-if="error" tone="error" :title="error.message" />
    <BaseAlert v-if="done" tone="info" :title="done" />
  </div>
</template>

<style scoped>
.invite { display: grid; gap: var(--space-2); margin-top: var(--space-4); padding-top: var(--space-3); border-top: 1px solid var(--color-border); }
h4 { margin: 0; font-size: 14px; }
.sep { margin-top: var(--space-3); }
.chips, .people, .row { display: flex; flex-wrap: wrap; gap: var(--space-2); align-items: center; }
.check { display: inline-flex; align-items: center; gap: 4px; }
.muted { color: var(--color-text-muted); }
.small { font-size: var(--font-sm); margin: 0; }
.confirm { padding: var(--space-3); border: 1px solid var(--color-border); border-radius: var(--radius-md); display: grid; gap: var(--space-2); }
.confirm p { margin: 0; }
select { font: inherit; padding: var(--space-2) var(--space-3); border: 1px solid var(--color-border); border-radius: var(--radius-md); background: var(--color-surface); color: inherit; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
</style>
