<script setup>
import { computed, useId } from 'vue'
import FormField from '@/components/base/FormField.vue'
import { groupPurposes, OTHER_PURPOSE } from '@/config/purposes'

/**
 * 모임 목적 고르기 (D-58). 12-19 개편(상윤): 묶음 제목 · 부가 설명 없이 목적 이름만 알약 라디오로 한 줄에 흘린다.
 * purposes: 서버 목적 목록 [{ code, label }]
 */
const props = defineProps({
  modelValue: { type: String, default: null },
  purposes: { type: Array, required: true },
  name: { type: String, default: 'purpose' },
  currentCustom: { type: Object, default: null },
})
const emit = defineEmits(['update:modelValue'])
const customText = defineModel('customText', { type: String, required: true })
const inputId = useId()
const options = computed(() => [
  ...groupPurposes(props.purposes).flatMap((g) => g.options.map(({ value, label }) => ({ value, label }))),
  { value: OTHER_PURPOSE, label: '기타' },
])
const value = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})
</script>

<template>
  <div class="purpose-picker">
    <div class="pills" role="radiogroup" aria-label="모임 목적">
      <label v-for="o in options" :key="o.value" class="pill" :data-on="value === o.value">
        <input v-model="value" type="radio" :name="name" :value="o.value" class="visually-hidden" />
        <slot name="icon" :code="o.value" />{{ o.label }}
      </label>
    </div>
    <FormField v-if="value === OTHER_PURPOSE" class="custom-purpose" label="모임 목적 직접 입력" :for="inputId">
      <input :id="inputId" v-model="customText" type="text" maxlength="40" autocomplete="off"
        :required="!currentCustom" :pattern="currentCustom ? undefined : '.*\\S.*'"
        placeholder="예: 한강 산책, 회식, 조용한 와인바" />
    </FormField>
  </div>
</template>

<style scoped>
.purpose-picker {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}
.pills { display: flex; flex-wrap: wrap; gap: 8px; }
.pill { display: inline-flex; align-items: center; min-height: 44px; padding: 0 18px; border-radius: var(--radius-sm); background: var(--color-fill);
  border: 2px solid transparent; font-size: 15px; font-weight: 600; cursor: pointer; transition: background-color .15s, border-color .15s, transform .12s; }
.pill:hover { background: var(--color-border); }
.pill:active { transform: scale(.97); }
.pill[data-on='true'] { background: var(--color-pick-band); border-color: var(--color-accent); color: var(--color-accent-text); font-weight: 700; }
.pill:has(input:focus-visible) { outline: 2px solid var(--color-accent); outline-offset: 2px; }
.custom-purpose {
  max-width: 560px;
}
</style>
