<script setup>
/**
 * 방장의 친구 초대 (W-4 US4, specs/002-friends). 그룹을 누르면 그 그룹 친구가 한 번에 골라지고,
 * 초대한 친구의 내 모임에 "초대받음"으로 보인다. 로그인한 방장에게만 보인다.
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

const groupCodes = (id) => data.value.friends.filter((f) => f.groups.includes(id)).map((f) => f.code)
const groupPicked = (id) => groupCodes(id).length > 0 && groupCodes(id).every((c) => picked.value.includes(c))
function toggleGroup(id) {
  const codes = groupCodes(id)
  picked.value = groupPicked(id) ? picked.value.filter((c) => !codes.includes(c)) : [...new Set([...picked.value, ...codes])]
}
const count = computed(() => picked.value.length)

async function invite() {
  busy.value = true
  error.value = null
  try {
    const r = await inviteFriends(props.shareToken, picked.value, props.hostToken)
    done.value = `친구 ${r.invited}명을 초대했어요. 친구의 내 모임에 보여요.`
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
    <h4>친구 초대</h4>
    <div v-if="data.groups.length" class="chips">
      <BaseButton v-for="g in data.groups" :key="g.id" variant="ghost" :pressed="groupPicked(g.id)" :disabled="!g.count" @click="toggleGroup(g.id)">{{ g.name }} {{ g.count }}</BaseButton>
    </div>
    <div class="people">
      <label v-for="f in data.friends" :key="f.code" class="check"><input v-model="picked" type="checkbox" :value="f.code" /> {{ f.nickname }}</label>
    </div>
    <BaseAlert v-if="error" tone="error" :title="error.message" />
    <BaseAlert v-if="done" tone="info" :title="done" />
    <BaseButton variant="primary" :disabled="busy || !count" @click="invite">{{ count ? `${count}명 초대하기` : '친구를 골라 주세요' }}</BaseButton>
  </div>
</template>

<style scoped>
.invite { display: grid; gap: var(--space-2); margin-top: var(--space-4); padding-top: var(--space-3); border-top: 1px solid var(--color-border); }
h4 { margin: 0; font-size: 14px; }
.chips, .people { display: flex; flex-wrap: wrap; gap: var(--space-2); }
.check { display: inline-flex; align-items: center; gap: 4px; }
</style>
