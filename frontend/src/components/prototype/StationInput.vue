<script setup>
import { computed, ref, watch } from 'vue'

/**
 * 출발역 고르기: 이름을 치면 목록이 줄어들고, 목록에서 골라야 값이 정해진다.
 * 같은 이름의 역(노선만 다름)은 노선으로 구분해 보여 준다.
 */
const props = defineProps({
  modelValue: { type: String, default: '' },
  stations: { type: Array, required: true },
  inputId: { type: String, required: true },
})
const emit = defineEmits(['update:modelValue'])

const selected = computed(() => props.stations.find((s) => s.id === props.modelValue) || null)
const query = ref(selected.value?.name ?? '')
const open = ref(false)
const active = ref(0)

watch(selected, (s) => {
  if (s && !open.value) query.value = s.name
})

const normalized = (v) => v.replace(/\s/g, '').toLowerCase()
const matches = computed(() => {
  const q = normalized(query.value)
  if (!q) return []
  const starts = []
  const contains = []
  for (const s of props.stations) {
    const n = normalized(s.name)
    if (n.startsWith(q)) starts.push(s)
    else if (n.includes(q)) contains.push(s)
  }
  return [...starts, ...contains].slice(0, 8)
})

function onInput(e) {
  query.value = e.target.value
  open.value = true
  active.value = 0
  if (selected.value && query.value !== selected.value.name) emit('update:modelValue', '')
}

function choose(s) {
  emit('update:modelValue', s.id)
  query.value = s.name
  open.value = false
}

function onKey(e) {
  if (!open.value || !matches.value.length) return
  if (e.key === 'ArrowDown') {
    active.value = (active.value + 1) % matches.value.length
    e.preventDefault()
  } else if (e.key === 'ArrowUp') {
    active.value = (active.value - 1 + matches.value.length) % matches.value.length
    e.preventDefault()
  } else if (e.key === 'Enter') {
    choose(matches.value[active.value])
    e.preventDefault()
  } else if (e.key === 'Escape') {
    open.value = false
  }
}

function onBlur() {
  // 목록 클릭이 먼저 처리되도록 잠깐 기다린다
  setTimeout(() => {
    open.value = false
    if (!selected.value && matches.value.length === 1 && normalized(matches.value[0].name) === normalized(query.value)) {
      choose(matches.value[0])
    }
  }, 120)
}
</script>

<template>
  <div class="station">
    <input
      :id="inputId"
      type="text"
      autocomplete="off"
      placeholder="역 이름 (예: 홍대입구)"
      role="combobox"
      :aria-expanded="open && matches.length > 0"
      :aria-controls="inputId + '-list'"
      :value="query"
      :data-chosen="selected ? 'yes' : 'no'"
      @input="onInput"
      @keydown="onKey"
      @focus="open = true"
      @blur="onBlur"
    />
    <ul v-if="open && matches.length" :id="inputId + '-list'" class="station__list" role="listbox">
      <li
        v-for="(s, i) in matches"
        :key="s.id"
        role="option"
        :aria-selected="i === active"
        :class="{ active: i === active }"
        @mousedown.prevent="choose(s)"
      >
        <span>{{ s.name }}</span>
        <span class="lines">{{ s.lines.join(' · ') }}</span>
      </li>
    </ul>
    <p v-else-if="open && query && !selected" class="station__none">서울 지하철역 중에서 골라 주세요.</p>
  </div>
</template>

<style scoped>
.station {
  position: relative;
}
input {
  width: 100%;
}
input[data-chosen='yes'] {
  border-color: var(--color-accent);
}
.station__list {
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
  border-radius: 10px;
  box-shadow: 0 8px 24px rgb(0 0 0 / 0.12);
  max-height: 280px;
  overflow-y: auto;
}
.station__list li {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 10px;
  border-radius: 6px;
  cursor: pointer;
}
.station__list li.active,
.station__list li:hover {
  background: var(--color-neutral-bg);
}
.lines {
  font-size: 12px;
  color: var(--color-text-muted);
  text-align: right;
}
.station__none {
  position: absolute;
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--color-text-muted);
}
</style>
