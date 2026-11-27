<script setup>
import { onBeforeUnmount, ref, watch } from 'vue'
import { searchLocations } from '@/api/prototypeApi'
import BaseBadge from '@/components/base/BaseBadge.vue'

/**
 * 출발지 고르기 (명세서 3.4): 역·장소·주소를 검색하고 목록에서 골라야 값이 정해진다.
 * 역을 먼저 보여 준다 (15.2 "역·정류장 검색을 먼저 권장").
 * v-model 값: { kind, label, detail, lat, lng, stationId, nearStation } 또는 null
 */
const props = defineProps({
  modelValue: { type: Object, default: null },
  inputId: { type: String, required: true },
})
const emit = defineEmits(['update:modelValue'])

const KIND_LABEL = { STATION: '역', PLACE: '장소', ADDRESS: '주소' }
const query = ref(props.modelValue?.label ?? '')
const results = ref([])
const open = ref(false)
const active = ref(0)
const state = ref('idle') // idle | loading | done | error
let timer = null
let seq = 0

// 입력 중에 고른 값을 지우는 것(우리가 보낸 null)과 부모가 양식을 비우는 것(밖에서 온 null)을 구분한다.
// 부모가 비우면 검색어도 지운다 — 주최자가 참여자를 연달아 추가할 때 앞사람 출발지가 남지 않게 (D-56)
let clearedByTyping = false

watch(
  () => props.modelValue,
  (v, old) => {
    if (v && !open.value) query.value = v.label
    if (!v && old && !clearedByTyping) {
      query.value = ''
      results.value = []
      open.value = false
      state.value = 'idle'
    }
    clearedByTyping = false
  },
)

function onInput(e) {
  query.value = e.target.value
  open.value = true
  active.value = 0
  if (props.modelValue && query.value !== props.modelValue.label) {
    clearedByTyping = true
    emit('update:modelValue', null)
  }
  clearTimeout(timer)
  const q = query.value.trim()
  if (!q) {
    results.value = []
    state.value = 'idle'
    return
  }
  timer = setTimeout(() => run(q), 250)
}

async function run(q) {
  const mine = ++seq
  state.value = 'loading'
  try {
    const found = await searchLocations(q)
    if (mine !== seq) return
    results.value = found
    state.value = 'done'
  } catch {
    if (mine !== seq) return
    results.value = []
    state.value = 'error'
  }
}

function choose(r) {
  emit('update:modelValue', { ...r })
  query.value = r.label
  open.value = false
}

function onKey(e) {
  if (!open.value || !results.value.length) return
  if (e.key === 'ArrowDown') {
    active.value = (active.value + 1) % results.value.length
    e.preventDefault()
  } else if (e.key === 'ArrowUp') {
    active.value = (active.value - 1 + results.value.length) % results.value.length
    e.preventDefault()
  } else if (e.key === 'Enter') {
    choose(results.value[active.value])
    e.preventDefault()
  } else if (e.key === 'Escape') {
    open.value = false
  }
}

function onBlur() {
  setTimeout(() => (open.value = false), 120)
}

onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <div class="origin">
    <input
      :id="inputId"
      type="text"
      autocomplete="off"
      placeholder="역, 장소, 주소 (예: 홍대입구, 부평, 판교역)"
      role="combobox"
      :aria-expanded="open && results.length > 0"
      :aria-controls="inputId + '-list'"
      :value="query"
      :data-chosen="modelValue ? 'yes' : 'no'"
      @input="onInput"
      @keydown="onKey"
      @focus="open = true"
      @blur="onBlur"
    />
    <ul v-if="open && results.length" :id="inputId + '-list'" class="origin__list" role="listbox">
      <li
        v-for="(r, i) in results"
        :key="r.kind + r.label + r.detail"
        role="option"
        :aria-selected="i === active"
        :class="{ active: i === active }"
        @mousedown.prevent="choose(r)"
      >
        <BaseBadge class="kind" :tone="r.kind === 'STATION' ? 'accent' : 'neutral'">{{ KIND_LABEL[r.kind] }}</BaseBadge>
        <span class="text">
          <span class="label">{{ r.label }}</span>
          <span v-if="r.detail" class="detail">{{ r.detail }}</span>
        </span>
      </li>
    </ul>
    <p v-else-if="open && query.trim() && !modelValue" class="origin__note">
      {{ state === 'loading' ? '찾는 중…' : state === 'error' ? '검색하지 못했어요. 잠시 후 다시 시도해 주세요.'
        : state === 'done' ? '수도권(서울·경기·인천) 안에서 찾지 못했어요.' : '' }}
    </p>
  </div>
</template>

<style scoped>
.origin {
  position: relative;
}
input {
  width: 100%;
}
input[data-chosen='yes'] {
  border-color: var(--color-accent);
}
.origin__list {
  position: absolute;
  z-index: 10;
  left: 0;
  right: 0;
  top: calc(100% + 4px);
  margin: 0;
  padding: 4px;
  list-style: none;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-pop);
  max-height: 320px;
  overflow-y: auto;
}
.origin__list li {
  display: flex;
  gap: 10px;
  align-items: flex-start;
  padding: 8px 10px;
  border-radius: 6px;
  cursor: pointer;
}
.origin__list li.active,
.origin__list li:hover {
  background: var(--color-neutral-bg);
}
.kind {
  flex: none;
  margin-top: 2px;
}
.text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.detail {
  font-size: 12px;
  color: var(--color-text-muted);
}
.origin__note {
  position: absolute;
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
