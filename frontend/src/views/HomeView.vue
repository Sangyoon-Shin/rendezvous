<script setup>
import { RouterLink } from 'vue-router'
import BasePanel from '@/components/base/BasePanel.vue'
import PageHeader from '@/components/base/PageHeader.vue'

/** 처음 화면: 두 가지 시작 방법만 보여 준다. 시스템 상태는 /status (바닥글 링크). */
</script>

<template>
  <PageHeader title="여러 사람이 모두 편하게 만날 수 있는 곳을 찾아드려요">
    <p>
      각자 정한 최대 이동시간을 지키는 곳 중에서 식사·술자리·카페·친목 같은 모임 목적에 맞는 지역을 최대 3곳
      골라 드려요. 지금은 서울·경기·인천 안의 출발지로 쓸 수 있어요.
    </p>
  </PageHeader>

  <div class="starts">
    <BasePanel padding="lg" title="모임 만들기" :level="2">
      <p class="plain">공유 링크를 보내면 참여자가 각자 출발지와 이동 조건을 적어요. 모두 모이면 주최자가 추천을 받아요.</p>
      <RouterLink to="/meetings/new" class="start start--primary">모임 만들기 →</RouterLink>
    </BasePanel>
    <BasePanel padding="lg" title="빠르게 추천 받기" :level="2">
      <p class="plain">링크 없이 한 화면에서 참여자 출발지를 직접 넣고 바로 후보를 받아요.</p>
      <RouterLink to="/prototype" class="start">추천 받기 →</RouterLink>
    </BasePanel>
  </div>
</template>

<style scoped>
.starts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-4);
}
.plain {
  margin: 0;
}
.start {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 var(--space-4);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  color: var(--color-text);
  font-weight: 700;
  text-decoration: none;
}
.start--primary {
  background: var(--color-accent);
  border-color: var(--color-accent);
  color: var(--color-on-accent);
}
.start:focus-visible {
  outline: 2px solid var(--color-accent);
  outline-offset: 2px;
}
@media (max-width: 600px) {
  .starts {
    grid-template-columns: 1fr;
  }
}
</style>
