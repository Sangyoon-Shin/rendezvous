<script setup>
import { computed } from 'vue'

/**
 * 선택 상자. options: [{ value, label }] — value 는 null·숫자·문자열 그대로 v-model 로 돌아온다.
 * placeholder 를 주면 맨 앞에 value '' 항목을 둔다.
 */
const props = defineProps({
  modelValue: { type: [String, Number, null], default: null },
  options: { type: Array, required: true },
  id: { type: String, default: undefined },
  placeholder: { type: String, default: '' },
})
const emit = defineEmits(['update:modelValue'])

const value = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})
</script>

<template>
  <select :id="id" v-model="value" class="select">
    <option v-if="placeholder" value="">{{ placeholder }}</option>
    <option v-for="o in options" :key="String(o.value)" :value="o.value">{{ o.label }}</option>
  </select>
</template>

<style scoped>
.select {
  width: 100%;
}
/* 아이폰 사파리는 기본 선택 상자를 자기 모양과 높이로 그린다 → 폰에서는 다른 입력칸과 같은 모양으로 */
@media (pointer: coarse) {
  .select {
    appearance: none;
    padding-right: 32px;
    background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='16' height='16' fill='none' stroke='%237c3aed' stroke-width='2.2' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpath d='m4 6 4 4 4-4'/%3E%3C/svg%3E");
    background-repeat: no-repeat;
    background-position: right 12px center;
    text-overflow: ellipsis;
  }
}
</style>
