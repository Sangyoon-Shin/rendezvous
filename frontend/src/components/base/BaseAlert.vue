<script setup>
/**
 * 공통 알림 상자.
 * - tone: error | warning | info | neutral
 * - error 는 role="alert"(바로 읽어 줌), 나머지는 role="status"
 * - title 은 굵게, 기본 슬롯은 설명, actions 슬롯은 아래 줄
 */
const props = defineProps({
  tone: { type: String, default: 'info' },
  title: { type: String, default: '' },
})
const role = props.tone === 'error' ? 'alert' : 'status'
</script>

<template>
  <div class="alert" :class="'alert--' + tone" :role="role">
    <strong v-if="title" class="alert__title">{{ title }}</strong>
    <div v-if="$slots.default" class="alert__body"><slot /></div>
    <div v-if="$slots.actions" class="alert__actions"><slot name="actions" /></div>
  </div>
</template>

<style scoped>
.alert {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  padding: var(--space-3) 14px;
  border-radius: var(--radius-md);
  font-size: 14px;
}
.alert__body :deep(p) {
  margin: 0;
}
.alert__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}
.alert--error {
  background: var(--color-bad-bg);
  color: var(--color-bad);
}
.alert--warning {
  background: var(--color-warn-bg);
  color: var(--color-warn);
}
.alert--info {
  background: var(--color-accent-bg);
  color: var(--color-accent-text);
}
.alert--neutral {
  background: var(--color-neutral-bg);
  color: var(--color-text);
}
</style>
