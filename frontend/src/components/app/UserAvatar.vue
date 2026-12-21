<script setup>
/** 프로필 동그라미 (12-21): 사진이 있으면 사진, 없거나 못 불러오면 이름 첫 글자. */
import { ref, watch } from 'vue'

const props = defineProps({
  src: { type: String, default: null },
  name: { type: String, default: '' },
  size: { type: Number, default: 40 },
})
const failed = ref(false)
watch(() => props.src, () => { failed.value = false })
const initial = () => props.name.replace(/^데모-/, '').slice(0, 1)
</script>

<template>
  <span class="ua" :style="{ width: size + 'px', height: size + 'px', fontSize: Math.round(size * 0.4) + 'px' }">
    <img v-if="src && !failed" :src="src" alt="" @error="failed = true" />
    <span v-else aria-hidden="true">{{ initial() }}</span>
  </span>
</template>

<style scoped>
.ua { flex: none; position: relative; display: inline-grid; place-items: center; border-radius: 50%; overflow: hidden; background: var(--color-fill); color: var(--color-text); font-weight: 700; }
.ua img { width: 100%; height: 100%; object-fit: cover; }
</style>
