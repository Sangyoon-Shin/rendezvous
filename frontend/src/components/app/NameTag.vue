<script setup>
/** 사람 한 명을 가리키는 작은 이름표: 얼굴 + 이름 (12-22 상윤, 이름을 쉼표로 늘어놓지 않기). */
import UserAvatar from './UserAvatar.vue'

defineProps({
  name: { type: String, required: true },
  src: { type: String, default: null },
})
</script>

<template>
  <span class="tag"><UserAvatar :src="src" :name="name" :size="26" /><span class="tag__name">{{ name }}</span></span>
</template>

<style scoped>
.tag { display: inline-flex; align-items: center; gap: 6px; max-width: 100%; padding: 4px 10px 4px 5px; border: 1px solid var(--color-border-strong); border-radius: 10px; background: var(--color-surface); font-size: 14px; font-weight: 700; color: var(--color-text); }
.tag__name { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
