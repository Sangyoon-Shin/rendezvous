<script setup>
/**
 * 공통 버튼.
 * - variant: primary(주 행동) | secondary(보조) | ghost(테두리만, 작은 보조) | link(글자 링크) | icon(정사각 아이콘)
 * - pressed 를 주면 토글 버튼(aria-pressed)으로 동작한다
 * 기본 type 은 "button" — 폼 제출은 type="submit" 을 명시한다.
 */
defineProps({
  variant: { type: String, default: 'secondary' },
  type: { type: String, default: 'button' },
  block: { type: Boolean, default: false },
  pressed: { type: Boolean, default: undefined },
})
</script>

<template>
  <button
    :type="type"
    class="btn"
    :class="['btn--' + variant, { 'btn--block': block }]"
    :aria-pressed="pressed === undefined ? undefined : String(pressed)"
  >
    <slot />
  </button>
</template>

<style scoped>
.btn {
  font: inherit;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-1);
  min-height: var(--control-height);
  padding: 6px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-surface);
  color: var(--color-text);
  font-weight: 500;
  cursor: pointer;
  transition: background-color .15s, border-color .15s;
}
.btn:hover:not(:disabled) {
  border-color: var(--color-border-strong);
  background: var(--color-hover-bg);
  text-align: center;
}
.btn:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 2px;
}
.btn:disabled {
  cursor: default;
  opacity: 0.55;
}
.btn--block {
  width: 100%;
}
.btn--primary {
  background: var(--color-accent);
  border-color: var(--color-accent);
  color: var(--color-on-accent);
  font-weight: 700;
  font-size: 16px;
  min-height: 46px;
  border-radius: var(--radius-md);
}
.btn--ghost {
  background: transparent;
  min-height: 34px;
  padding: 4px 12px;
}
.btn--link {
  border: 0;
  background: none;
  padding: 0;
  min-height: 0;
  color: inherit;
  text-decoration: underline;
}
.btn--icon {
  width: var(--control-height);
  padding: 0;
  font-size: 18px;
  line-height: 1;
}
.btn--primary:hover:not(:disabled) {
  background: var(--color-accent-hover);
  border-color: var(--color-accent-hover);
}
.btn[aria-pressed='true'],
.btn[aria-pressed='true']:hover:not(:disabled) {
  border-color: var(--color-accent);
  background: var(--color-accent-bg);
  color: var(--color-accent-text);
  font-weight: 600;
}
</style>
