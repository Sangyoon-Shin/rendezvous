<script setup>
import { computed } from 'vue'
import ChoiceCards from '@/components/base/ChoiceCards.vue'
import { groupPurposes } from '@/config/purposes'

/**
 * 모임 목적 고르기 (D-41). 묶음별 카드 라디오를 같은 name 으로 그려 하나의 선택으로 동작한다.
 * purposes: 서버 목적 목록 [{ code, label }]
 */
const props = defineProps({
  modelValue: { type: String, default: null },
  purposes: { type: Array, required: true },
  name: { type: String, default: 'purpose' },
})
const emit = defineEmits(['update:modelValue'])

const groups = computed(() => groupPurposes(props.purposes))
const value = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})
</script>

<template>
  <div class="purpose-picker">
    <div v-for="g in groups" :key="g.key" class="purpose-group">
      <p class="purpose-group__title small">{{ g.title }}</p>
      <ChoiceCards v-model="value" :name="name" :options="g.options" />
    </div>
  </div>
</template>

<style scoped>
.purpose-picker {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}
.purpose-group__title {
  margin: 0 0 var(--space-1);
  color: var(--color-text-muted);
  font-weight: 600;
}
</style>
