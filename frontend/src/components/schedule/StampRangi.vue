<script setup>
import { useId } from 'vue'

/** 흰 도장을 안은 랑이 (12-22 상윤). 표정은 data-face 넷을 겹쳐 두고 하나만 보인다. 찍고 나면 잠깐 윙크하며 메롱 하고, 그 뒤로는 온화하게 웃으며 가끔 눈을 깜빡이고 옆을 본다. */
defineProps({ idle: { type: Boolean, default: false } })
const id = useId()
const BODY = 'M60 6C89 6 108 27 108 54c0 30-27 50-42 70-3 4-9 4-12 0C39 104 12 84 12 54 12 27 31 6 60 6Z'
</script>

<template>
  <svg class="rangi" :class="{ 'rangi--idle': idle }" viewBox="0 0 150 190" aria-hidden="true">
    <defs>
      <linearGradient :id="id + 'b'" x1="0" y1="0" x2="1" y2="1"><stop stop-color="#ffc0dd" /><stop offset=".55" stop-color="#dcc2ff" /><stop offset="1" stop-color="#b79cff" /></linearGradient>
      <radialGradient :id="id + 's'" cx=".32" cy=".24" r=".5"><stop stop-color="#fff" stop-opacity=".55" /><stop offset="1" stop-color="#fff" stop-opacity="0" /></radialGradient>
      <linearGradient :id="id + 'w'"><stop stop-color="#fff" /><stop offset=".45" stop-color="#efe8fc" /><stop offset="1" stop-color="#bba8e6" /></linearGradient>
    </defs>
    <g class="rangi__all">
      <g transform="translate(15 -4)">
        <path :d="BODY" :fill="`url(#${id}b)`" stroke="#a98af0" stroke-opacity=".5" stroke-width="2" />
        <path :d="BODY" :fill="`url(#${id}s)`" />
        <ellipse cx="38" cy="26" rx="9" ry="5" transform="rotate(-30 38 26)" fill="#fff" opacity=".5" />
        <g stroke="#2b1640" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" fill="none">
          <g data-face="open">
            <g class="eyes">
            <g fill="#2b1640" stroke="none"><ellipse cx="44" cy="52" rx="5" ry="6.5" /><ellipse cx="76" cy="52" rx="5" ry="6.5" /></g>
            <g fill="#fff" stroke="none"><circle cx="46" cy="49.5" r="1.8" /><circle cx="78" cy="49.5" r="1.8" /></g>
            </g>
            <path d="M50 67q10 9 20 0" />
          </g>
          <g data-face="hit"><path d="M39 46l10 6-10 6M81 46l-10 6 10 6" /><path d="M53 69q3.5-5 7 0t7 0" /></g>
          <g data-face="joy"><path d="M38 53q6-8 12 0M70 53q6-8 12 0" /><path d="M49 64h22q-2 13-11 13t-11-13Z" fill="#2b1640" stroke-width="2" /></g>
          <g data-face="wink">
            <path d="M36 53q7-9 14 0" /><path d="M82 45l-12 7 12 7" /><path d="M46 65q14 8 28 0" />
            <path d="M54 68.5v7a7 7 0 0 0 14 0v-7Z" fill="#ff5f9e" stroke-width="3" /><path d="M61 71v5" stroke="#c9246a" stroke-width="2" />
          </g>
        </g>
        <ellipse cx="33" cy="63" rx="6" ry="3.6" fill="#ff7fb4" opacity=".75" /><ellipse cx="87" cy="63" rx="6" ry="3.6" fill="#ff7fb4" opacity=".75" />
      </g>
      <!-- 도장 -->
      <g stroke="#a98af0" stroke-width="1.5" :fill="`url(#${id}w)`">
        <path d="M66 126h18q0 18 12 26H54q12-8 12-26Z" /><ellipse cx="75" cy="117" rx="21" ry="17" />
        <rect x="24" y="176" width="102" height="10" rx="3" fill="#fff" /><rect x="20" y="150" width="110" height="26" rx="8" />
      </g>
      <g stroke="#fff" stroke-width="2">
        <ellipse cx="53" cy="108" rx="7.5" ry="12" transform="rotate(-52 53 108)" fill="#ffc9e1" /><ellipse cx="97" cy="108" rx="7.5" ry="12" transform="rotate(52 97 108)" fill="#c7adff" />
      </g>
    </g>
  </svg>
</template>

<style scoped>
.rangi { display: block; width: 100%; overflow: visible; }
.rangi__all { transform-origin: 75px 184px; }
[data-face] { opacity: 0; }
[data-face="open"] { opacity: 1; }
.eyes { transform-origin: 60px 52px; }
.rangi--idle .rangi__all { animation: tilt 2.6s ease-in-out, sway 5s 2.6s ease-in-out infinite; }
.rangi--idle [data-face="open"] { animation: late 2.6s; }
.rangi--idle [data-face="wink"] { animation: tease 2.6s; }
.rangi--idle .eyes { animation: eyes 5s 2.6s infinite; }
@keyframes tilt { 0%, 100% { transform: rotate(0); } 20%, 80% { transform: rotate(-9deg); } }
@keyframes sway { 0%, 100% { transform: rotate(0); } 50% { transform: rotate(-3deg); } }
@keyframes late { 0%, 99.9% { opacity: 0; } 100% { opacity: 1; } }
@keyframes tease { 0%, 99.9% { opacity: 1; } 100% { opacity: 0; } }
@keyframes eyes { 0%, 28%, 33%, 55%, 85%, 100% { transform: none; } 30.5% { transform: scaleY(.1); } 60%, 80% { transform: translate(-4px, 1px); } }
@media (prefers-reduced-motion: reduce) { .rangi--idle * { animation: none !important; } }
</style>
