<script setup>
/**
 * 공통 버튼.
 * - variant: primary(주 행동) | secondary(보조) | ghost(회색 알약) | link(작은 글자 알약, 밑줄 없음) | danger(빼기 · 지우기, 빨간 글자 알약) | icon(정사각 아이콘)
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
/* 12-19 개편: 주 버튼은 검정 큰 버튼, 보조는 회색 채움(테두리 없음), ghost 는 회색 알약(선택되면 검정) */
.btn {
  font: inherit;
  position: relative;
  overflow: hidden;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 44px;
  padding: 8px 16px;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  background: var(--color-fill);
  color: var(--color-text);
  font-weight: 600;
  cursor: pointer;
  box-shadow: none;
  transition: transform .12s, background-color .15s, border-color .15s, box-shadow .15s;
}
.btn:hover:not(:disabled) { background: var(--color-border); }
.btn:active:not(:disabled) { transform: translateY(1px) scale(.99); }
.btn:focus-visible { outline: 2px solid var(--color-text); outline-offset: 2px; }
.btn:disabled { cursor: default; opacity: 0.4; }
.btn--block { width: 100%; }
.btn--primary {
  background: var(--color-accent);
  border-color: var(--color-accent);
  color: var(--color-on-accent);
  font-weight: 700;
  min-height: 56px;
  padding: 10px 22px;
  border-radius: 18px;
  font-size: 17px;
  box-shadow: none;
}
.btn--primary::after {
  content: "";
  position: absolute;
  inset: 0;
  background: linear-gradient(110deg, transparent 35%, rgb(255 255 255 / .22) 50%, transparent 65%);
  transform: translateX(-120%);
  transition: transform .7s;
  pointer-events: none;
}
.btn--primary:hover:not(:disabled) { background: var(--color-accent-hover); border-color: var(--color-accent-hover); }
.btn--primary:hover:not(:disabled)::after { transform: translateX(120%); }
.btn--ghost {
  background: var(--color-fill);
  min-height: 36px;
  padding: 6px 14px;
  border-radius: 999px;
  font-weight: 600;
  font-size: 14px;
  box-shadow: none;
}
.btn--link,
.btn--danger {
  border: 0;
  background: transparent;
  box-shadow: none;
  min-height: 34px;
  padding: 4px 12px;
  border-radius: 999px;
  color: var(--color-text-muted);
  font-size: 13px;
  font-weight: 600;
}
.btn--link:hover:not(:disabled) { background: var(--color-fill); color: var(--color-text); }
.btn--danger { color: #e5484d; }
.btn--danger:hover:not(:disabled) { background: rgb(229 72 77 / .1); color: #d13438; }
.btn--icon { width: 44px; padding: 0; font-size: 18px; line-height: 1; border-radius: 50%; }
.btn[aria-pressed='true'],
.btn[aria-pressed='true']:hover:not(:disabled) {
  border-color: var(--color-accent);
  background: var(--color-accent);
  color: var(--color-on-accent);
  box-shadow: none;
}
@media (prefers-reduced-motion: reduce) { .btn--primary::after { display: none; } .btn { transition: none; } }
</style>
