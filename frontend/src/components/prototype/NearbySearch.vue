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
  from: { type: String, default: '역에서' },
})
/** results: { areaId, query, places } 또는 null(지움) — 지도에 번호로 표시. showMap: 지도로 이동 */
const emit = defineEmits(['results', 'show-map'])

const SUGGESTIONS = ['카페', '술집', '디저트', '노래방', '방탈출', '보드게임']
const FIRST_SHOWN = 5
const showAll = ref(false)
const query = ref('')
const loading = ref(false)
const result = ref(null)
const error = ref('')
const inputId = `nearby-${props.areaId}`
const shown = computed(() => {
  const list = result.value?.places || []
  return showAll.value ? list : list.slice(0, FIRST_SHOWN)
})
const hidden = computed(() => (result.value?.places.length || 0) - shown.value.length)

async function run(q) {
  const text = (q ?? query.value).trim()
  if (!text || loading.value) return
  query.value = text
  loading.value = true
  error.value = ''
  showAll.value = false
  try {
    result.value = await searchNearbyPlaces(props.areaId, text)
    emit('results', { areaId: props.areaId, query: text, places: result.value.places })
  } catch (e) {
    result.value = null
    emit('results', null)
    error.value = e?.message || '검색하지 못했어요. 잠시 후 다시 시도해 주세요.'
  } finally {
    loading.value = false
  }
}

function clear() {
  query.value = ''
  result.value = null
  error.value = ''
  emit('results', null)
}
</script>

<template>
  <div class="nearby">
    <form class="nearby__form" role="search" @submit.prevent="run()">
      <label :for="inputId" class="sr-only">{{ areaName }} 근처에서 찾을 장소</label>
      <input
        :id="inputId"
        v-model="query"
        type="text"
        maxlength="30"
        autocomplete="off"
        :placeholder="`${areaName} 근처에서 찾기 (예: 노래방)`"
      />
      <BaseButton type="submit" variant="secondary" :disabled="loading || !query.trim()">
        {{ loading ? '찾는 중…' : '검색' }}
      </BaseButton>
    </form>
    <p class="nearby__chips">
      <button v-for="s in SUGGESTIONS" :key="s" type="button" class="chip" :disabled="loading" @click="run(s)">
        {{ s }}
      </button>
    </p>

    <div aria-live="polite">
      <p v-if="error" class="nearby__msg nearby__msg--error">{{ error }}</p>
      <template v-else-if="result">
        <p class="nearby__msg">
          <template v-if="result.status === 'OK'">
            “{{ query }}” 반경 {{ result.radiusMeters }}m 안 {{ result.places.length }}곳
            <button v-if="result.places.some((p) => p.lat != null)" type="button" class="link" @click="emit('show-map')">지도에서 보기</button>
            <button type="button" class="link" @click="clear">지우기</button>
          </template>
          <template v-else-if="result.status === 'NONE'">“{{ query }}” — 반경 {{ result.radiusMeters }}m 안에서 찾지 못했어요.</template>
          <template v-else>오늘은 장소 검색을 더 할 수 없어요. 내일 다시 시도해 주세요.</template>
        </p>
        <ul v-if="shown.length" class="nearby__list">
          <PlaceItem v-for="(p, i) in shown" :key="p.placeId" :place="p" :from="from" :number="i + 1" />
        </ul>
        <button v-if="hidden > 0" type="button" class="link more" @click="showAll = true">{{ hidden }}곳 더 보기</button>
      </template>
    </div>
  </div>
</template>

<style scoped>
.nearby {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--color-border);
}
.nearby__form {
  display: flex;
  gap: 6px;
}
.nearby__form input {
  flex: 1;
}
.nearby__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 8px 0 0;
}
.chip {
  font-size: 13px;
  padding: 3px 10px;
  border-radius: 999px;
  cursor: pointer;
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
.link {
  margin-left: 6px;
  padding: 0;
  border: 0;
  background: none;
  color: var(--color-accent);
  font-size: 13px;
  cursor: pointer;
}
.more {
  margin: 4px 0 0;
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
}
</style>
