<script setup>
/** 화면 머리글: 작은 윗줄(eyebrow) + 제목(h1). */
defineProps({
  title: { type: String, required: true },
  eyebrow: { type: String, default: '' },
})
</script>

<template>
  <header class="page-header">
    <p v-if="eyebrow" class="page-header__eyebrow">{{ eyebrow }}</p>
    <h1 class="page-header__title">{{ title }}</h1>
  </header>
</template>

<style scoped>
.page-header { margin: 4px 0 var(--space-5); }
.page-header__eyebrow { display: inline-block; margin: 0 0 4px; font-size: var(--font-sm); font-weight: 700; color: var(--color-accent-text); }
.page-header__title { margin: 0 0 var(--space-2); font: 800 var(--font-title)/1.3 var(--font-heading); letter-spacing: var(--tracking-heading); text-wrap: balance; }
</style>
