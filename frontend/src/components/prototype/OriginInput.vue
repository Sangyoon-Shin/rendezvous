<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import { parseLines } from '@/utils/subwayLines'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { searchLocations } from '@/api/prototypeApi'
import { fetchPlaces } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
import BaseBadge from '@/components/base/BaseBadge.vue'

/**
 * 출발지 고르기 (명세서 3.4): 역·장소·주소를 검색하고 목록에서 골라야 값이 정해진다.
 * 역을 먼저 보여 준다 (15.2 "역·정류장 검색을 먼저 권장").
 * v-model 값: { kind, label, detail, lat, lng, stationId, nearStation } 또는 null
 */
const props = defineProps({
  modelValue: { type: Object, default: null },
  inputId: { type: String, required: true },
  // 로그인 회원의 저장 장소를 입력칸 위에 보여 줄지 (001-member US4). 내 장소 화면 자체에서는 끈다
  showSaved: { type: Boolean, default: true },
})
const emit = defineEmits(['update:modelValue'])

const KIND_LABEL = { STATION: '역', PLACE: '장소', ADDRESS: '주소', SAVED: '내 장소' }

// 내 장소 (001-member US4): 저장한 장소를 한 번에 출발지로 채운다. 좌표는 본인 브라우저에서만 쓴다
const auth = useAuthStore()
const saved = ref([])
watch(() => props.showSaved && auth.loggedIn, async (on) => {
  if (!on) {
    saved.value = []
    return
  }
  try {
    saved.value = await fetchPlaces()
  } catch {
    saved.value = []
  }
}, { immediate: true })

// 내 장소는 입력칸 안에서 고른다 (W-9.6, 상윤 12-17: 칸 위 버튼은 헷갈림). 비어 있을 때 칸을 누르거나 집 버튼을 누르면 목록이 뜬다
const savedItems = computed(() => saved.value.map((p) => ({ kind: 'SAVED', label: p.displayName, detail: p.label, lat: p.lat, lng: p.lng })))
const showingSaved = computed(() => !query.value.trim() || (props.modelValue?.kind === 'SAVED' && query.value === props.modelValue.label))
const list = computed(() => (showingSaved.value ? savedItems.value : results.value))
const SAVED_ICON = { 집: 'home', 회사: 'building', 학교: 'school' }
function openSaved() {
  active.value = 0
  open.value = !open.value || !showingSaved.value
  if (props.modelValue?.kind !== 'SAVED') {
    query.value = ''
  }
  inputEl.value?.focus()
}
const inputEl = ref(null)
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
  if (!open.value || !list.value.length) return
  if (e.key === 'ArrowDown') {
    active.value = (active.value + 1) % list.value.length
    e.preventDefault()
  } else if (e.key === 'ArrowUp') {
    active.value = (active.value - 1 + list.value.length) % list.value.length
    e.preventDefault()
  } else if (e.key === 'Enter') {
    choose(list.value[active.value])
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
      ref="inputEl"
      :class="{ 'has-saved': saved.length }"
      type="text"
      autocomplete="off"
      :placeholder="saved.length ? '역 · 장소 · 주소, 또는 내 장소 고르기' : '역, 장소, 주소 (예: 홍대입구, 부평, 판교역)'"
      role="combobox"
      :aria-expanded="open && list.length > 0"
      :aria-controls="inputId + '-list'"
      :value="query"
      :data-chosen="modelValue ? 'yes' : 'no'"
      @input="onInput"
      @keydown="onKey"
      @focus="open = true"
      @blur="onBlur"
    />
    <button v-if="saved.length" type="button" class="origin__home" :aria-label="'내 장소에서 고르기 (' + saved.length + '곳)'"
      :aria-pressed="modelValue?.kind === 'SAVED'" @mousedown.prevent @click="openSaved">
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z" /></svg>
    </button>
    <ul v-if="open && list.length" :id="inputId + '-list'" class="origin__list" role="listbox">
      <li v-if="showingSaved" class="origin__head" role="presentation">내 장소</li>
      <li
        v-for="(r, i) in list"
        :key="r.kind + r.label + r.detail"
        role="option"
        :aria-selected="i === active"
        :class="{ active: i === active }"
        @mousedown.prevent="choose(r)"
      >
        <span v-if="r.kind === 'SAVED'" class="saved-icon" aria-hidden="true"><RdvIcon :name="SAVED_ICON[r.detail] ?? 'pin'" :size="18" /></span>
        <BaseBadge v-else-if="r.kind !== 'STATION'" class="kind" :tone="r.kind === 'STATION' ? 'accent' : 'neutral'">{{ KIND_LABEL[r.kind] }}</BaseBadge>
        <span class="text">
          <span v-if="r.kind === 'SAVED'" class="label"><strong>{{ r.detail }}</strong></span>
          <span class="label" :class="{ detail: r.kind === 'SAVED' }">{{ r.label }}</span>
          <span v-if="r.detail && r.kind !== 'SAVED' && r.kind !== 'STATION'" class="detail">{{ r.detail }}</span>
        </span>
        <!-- 역이면 노선 배지 (공식 노선색) -->
        <span v-if="r.kind === 'STATION' && r.detail" class="lines" :aria-label="r.detail">
          <span v-for="l in parseLines(r.detail)" :key="l.name" class="line" :class="{ 'line--round': l.round }"
            :style="{ background: l.color }">{{ l.short }}</span>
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
.origin__home {
  position: absolute;
  right: 6px;
  top: 6px;
  width: 36px;
  height: 36px;
  min-height: 0;
  padding: 0;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: var(--color-text-muted);
  box-shadow: none;
}
.origin__home:hover, .origin__home[aria-pressed='true'] { color: var(--color-brand-text); background: var(--color-surface); }
input.has-saved { padding-right: 46px; }
.origin__head { font-size: 12px; font-weight: 700; color: var(--color-text-muted); padding: 6px 10px 2px; cursor: default; }
.origin__head:hover { background: none !important; }
.saved-icon { flex: none; width: 28px; height: 28px; border-radius: 8px; display: grid; place-items: center; background: var(--color-fill); font-size: 15px; }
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
.lines { margin-left: auto; display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 4px; }
.line { display: inline-grid; place-items: center; min-width: 26px; height: 26px; padding: 0 9px; border-radius: 13px; color: #fff; font-size: 12px; font-weight: 800; white-space: nowrap; }
.line--round { width: 26px; padding: 0; }
</style>
