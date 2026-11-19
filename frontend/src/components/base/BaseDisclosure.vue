<script setup>
/** 접었다 펴는 부가 정보 (상세 보기, 제외 사유 등). summary 는 작은 회색 글씨. */
defineProps({
  summary: { type: String, required: true },
})
</script>

<template>
  <details class="disclosure">
    <summary class="disclosure__summary">{{ summary }}</summary>
    <div class="disclosure__body"><slot /></div>
  </details>
</template>

<style scoped>
.disclosure__summary {
  cursor: pointer;
  font-size: var(--font-sm);
  color: var(--color-text-muted);
}
.disclosure__summary:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 2px;
  border-radius: 4px;
}
.disclosure__body {
  margin-top: var(--space-2);
  font-size: var(--font-sm);
}
</style>
