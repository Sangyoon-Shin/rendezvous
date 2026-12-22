<script setup>
import { useId } from 'vue'

/**
 * 붓으로 티켓에 글씨를 쓰는 랑이 (12-22 상윤). 붓끝은 그림의 (14, 140).
 * 표정은 data-mood 둘을 겹쳐 두고 장면(stampScene)이 바꾼다: work(붓끝을 보며 집중) → proud(다 쓰고 활짝).
 */
defineProps({ busy: { type: Boolean, default: false } })
const id = useId()
const BODY = 'M60 6C89 6 108 27 108 54c0 30-27 50-42 70-3 4-9 4-12 0C39 104 12 84 12 54 12 27 31 6 60 6Z'
</script>

<template>
  <svg class="writer-rangi" :class="{ 'writer-rangi--busy': busy }" viewBox="0 0 190 158" aria-hidden="true">
    <defs>
      <linearGradient :id="id + 'b'" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#ffc0dd" /><stop offset=".55" stop-color="#dcc2ff" /><stop offset="1" stop-color="#b79cff" /></linearGradient>
      <radialGradient :id="id + 's'" cx=".32" cy=".24" r=".5"><stop stop-color="#fff" stop-opacity=".55" /><stop offset="1" stop-color="#fff" stop-opacity="0" /></radialGradient>
    </defs>
    <g class="figure">
      <g transform="translate(54 24)">
        <path :d="BODY" :fill="`url(#${id}b)`" stroke="#a98af0" stroke-opacity=".5" stroke-width="2" />
        <path :d="BODY" :fill="`url(#${id}s)`" />
        <ellipse cx="38" cy="24" rx="9" ry="5" transform="rotate(-30 38 24)" fill="#fff" opacity=".5" />
        <ellipse cx="21" cy="78" rx="4.5" ry="3" fill="#ff7fb4" opacity=".75" /><ellipse cx="79" cy="78" rx="6.5" ry="3.6" fill="#ff7fb4" opacity=".75" />
        <!-- 얼굴: 붓끝(왼쪽 아래)을 향해 돌아가 있다 -->
        <g stroke="#2b1640" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" fill="none">
          <g data-mood="work">
            <g class="gaze">
              <g fill="#2b1640" stroke="none"><ellipse cx="29" cy="61" rx="4.4" ry="6" /><ellipse cx="62" cy="61" rx="5" ry="6.4" /></g>
              <g fill="#fff" stroke="none"><circle cx="27.4" cy="63.4" r="1.8" /><circle cx="60" cy="63.4" r="2" /></g>
            </g>
            <path d="M37 76q7 7 15-1" />
          </g>
          <g data-mood="proud">
            <path d="M23 60q6-8 12 0M56 60q6-8 12 0" /><path d="M35 71h22q-2 13-11 13T35 71Z" fill="#2b1640" stroke-width="2" />
          </g>
        </g>
      </g>
      <ellipse cx="160" cy="110" rx="7.5" ry="11.5" transform="rotate(-28 160 110)" fill="#c7adff" stroke="#fff" stroke-width="2" />
    </g>
    <!-- 붓과 팔은 붓끝이 글씨에서 떨어지지 않게 몸과 따로 둔다 -->
    <g transform="translate(14 140) rotate(49)">
      <rect x="-3.5" y="-72" width="7" height="48" rx="3.5" fill="#5b21b6" stroke="#fff" stroke-width="1.5" />
      <path d="M0 0C-10-9-9-18-5-26H5C9-18 10-9 0 0Z" fill="#fff" stroke="#a98af0" stroke-width="1.5" stroke-linejoin="round" />
      <rect x="-6" y="-33" width="12" height="9" rx="2" fill="#ffc83d" />
    </g>
    <ellipse cx="58" cy="102" rx="8" ry="12" transform="rotate(62 58 102)" fill="#ffc9e1" stroke="#fff" stroke-width="2" />
  </svg>
</template>

<style scoped>
.writer-rangi { display: block; width: 100%; overflow: visible; }
.figure { transform-origin: 114px 150px; }
[data-mood="proud"] { opacity: 0; }
/* 쓰는 동안: 차분하게 몸을 기울이고 눈은 붓을 좇는다 */
.writer-rangi--busy .figure { animation: lean .5s ease-in-out infinite alternate; }
.writer-rangi--busy .gaze { animation: gaze .5s ease-in-out infinite alternate; }
@keyframes lean { from { transform: rotate(-5deg); } to { transform: rotate(1deg) scale(.99, 1.02); } }
@keyframes gaze { from { transform: translate(-3px, 1px); } to { transform: translate(1px, 0); } }
</style>
