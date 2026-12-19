<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed } from 'vue'
import { useTheme } from '@/composables/useTheme'

/** 머리글의 화면 테마 버튼 (D-65): 누를 때마다 자동 → 라이트 → 다크 */
const { preference, cycle } = useTheme()

const LABEL = { system: '자동', light: '라이트', dark: '다크' }
const ICON = { system: 'contrast', light: 'sun', dark: 'moon' }
const next = computed(() => ({ system: 'light', light: 'dark', dark: 'system' })[preference.value])
</script>

<template>
  <button type="button" class="theme-toggle" :aria-label="`화면 테마: ${LABEL[preference]}. 누르면 ${LABEL[next]}`"
          :title="`화면 테마: ${LABEL[preference]}`" @click="cycle">
    <RdvIcon class="theme-toggle__icon" :name="ICON[preference]" :size="16" />
    <span class="theme-toggle__label">{{ LABEL[preference] }}</span>
  </button>
</template>

<style scoped>
.theme-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 36px;
  padding: 4px 10px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: var(--color-surface);
  color: var(--color-text-muted);
  font-size: 13px;
  cursor: pointer;
}
.theme-toggle:hover {
  color: var(--color-text);
  border-color: var(--color-border-strong);
}
.theme-toggle:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 2px;
}
.theme-toggle__icon {
  font-size: 15px;
  line-height: 1;
}
@media (max-width: 600px) {
  .theme-toggle { min-height: 44px; padding: 4px 12px; }
  .theme-toggle__label { display: none; }
}
</style>
