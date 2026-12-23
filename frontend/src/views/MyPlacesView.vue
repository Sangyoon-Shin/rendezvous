<script setup>
import RdvMascot from '@/components/app/RdvMascot.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed, ref, watch } from 'vue'
import { addPlace, deletePlace, fetchPlaces, updatePlace } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
import FirstTip from '@/components/app/FirstTip.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import OriginInput from '@/components/prototype/OriginInput.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'

/**
 * 내 장소 (001-member US4): 집 · 회사처럼 자주 출발하는 곳을 저장해 두고 출발지 입력에서 바로 고른다.
 * 저장한 장소는 나에게만 보이고, 모임에서는 다른 사람에게 "○○역 근처"로만 보인다.
 */
const auth = useAuthStore()
const places = ref([])
const error = ref(null)
const busy = ref(false)
const LABELS = ['집', '회사', '학교']
const ICON = { 집: 'home', 회사: 'building', 학교: 'school' }
const form = ref(emptyForm())
const editingId = ref(null)

function emptyForm() {
  return { label: '집', customLabel: '', origin: null }
}

const labelValue = computed(() => (form.value.label === '직접 입력' ? form.value.customLabel.trim() : form.value.label))

async function load() {
  places.value = await fetchPlaces()
}

watch(() => auth.loggedIn, (loggedIn) => {
  if (loggedIn) load().catch((e) => (error.value = e))
}, { immediate: true })

async function act(fn) {
  busy.value = true
  error.value = null
  try {
    await fn()
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}

const save = () =>
  act(async () => {
    if (!labelValue.value) throw new Error('이름을 적어 주세요.')
    if (!form.value.origin) throw new Error('장소를 검색해서 골라 주세요.')
    const body = { label: labelValue.value, displayName: form.value.origin.label, lat: form.value.origin.lat, lng: form.value.origin.lng }
    if (editingId.value) await updatePlace(editingId.value, body)
    else await addPlace(body)
    cancel()
    await load()
  })

function edit(p) {
  editingId.value = p.id
  const preset = LABELS.includes(p.label)
  form.value = {
    label: preset ? p.label : '직접 입력',
    customLabel: preset ? '' : p.label,
    origin: { kind: 'PLACE', label: p.displayName, detail: '', lat: p.lat, lng: p.lng },
  }
}

function cancel() {
  editingId.value = null
  form.value = emptyForm()
}

const remove = (p) =>
  act(async () => {
    if (!confirm(`"${p.label}"을 지울까요?`)) return
    await deletePlace(p.id)
    if (editingId.value === p.id) cancel()
    await load()
  })
</script>

<template>
  <h1 class="title">내 장소</h1>

  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me/places" />
  <template v-else-if="auth.loggedIn">
    <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />

    <FirstTip tip="my-places" holding="map" class="tip-gap">집이나 회사를 저장해 두면 모임에 참여할 때 출발지를 한 번에 골라요.</FirstTip>

    <ul v-if="places.length" class="places">
      <li v-for="p in places" :key="p.id" class="place" :class="{ editing: editingId === p.id }">
        <span class="icon" aria-hidden="true"><RdvIcon :name="ICON[p.label] ?? 'pin'" :size="22" /></span>
        <span class="text"><strong>{{ p.label }}</strong><span>{{ p.displayName }}</span></span>
        <button type="button" class="pill" :disabled="busy" @click="edit(p)">수정</button>
        <button type="button" class="pill pill--danger" :disabled="busy" :aria-label="`${p.label} 지우기`" @click="remove(p)">삭제</button>
      </li>
    </ul>
    <div v-else class="empty"><RdvMascot mood="idle" holding="map" :size="72" /><p>저장한 장소가 없어요</p></div>

    <form class="add" @submit.prevent="save">
      <h2>{{ editingId ? '장소 수정' : '장소 추가' }}</h2>
      <div class="labels" role="group" aria-label="이름">
        <button v-for="l in [...LABELS, '직접 입력']" :key="l" type="button" class="chip" :aria-pressed="String(form.label === l)" @click="form.label = l">
          <RdvIcon :name="ICON[l] ?? 'pencil'" :size="16" /> {{ l }}
        </button>
      </div>
      <label v-if="form.label === '직접 입력'" class="sr-only" for="place-custom">이름 적기</label>
      <input v-if="form.label === '직접 입력'" id="place-custom" v-model="form.customLabel" type="text" maxlength="20" placeholder="장소 이름을 입력하세요" />
      <label class="sr-only" for="place-origin">장소</label>
      <OriginInput v-model="form.origin" input-id="place-origin" :show-saved="false" placeholder="장소를 입력하세요" />
      <div class="actions">
        <BaseButton v-if="editingId" @click="cancel">취소</BaseButton>
        <BaseButton type="submit" variant="primary" :disabled="busy" class="grow">{{ editingId ? '저장' : '추가하기' }}</BaseButton>
      </div>
    </form>
  </template>
</template>

<style scoped>
.title { margin: 4px 0 20px; font-size: var(--font-title); font-weight: 800; line-height: 1.3; }
.gap { margin-bottom: 12px; }
.places { list-style: none; margin: 0; padding: 0; display: grid; gap: 10px; }
.place { display: flex; align-items: center; gap: 12px; padding: 14px 16px; border-radius: var(--radius-lg); background: var(--color-surface); border: 1px solid var(--color-border); }
.place.editing { border-color: var(--color-accent); }
.icon { flex: none; width: 48px; height: 48px; border-radius: 14px; display: grid; place-items: center; font-size: 22px; background: rgb(139 92 246 / .1); }
.text { flex: 1; min-width: 0; display: grid; }
.text strong { font-size: 16px; }
.text span { font-size: 13px; color: var(--color-text-muted); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pill { flex: none; border: 0; background: var(--color-fill); box-shadow: none; min-height: 40px; padding: 0 14px; border-radius: var(--radius-sm); font-size: 14px; font-weight: 600; }
.pill--danger { background: none; color: var(--color-bad); }
.pill--danger:hover { background: var(--color-bad-bg); }
.empty { text-align: center; padding: 36px 16px; border: 1px solid var(--color-border); border-radius: var(--radius-lg); background: var(--color-surface); }
.empty span { font-size: 32px; }
.empty p { margin: 6px 0 0; font-weight: 600; color: var(--color-text-muted); }
.add { margin-top: 16px; padding: 20px; border: 1px solid var(--color-border); border-radius: var(--radius-lg); background: var(--color-surface); display: grid; gap: 12px; }
.add h2 { margin: 0; font-size: 18px; font-weight: 800; }
.labels { display: flex; flex-wrap: wrap; gap: 6px; }
.chip { display: inline-flex; align-items: center; gap: 6px; border: 0; background: var(--color-fill); box-shadow: none; min-height: 40px; padding: 0 14px; border-radius: var(--radius-sm); font-size: 14px; font-weight: 600; }
.chip[aria-pressed='true'] { background: var(--color-accent); color: var(--color-on-accent); }
.actions { display: flex; gap: 8px; }
.grow { flex: 1; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
.tip-gap { margin: 10px 0 14px; }
</style>
