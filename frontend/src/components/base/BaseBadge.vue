<script setup>
/** 작은 상태 표시. tone: good | warning | error | accent | neutral */
defineProps({
  tone: { type: String, default: 'neutral' },
})
</script>

<template>
  <span class="badge" :class="'badge--' + tone"><slot /></span>
</template>

<style scoped>
.badge { display: inline-block; font-size: 11px; font-weight: 700; line-height: 1.5; padding: 2px 8px; border-radius: 6px; white-space: nowrap; background: var(--color-fill); color: var(--color-neutral); }
.badge--good { background: var(--color-good-bg); color: var(--color-good); }
.badge--warning { background: var(--color-warn-bg); color: var(--color-warn); }
.badge--error { background: var(--color-bad-bg); color: var(--color-bad); }
.badge--accent { background: var(--color-accent-bg); color: var(--color-accent-text); }
</style>
