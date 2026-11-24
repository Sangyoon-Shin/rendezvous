<script setup>
import { computed, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import { useHealthStore } from '@/stores/health'
import { env, integrations } from '@/config/env'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseBadge from '@/components/base/BaseBadge.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import PageHeader from '@/components/base/PageHeader.vue'

const health = useHealthStore()
onMounted(() => health.check())

const statusLabel = {
  UP: '정상',
  DEGRADED: '일부 미연결',
  DOWN: '장애',
  NOT_CONFIGURED: '미연결',
  UNREACHABLE: '연결 안 됨',
}
const statusTone = { UP: 'good', DEGRADED: 'warning', DOWN: 'error', UNREACHABLE: 'error' }

const overall = computed(() => health.data?.status ?? (health.error ? 'UNREACHABLE' : null))
const components = computed(() => Object.entries(health.data?.components ?? {}))
</script>

<template>
  <PageHeader title="여러 사람이 모두 편하게 만날 수 있는 곳을 찾아드려요">
    <p>
      참여자의 출발 위치와 대중교통 선호, 이동 공평성, 모임 목적을 함께 분석해 식사·술자리·문화생활·산책·취미활동
      등 목적에 맞는 만남 지역과 실제 장소를 추천하는 서비스입니다.
    </p>
    <p><RouterLink to="/prototype" class="cta">1단계 프로토타입으로 추천 받기 →</RouterLink></p>
    <p>모임 링크·참여자 초대는 4단계에서 제공됩니다. 지금은 수도권(서울·경기·인천) 안의 출발지로 시험할 수 있어요.</p>
  </PageHeader>

  <BasePanel title="시스템 상태" :level="2" padding="lg" aria-live="polite">
    <template #actions>
      <BaseButton variant="ghost" :disabled="health.loading" @click="health.check()">
        {{ health.loading ? '확인 중…' : '다시 확인' }}
      </BaseButton>
    </template>

    <p v-if="health.loading && !health.data" class="muted plain">백엔드 상태를 확인하고 있습니다…</p>

    <dl v-else-if="health.data" class="rows">
      <div class="row">
        <dt>백엔드</dt>
        <dd>
          <BaseBadge :tone="statusTone[overall]">{{ statusLabel[overall] ?? overall }}</BaseBadge>
          <span class="muted">{{ health.data.service }} {{ health.data.version }} · 프로필
            {{ health.data.activeProfiles.join(', ') || 'default' }}</span>
        </dd>
      </div>
      <div v-for="[name, comp] in components" :key="name" class="row">
        <dt>{{ name === 'database' ? '데이터베이스' : name }}</dt>
        <dd>
          <BaseBadge :tone="statusTone[comp.status]">{{ statusLabel[comp.status] ?? comp.status }}</BaseBadge>
          <span class="muted">{{ comp.detail }}</span>
        </dd>
      </div>
      <div class="row">
        <dt>지도 (Kakao Maps)</dt>
        <dd>
          <BaseBadge :tone="integrations.kakaoMap === 'CONFIGURED' ? 'good' : 'neutral'">
            {{ integrations.kakaoMap === 'CONFIGURED' ? '키 설정됨' : '미연결' }}
          </BaseBadge>
          <span class="muted">추천 화면에서 출발지와 후보 역을 지도에 표시</span>
        </dd>
      </div>
    </dl>

    <BaseAlert v-else-if="health.error" tone="error" title="백엔드에 연결하지 못했습니다.">
      <p>{{ health.error.message }} ({{ health.error.code }})</p>
      <p>API 주소: {{ env.apiBaseUrl }}</p>
    </BaseAlert>

    <p v-if="health.checkedAt" class="muted small plain">
      마지막 확인: {{ health.checkedAt.toLocaleTimeString('ko-KR') }}
    </p>
  </BasePanel>
</template>

<style scoped>
.cta {
  font-weight: 700;
}
.plain {
  margin: 0;
}
.rows {
  margin: 0;
}
.row {
  display: grid;
  grid-template-columns: 140px 1fr;
  gap: var(--space-3);
  padding: 10px 0;
  border-top: 1px solid var(--color-border);
}
.row dt {
  font-weight: 600;
}
.row dd {
  margin: 0;
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  align-items: center;
}
@media (max-width: 480px) {
  .row {
    grid-template-columns: 1fr;
    gap: var(--space-1);
  }
}
</style>
