<script setup>
import BaseButton from './BaseButton.vue'

/**
 * 하나만 고르는 토글 버튼 묶음 (aria-pressed). 결과 1/2 전환, 지도에서 볼 후보 고르기 등.
 * options: [{ value, label }]
 */
defineProps({
  modelValue: { type: [String, Number, null], default: null },
  options: { type: Array, required: true },
  label: { type: String, required: true },
})
const emit = defineEmits(['update:modelValue'])
</script>

<template>
  <div class="toggle-group" role="group" :aria-label="label">
    <BaseButton
      v-for="o in options"
      :key="String(o.value)"
      variant="ghost"
      :pressed="modelValue === o.value"
      @click="emit('update:modelValue', o.value)"
    >
      {{ o.label }}
    </BaseButton>
  </div>
</template>

<style scoped>
.toggle-group {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}
</style>
