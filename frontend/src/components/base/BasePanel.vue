<script setup>
/**
 * 공통 표면(테두리·둥근 모서리·여백이 있는 상자). 폼, 카드, 지도 칸, 평가 기록에 쓴다.
 * - as: 렌더링할 태그 (section, article, form, div …)
 * - title: 있으면 머리글(h2~h4, level)로 보여 주고, actions 슬롯은 머리글 오른쪽에 놓인다
 * - padding: md(기본) | lg
 */
defineProps({
  as: { type: String, default: 'section' },
  title: { type: String, default: '' },
  level: { type: Number, default: 3 },
  padding: { type: String, default: 'md' },
})
</script>

<template>
  <component :is="as" class="panel" :class="'panel--' + padding">
    <header v-if="title || $slots.actions || $slots.subtitle" class="panel__head">
      <div class="panel__titles">
        <component :is="'h' + level" v-if="title" class="panel__title">{{ title }}</component>
        <slot name="subtitle" />
      </div>
      <div v-if="$slots.actions" class="panel__actions"><slot name="actions" /></div>
    </header>
    <slot />
  </component>
</template>

<style scoped>
/* W-9.6: 흰 카드 · 테두리 없이 · 큰 모서리. 회색 앱 바탕 위에서 카드로 구분된다 */
.panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
  border: 0;
  border-radius: var(--radius-lg);
  background: var(--color-surface);
  box-shadow: var(--shadow-card);
}
.panel--md { padding: 20px; }
.panel--lg { padding: 22px; gap: 18px; }
.panel__head { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--space-2); }
.panel__titles { min-width: 0; }
.panel__title { margin: 0; font-size: 18px; font-weight: 700; line-height: 1.35; letter-spacing: -0.02em; }
.panel__actions { display: flex; flex-wrap: wrap; gap: var(--space-2); }
</style>
