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
</style>
