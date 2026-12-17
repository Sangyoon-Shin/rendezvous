<script setup>
/** 화면 머리글: 작은 윗줄(eyebrow) + 제목(h1) + 설명(기본 슬롯). */
defineProps({
  title: { type: String, required: true },
  eyebrow: { type: String, default: '' },
})
</script>

<template>
  <header class="page-header">
    <p v-if="eyebrow" class="page-header__eyebrow">{{ eyebrow }}</p>
    <h1 class="page-header__title">{{ title }}</h1>
    <div v-if="$slots.default" class="page-header__lead"><slot /></div>
  </header>
</template>

<style scoped>
.page-header { margin: 4px 0 var(--space-5); }
.page-header__eyebrow { display: inline-block; margin: 0 0 10px; padding: 5px 12px; border-radius: 999px; font-size: var(--font-sm); font-weight: 700; color: var(--color-brand-text); background: rgb(139 92 246 / .1); }
.page-header__title { margin: 0 0 var(--space-2); font: 700 26px/1.35 var(--font-heading); letter-spacing: var(--tracking-heading); text-wrap: balance; }
.page-header__lead { color: var(--color-text-muted); font-size: 15px; }
.page-header__lead :deep(p) { margin: 0 0 var(--space-2); }
</style>
