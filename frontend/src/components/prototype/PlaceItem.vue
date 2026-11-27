<script setup>
import { computed } from 'vue'
import { directionsUrl, placePageUrl, telHref } from './placeLinks'

/** 가게 한 곳 (R-43): 이름 · 분류 · 도보, 주소 · 전화, 카카오맵(리뷰·영업시간) · 길찾기 링크. */
const props = defineProps({
  place: { type: Object, required: true },
  /** "역에서" | "상권 중심에서" */
  from: { type: String, default: '역에서' },
  /** 지도 표시 번호 (없으면 표시 안 함) */
  number: { type: Number, default: null },
})

const page = computed(() => placePageUrl(props.place))
const directions = computed(() => directionsUrl(props.place))
const tel = computed(() => telHref(props.place.phone))
</script>

<template>
  <li class="place">
    <div class="place__head">
      <strong class="place__name"><span v-if="number" class="place__num" aria-hidden="true">{{ number }}</span>{{ place.name }}</strong>
      <span class="meta">
        {{ place.category }}<template v-if="place.detailCategory"> · {{ place.detailCategory }}</template> · {{ from }} 도보 {{ place.walkEstimated === false ? '' : '약 ' }}{{ place.walkMinutes }}분
      </span>
    </div>
    <p v-if="place.address || place.phone" class="place__info">
      <span v-if="place.address">{{ place.address }}</span>
      <a v-if="tel" :href="tel" class="place__tel">{{ place.phone }}</a>
    </p>
    <p v-if="page || directions" class="place__links">
      <a v-if="page" :href="page" target="_blank" rel="noopener noreferrer">리뷰·영업시간 보기</a>
      <a v-if="directions" :href="directions" target="_blank" rel="noopener noreferrer">길찾기</a>
    </p>
  </li>
</template>

<style scoped>
.place {
  padding: 8px 0;
  border-top: 1px solid var(--color-border);
}
.place:first-child {
  border-top: 0;
}
.place__head {
  display: flex;
  flex-wrap: wrap;
  column-gap: 8px;
  align-items: baseline;
}
.place__name {
  font-weight: 600;
}
.place__num {
  display: inline-grid;
  place-items: center;
  min-width: 18px;
  height: 18px;
  margin-right: 6px;
  padding: 0 4px;
  border-radius: 9px;
  background: var(--color-place, #d9480f);
  color: #fff;
  font-size: 11px;
  font-weight: 700;
  vertical-align: 1px;
}
.meta,
.place__info {
  font-size: 13px;
  color: var(--color-text-muted);
}
.place__info {
  margin: 2px 0 0;
  display: flex;
  flex-wrap: wrap;
  column-gap: 10px;
}
.place__links {
  margin: 4px 0 0;
  display: flex;
  gap: 14px;
  font-size: 13px;
}
.place__links a,
.place__tel {
  color: var(--color-accent);
  text-decoration: none;
}
.place__links a:hover,
.place__tel:hover {
  text-decoration: underline;
}
</style>
