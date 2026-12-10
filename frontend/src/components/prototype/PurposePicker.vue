<script setup>
import { computed, useId } from 'vue'
import ChoiceCards from '@/components/base/ChoiceCards.vue'
import FormField from '@/components/base/FormField.vue'
import { groupPurposes, OTHER_PURPOSE } from '@/config/purposes'

/**
 * 모임 목적 고르기 (D-58). 묶음별 카드 라디오를 같은 name 으로 그려 하나의 선택으로 동작한다.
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
const otherOptions = [{ value: OTHER_PURPOSE, label: '기타', hint: '목적 직접 입력' }]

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
    <ChoiceCards v-model="value" :name="name" :options="otherOptions" />
    <FormField v-if="value === OTHER_PURPOSE" class="custom-purpose" label="모임 목적 직접 입력" :for="inputId"
      :hint="currentCustom
        ? '비워 두면 현재 기타 목적을 유지해요.'
        : '입력 내용은 목적을 해석하는 데만 써요. 해석하기 어려우면 친목 기준으로 추천해요.'">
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
.purpose-group__title {
  margin: 0 0 var(--space-1);
  color: var(--color-text-muted);
  font-weight: 600;
}
.custom-purpose {
  max-width: 560px;
}
</style>
