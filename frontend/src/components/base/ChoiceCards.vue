<script setup>
/**
 * 카드 모양 라디오 묶음 (제목 + 짧은 설명). 모임 목적 고르기 등.
 * options: [{ value, label, hint? }]. 키보드는 라디오 기본 동작(방향키)을 그대로 쓴다.
 */
defineProps({
  modelValue: { type: [String, Number, null], default: null },
  options: { type: Array, required: true },
  name: { type: String, required: true },
  columns: { type: Number, default: 4 },
})
const emit = defineEmits(['update:modelValue'])
</script>

<template>
  <div class="choices" :style="{ '--columns': columns }">
    <label v-for="o in options" :key="String(o.value)" class="choice" :data-on="modelValue === o.value">
      <input
        type="radio"
        class="visually-hidden"
        :name="name"
        :value="o.value"
        :checked="modelValue === o.value"
        @change="emit('update:modelValue', o.value)"
      />
      <span class="choice__label">{{ o.label }}</span>
      <span v-if="o.hint" class="choice__hint">{{ o.hint }}</span>
    </label>
  </div>
</template>

<style scoped>
.choices { display: grid; grid-template-columns: repeat(var(--columns), minmax(0, 1fr)); gap: var(--space-2); }
.choice { display: flex; flex-direction: column; gap: 2px; border: 1.5px solid var(--color-border); border-radius: var(--radius-md); padding: 14px; cursor: pointer; background: var(--color-surface); transition: border-color .15s, background-color .15s, transform .12s; }
.choice:active { transform: scale(.98); }
.choice[data-on='true'] { border-color: var(--color-brand); background: rgb(139 92 246 / .08); box-shadow: 0 0 0 3px rgb(139 92 246 / .12); }
.choice[data-on='true'] .choice__label { color: var(--color-brand-text); }
.choice:has(input:focus-visible) { outline: 2px solid var(--color-text); outline-offset: 2px; }
.choice__label { font-weight: 700; }
.choice__hint { font-size: var(--font-xs); color: var(--color-text-muted); }
@media (max-width: 720px) { .choices { grid-template-columns: repeat(min(var(--columns), 2), minmax(0, 1fr)); } }
</style>
