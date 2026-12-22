<script setup>
import { computed, ref } from 'vue'
import BaseButton from '@/components/base/BaseButton.vue'
import { searchNearbyPlaces } from '@/api/prototypeApi'
import PlaceItem from './PlaceItem.vue'

/**
 * 추천 역 근처에서 직접 찾기 (R-43). 카드의 "가볼 만한 곳"과 같은 기준점에서 반경 500m 안을 검색한다.
 * 결과는 화면에만 두고 저장하지 않는다 (명세서 17.4).
 */
const props = defineProps({
  areaId: { type: String, required: true },
  areaName: { type: String, required: true },
})
/** results: { areaId, query, places } 또는 null(지움) — 지도에 번호로 표시. showMap: 지도로 이동 */
const emit = defineEmits(['results', 'show-map'])

const SUGGESTIONS = ['카페', '술집', '디저트', '노래방', '방탈출', '보드게임']
const FIRST_SHOWN = 5
const showAll = ref(false)
const query = ref('')
/** 지금 보이는 결과의 검색어 (입력 칸을 고쳐도 제목과 다시 찾기는 이 검색어 그대로) */
const searched = ref('')
const loading = ref(false)
const result = ref(null)
const error = ref('')
const inputId = `nearby-${props.areaId}`
const shown = computed(() => {
  const list = result.value?.places || []
  return showAll.value ? list : list.slice(0, FIRST_SHOWN)
})
const hidden = computed(() => (result.value?.places.length || 0) - shown.value.length)

async function run(q, page = 1) {
  const text = (q ?? query.value).trim()
  if (!text || loading.value) return
  query.value = text
  loading.value = true
  error.value = ''
  try {
    result.value = await searchNearbyPlaces(props.areaId, text, page)
    searched.value = text
    showAll.value = false
    sendResults()
  } catch (e) {
    result.value = null
    emit('results', null)
    error.value = e?.message || '검색하지 못했어요. 잠시 후 다시 시도해 주세요.'
  } finally {
    loading.value = false
  }
}

function sendResults() {
  emit('results', { areaId: props.areaId, query: searched.value, places: result.value.places })
}

/** 다시 찾기: 다음 가게들로 바꾼다. 끝까지 봤으면 처음 가게들로 돌아간다 */
const canRetry = computed(() => Boolean(result.value?.hasMore || result.value?.page > 1))
function again() {
  run(searched.value, result.value.hasMore ? result.value.page + 1 : 1)
}

/** 다른 후보를 보고 와도 핀이 다시 보이게 결과를 한 번 더 보낸다 */
function showOnMap() {
  sendResults()
  emit('show-map')
}

function clear() {
  query.value = ''
  searched.value = ''
  result.value = null
  error.value = ''
  emit('results', null)
}
</script>

<template>
  <div class="nearby">
    <h5 class="nearby__title">{{ areaName }} 근처에서 더 찾기</h5>
    <p class="nearby__guide">아래 버튼을 누르거나 가게 종류를 입력해 주세요.</p>
    <p class="nearby__chips">
      <button v-for="s in SUGGESTIONS" :key="s" type="button" class="chip" :class="{ 'chip--on': result && searched === s }"
        :aria-pressed="String(Boolean(result) && searched === s)" :disabled="loading" @click="run(s)">
        {{ s }}
      </button>
    </p>
    <form class="nearby__form" role="search" @submit.prevent="run()">
      <label :for="inputId" class="sr-only">{{ areaName }} 근처에서 찾을 장소</label>
      <input
        :id="inputId"
        v-model="query"
        type="text"
        maxlength="30"
        autocomplete="off"
        placeholder="직접 입력 (예: 파스타)"
      />
      <BaseButton type="submit" variant="secondary" :disabled="loading || !query.trim()">
        {{ loading ? '찾는 중…' : '검색' }}
      </BaseButton>
    </form>

    <div aria-live="polite">
      <p v-if="error" class="nearby__msg nearby__msg--error">{{ error }}</p>
      <template v-else-if="result">
        <template v-if="result.status === 'OK'">
          <p class="nearby__found">{{ searched }} {{ result.places.length }}곳</p>
          <div class="nearby__actions">
            <BaseButton v-if="result.places.some((p) => p.lat != null)" variant="ghost" @click="showOnMap">지도에서 보기</BaseButton>
            <BaseButton v-if="canRetry" variant="ghost" :disabled="loading" @click="again">다시 찾기</BaseButton>
            <BaseButton variant="ghost" @click="clear">지우기</BaseButton>
          </div>
        </template>
        <p v-else-if="result.status === 'NONE'" class="nearby__msg">걸어갈 만한 거리에서 {{ searched }}을(를) 찾지 못했어요.</p>
        <p v-else class="nearby__msg">오늘은 장소 검색을 더 할 수 없어요. 내일 다시 시도해 주세요.</p>
        <ul v-if="shown.length" class="nearby__list">
          <PlaceItem v-for="(p, i) in shown" :key="p.placeId" :place="p" :number="i + 1" :area="areaName" />
        </ul>
        <BaseButton v-if="hidden > 0" variant="ghost" block @click="showAll = true">{{ hidden }}곳 더 보기</BaseButton>
      </template>
    </div>
  </div>
</template>

<style scoped>
.nearby {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);
}
.nearby__form {
  display: flex;
  gap: 6px;
  margin-top: 8px;
}
.nearby__form input {
  flex: 1;
  /* 입력칸의 기본 폭(약 20자)이 좁은 후보 카드를 밀어내 테두리를 뚫지 않게 */
  width: 0;
  min-width: 0;
}
.nearby__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 8px 0 0;
}
.chip {
  font-size: 13px;
  min-height: 32px;
  padding: 4px 10px;
  border-radius: 10px;
  cursor: pointer;
}
.chip--on {
  border-color: var(--color-accent);
  background: var(--color-pick-band);
  font-weight: 700;
}
.chip:disabled {
  cursor: default;
  opacity: 0.6;
}
.nearby__msg {
  margin: 10px 0 0;
  font-size: 13px;
  color: var(--color-text-muted);
}
.nearby__msg--error {
  color: var(--color-bad);
}
.nearby__list {
  list-style: none;
  margin: 4px 0 0;
  padding: 0;
}
.nearby__title { margin: 0; font-size: 15px; font-weight: 700; }
.nearby__guide { margin: 4px 0 0; font-size: 13px; }
.nearby__found { margin: 16px 0 0; font-size: 17px; font-weight: 800; color: var(--color-text); }
.nearby__actions { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
.nearby__actions :deep(.btn) { padding: 6px 11px; font-size: 13px; }
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
}
</style>
