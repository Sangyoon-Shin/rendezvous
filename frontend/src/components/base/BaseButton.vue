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
/* W-9.6: 주 버튼은 잉크 + 위쪽 빛 + 누르면 눌림 + 지나갈 때 빛줄기, 보조는 흰 바탕 · 얇은 테두리, ghost 는 알약(선택되면 잉크) */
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
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-surface);
  color: var(--color-text);
  font-weight: 600;
  cursor: pointer;
  box-shadow: 0 1px 2px rgb(16 24 40 / 0.04);
  transition: transform .12s, background-color .15s, border-color .15s, box-shadow .15s;
}
.btn:hover:not(:disabled) { border-color: var(--color-border-strong); background: var(--color-hover-bg); }
.btn:active:not(:disabled) { transform: translateY(1px) scale(.99); }
.btn:focus-visible { outline: 2px solid var(--color-text); outline-offset: 2px; }
.btn:disabled { cursor: default; opacity: 0.4; }
.btn--block { width: 100%; }
.btn--primary {
  background: var(--color-accent);
  border-color: var(--color-accent);
  color: var(--color-on-accent);
  font-weight: 700;
  font-size: 16px;
  min-height: 52px;
  padding: 10px 20px;
  border-radius: 16px;
  box-shadow: inset 0 1px 0 rgb(255 255 255 / .14), 0 10px 22px -12px rgb(0 0 0 / .6);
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
.btn--primary:active:not(:disabled) { box-shadow: inset 0 1px 0 rgb(255 255 255 / .1), 0 4px 10px -6px rgb(0 0 0 / .5); }
.btn--ghost {
  background: var(--color-surface);
  min-height: 36px;
  padding: 6px 14px;
  border-radius: 999px;
  font-weight: 600;
  font-size: 14px;
  box-shadow: none;
}
.btn--link {
  border: 0;
  background: none;
  box-shadow: none;
  padding: 0;
  min-height: 0;
  color: var(--color-text-muted);
  font-weight: 500;
  text-decoration: underline;
  text-underline-offset: 3px;
}
.btn--link:hover:not(:disabled) { background: none; color: var(--color-text); }
.btn--icon { width: 44px; padding: 0; font-size: 18px; line-height: 1; border-radius: 50%; }
.btn[aria-pressed='true'],
.btn[aria-pressed='true']:hover:not(:disabled) {
  border-color: var(--color-accent);
  background: var(--color-accent);
  color: var(--color-on-accent);
  box-shadow: 0 6px 14px -8px rgb(0 0 0 / .5);
}
@media (prefers-reduced-motion: reduce) { .btn--primary::after { display: none; } .btn { transition: none; } }
</style>
