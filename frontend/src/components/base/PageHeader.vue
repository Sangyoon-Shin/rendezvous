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
.page-header {
  margin-bottom: var(--space-5);
}
.page-header__eyebrow {
  margin: 0 0 var(--space-1);
  font-size: var(--font-sm);
  font-weight: 600;
  color: var(--color-accent-text);
}
.page-header__title {
  margin: 0 0 var(--space-2);
  font: 700 clamp(25px, 4.4vw, 40px)/1.25 var(--font-heading);
  letter-spacing: var(--tracking-heading);
  text-wrap: balance;
}
.page-header__lead {
  max-width: 62ch;
  color: var(--color-text-muted);
}
.page-header__lead :deep(p) {
  margin: 0 0 var(--space-2);
}
</style>
