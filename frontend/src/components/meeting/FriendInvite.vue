<script setup>
/**
 * 방장의 친구 초대 (W-4 US4, specs/002-friends). 로그인한 방장에게만 보인다.
 * 그룹 칩은 목록을 거르기만 하고 아무도 고르지 않는다 — 실수로 그룹 전체를 초대하지 않도록 (상윤 12-17).
 * 그룹 전체는 "모두 고르기"로 고른 뒤, 고른 얼굴을 보고 초대 버튼을 눌러야 나간다 (12-22: 드롭다운 · 체크상자 대신 한 목록으로).
 */
import { computed, onMounted, ref } from 'vue'
import { fetchFriends, inviteFriends } from '@/api/friendApi'
import { friendAvatarUrl } from '@/api/memberApi'
import RdvIcon from '@/components/app/RdvIcon.vue'
import UserAvatar from '@/components/app/UserAvatar.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'

const props = defineProps({
  shareToken: { type: String, required: true },
  hostToken: { type: String, default: null },
})

const data = ref(null)
const filter = ref('ALL')
const picked = ref([])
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

const groups = computed(() => (data.value?.groups ?? []).filter((g) => g.count))
const shown = computed(() => (filter.value === 'ALL' ? data.value.friends : data.value.friends.filter((f) => f.groups.includes(filter.value))))
const allPicked = computed(() => shown.value.length > 0 && shown.value.every((f) => picked.value.includes(f.code)))

function toggle(code) {
  picked.value = picked.value.includes(code) ? picked.value.filter((c) => c !== code) : [...picked.value, code]
}
/** 지금 보이는 친구를 모두 고르거나 모두 뺀다 (다른 그룹에서 고른 사람은 그대로) */
function toggleAll() {
  const codes = shown.value.map((f) => f.code)
  picked.value = allPicked.value ? picked.value.filter((c) => !codes.includes(c)) : [...new Set([...picked.value, ...codes])]
}

async function send() {
  busy.value = true
  error.value = null
  done.value = ''
  try {
    const r = await inviteFriends(props.shareToken, picked.value, props.hostToken)
    done.value = `${r.invited}명을 초대했어요. 친구의 내 모임에 "초대받음"으로 보여요.`
    picked.value = []
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div v-if="data && data.friends.length" class="invite">
    <div class="head">
      <h4>내 친구 초대</h4>
      <BaseButton variant="link" @click="toggleAll">{{ allPicked ? '모두 빼기' : '모두 고르기' }}</BaseButton>
    </div>
    <div v-if="groups.length" class="tabs" role="group" aria-label="그룹으로 거르기">
      <button type="button" :aria-pressed="String(filter === 'ALL')" @click="filter = 'ALL'">전체</button>
      <button v-for="g in groups" :key="g.id" type="button" :aria-pressed="String(filter === g.id)" @click="filter = g.id">{{ g.name }}</button>
    </div>
    <div class="people">
      <button v-for="f in shown" :key="f.code" type="button" class="person" :aria-pressed="String(picked.includes(f.code))" @click="toggle(f.code)">
        <span class="person__face">
          <UserAvatar :src="friendAvatarUrl(f.code)" :name="f.nickname" :size="52" />
          <span v-if="picked.includes(f.code)" class="person__check"><RdvIcon name="check" :size="12" :stroke="3.2" /></span>
        </span>
        <span class="person__name">{{ f.nickname }}</span>
      </button>
    </div>
    <BaseButton v-if="picked.length" variant="primary" block :disabled="busy" @click="send">
      {{ busy ? '초대하는 중…' : `${picked.length}명 초대하기` }}
    </BaseButton>
    <BaseAlert v-if="error" tone="error" :title="error.message" />
    <BaseAlert v-if="done" tone="info" :title="done" />
  </div>
</template>

<style scoped>
.invite { display: grid; gap: 14px; min-width: 0; margin-top: var(--space-3); padding-top: var(--space-4); border-top: 1px solid var(--color-border); }
.head { display: flex; align-items: center; justify-content: space-between; }
h4 { margin: 0; font-size: 15px; font-weight: 700; }
.head :deep(.btn) { margin-right: -12px; }

/* 그룹: 거르기만 하는 탭이라 버튼처럼 칠하지 않고 밑줄로 */
.tabs { display: flex; gap: 20px; overflow-x: auto; border-bottom: 1px solid var(--color-border); scrollbar-width: none; }
.tabs button { flex: none; min-height: 40px; padding: 0; border: 0; border-bottom: 2px solid transparent; border-radius: 0; background: none; font: inherit; font-size: 14px; font-weight: 600; color: var(--color-text-muted); cursor: pointer; }
.tabs button[aria-pressed='true'] { border-color: var(--color-primary); color: var(--color-text); }

.people { display: grid; grid-template-columns: repeat(auto-fill, minmax(84px, 1fr)); gap: 6px; max-height: 330px; overflow-y: auto; }
.person { display: grid; justify-items: center; gap: 6px; min-width: 0; padding: 10px 4px; border: 0; border-radius: var(--radius-sm); background: none; font: inherit; color: var(--color-text); cursor: pointer; }
.person:hover { background: var(--color-hover-bg); }
.person[aria-pressed='true'] { background: var(--color-fill); }
.person:focus-visible, .tabs button:focus-visible { outline: 2px solid var(--color-primary); outline-offset: -2px; }
.person__face { position: relative; display: grid; }
.person__check { position: absolute; right: -3px; bottom: -3px; width: 22px; height: 22px; display: grid; place-items: center; border: 2px solid var(--color-surface); border-radius: 50%; background: var(--color-primary); color: var(--color-on-primary); }
.person__name { max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; font-weight: 600; }
</style>
