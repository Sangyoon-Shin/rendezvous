<script setup>
import { computed, ref, watch } from 'vue'
import { addPlace, deletePlace, fetchPlaces, updatePlace } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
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
  <PageHeader eyebrow="내 장소" title="자주 출발하는 곳">
    <p>저장한 장소는 나에게만 보여요. 모임 출발지로 쓰면 다른 사람에게는 "○○역 근처"로만 보여요.</p>
  </PageHeader>

  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me/places" />
  <template v-else-if="auth.loggedIn">
    <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />

    <BasePanel :title="`저장한 장소 ${places.length}개`" class="gap">
      <ul v-if="places.length" class="places">
        <li v-for="p in places" :key="p.id">
          <strong>{{ p.label }}</strong>
          <span class="muted">{{ p.displayName }}</span>
          <span class="actions">
            <BaseButton variant="link" :disabled="busy" @click="edit(p)">고치기</BaseButton>
            <BaseButton variant="link" :disabled="busy" @click="remove(p)">지우기</BaseButton>
          </span>
        </li>
      </ul>
      <p v-else class="muted">아직 저장한 장소가 없어요.</p>
    </BasePanel>

    <BasePanel as="form" :title="editingId ? '장소 고치기' : '장소 추가'" @submit.prevent="save">
      <div class="form-grid">
        <FormField label="이름" for="place-label">
          <select id="place-label" v-model="form.label">
            <option v-for="l in LABELS" :key="l" :value="l">{{ l }}</option>
            <option value="직접 입력">직접 입력</option>
          </select>
        </FormField>
        <FormField v-if="form.label === '직접 입력'" label="이름 적기" for="place-custom">
          <input id="place-custom" v-model="form.customLabel" type="text" maxlength="20" placeholder="예: 헬스장" />
        </FormField>
        <FormField class="wide" label="장소" for="place-origin">
          <OriginInput v-model="form.origin" input-id="place-origin" :show-saved="false" />
        </FormField>
      </div>
      <div class="row">
        <BaseButton type="submit" variant="primary" :disabled="busy">{{ editingId ? '저장' : '추가하기' }}</BaseButton>
        <BaseButton v-if="editingId" variant="ghost" @click="cancel">취소</BaseButton>
      </div>
    </BasePanel>
  </template>
</template>

<style scoped>
.gap {
  margin-bottom: var(--space-4);
}
.places {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: var(--space-2);
}
.places li {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: var(--space-2);
}
.actions {
  margin-left: auto;
  display: inline-flex;
  gap: var(--space-2);
}
.muted {
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}
.form-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: var(--space-3);
}
.wide {
  grid-column: 1 / -1;
}
.row {
  display: flex;
  gap: var(--space-2);
  margin-top: var(--space-3);
}
</style>
