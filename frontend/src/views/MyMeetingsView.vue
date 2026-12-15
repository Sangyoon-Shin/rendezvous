<script setup>
import { ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { fetchMyMeetings } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'
import { dateLabel } from '@/utils/schedule'

/** 내 모임 (001-member US5): 내가 주최 · 참여한 모임을 최신순으로. 눌러서 맞는 권한으로 연다. */
const auth = useAuthStore()
const meetings = ref(null)
const error = ref(null)

watch(() => auth.loggedIn, async (loggedIn) => {
  if (!loggedIn) return
  try {
    meetings.value = await fetchMyMeetings()
  } catch (e) {
    error.value = e
  }
}, { immediate: true })

const dateText = (iso) => new Date(iso).toLocaleDateString('ko-KR')
</script>

<template>
  <PageHeader eyebrow="내 모임" title="내가 만든 모임 · 참여한 모임">
    <p>다른 기기에서도 로그인하면 여기서 이어서 볼 수 있어요.</p>
  </PageHeader>

  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me/meetings" />
  <template v-else-if="auth.loggedIn">
    <BaseAlert v-if="error" tone="error" :title="error.message" />
    <BasePanel v-else-if="meetings && !meetings.length" padding="lg" title="아직 모임이 없어요">
      <p class="muted">모임을 만들거나 친구가 보낸 링크로 참여하면 여기에 모여요.</p>
      <RouterLink to="/meetings/new" class="go">모임 만들기</RouterLink>
    </BasePanel>
    <ul v-else-if="meetings" class="list">
      <li v-for="m in meetings" :key="m.shareToken">
        <RouterLink :to="'/m/' + m.shareToken" class="item">
          <span class="item__head">
            <strong>{{ m.title || m.purposeLabel + ' 모임' }}</strong>
            <BaseBadge :tone="m.role === 'HOST' ? 'accent' : 'neutral'">{{ m.role === 'HOST' ? '주최' : '참여' }}</BaseBadge>
            <BaseBadge v-if="m.status === 'CONFIRMED'" tone="accent">확정 · {{ m.confirmedStationName }}</BaseBadge>
            <BaseBadge v-else tone="neutral">진행 중</BaseBadge>
            <BaseBadge v-if="m.timeDate" tone="accent">{{ dateLabel(m.timeDate) }} {{ m.timeStart }}</BaseBadge>
          </span>
          <span class="muted">{{ m.purposeLabel }} · {{ dateText(m.createdAt) }}</span>
        </RouterLink>
      </li>
    </ul>
  </template>
</template>

<style scoped>
.list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: grid;
  gap: var(--space-3);
}
.item {
  display: grid;
  gap: var(--space-1);
  padding: var(--space-4);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md, 12px);
  background: var(--color-surface, var(--color-bg));
  color: var(--color-text);
  text-decoration: none;
}
.item:hover {
  border-color: var(--color-accent);
}
.item__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}
.muted {
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}
.go {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 var(--space-4);
  border-radius: var(--radius-sm);
  background: var(--color-accent);
  color: var(--color-on-accent);
  font-weight: 700;
  text-decoration: none;
}
</style>
