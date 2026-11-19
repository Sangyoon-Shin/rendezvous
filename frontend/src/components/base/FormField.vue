<script setup>
/**
 * 라벨 + 입력 칸 묶음. 입력 요소는 기본 슬롯에 넣고, 그 요소의 id 를 for 로 준다.
 * - hint: 아래 작은 설명
 */
defineProps({
  label: { type: String, required: true },
  for: { type: String, required: true },
  hint: { type: String, default: '' },
})
</script>

<template>
  <div class="field">
    <label class="field__label" :for="$props.for">{{ label }}</label>
    <slot />
    <p v-if="hint" class="field__hint">{{ hint }}</p>
  </div>
</template>

<style scoped>
.field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 0;
}
.field__label {
  font-size: var(--font-xs);
  color: var(--color-text-muted);
}
.field__hint {
  margin: 0;
  font-size: var(--font-xs);
  color: var(--color-text-muted);
}
</style>
