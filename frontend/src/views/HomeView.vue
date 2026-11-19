<script setup>
import { computed, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import { useHealthStore } from '@/stores/health'
import { env, integrations } from '@/config/env'

const health = useHealthStore()
onMounted(() => health.check())

const statusLabel = {
  UP: '정상',
  DEGRADED: '일부 미연결',
  DOWN: '장애',
  NOT_CONFIGURED: '미연결',
}

const overall = computed(() => health.data?.status ?? (health.error ? 'UNREACHABLE' : null))
const components = computed(() => Object.entries(health.data?.components ?? {}))
</script>

<template>
  <section class="intro">
    <h1>여러 사람이 모두 편하게 만날 수 있는 곳을 찾아드려요</h1>
    <p>
      참여자의 출발 위치와 대중교통 선호, 이동 공평성, 모임 목적을 함께 분석해 식사·술자리·문화생활·산책·취미활동
      등 목적에 맞는 만남 지역과 실제 장소를 추천하는 서비스입니다.
    </p>
    <p><RouterLink to="/prototype" class="cta">1단계 프로토타입으로 추천 받기 →</RouterLink></p>
    <p class="muted">모임 링크·참여자 초대는 4단계에서 제공됩니다. 지금은 서울 지하철역 기준으로 시험할 수 있어요.</p>
  </section>

  <section class="card" aria-live="polite">
    <div class="card__head">
      <h2>시스템 상태</h2>
      <button type="button" :disabled="health.loading" @click="health.check()">
        {{ health.loading ? '확인 중…' : '다시 확인' }}
      </button>
    </div>

    <p v-if="health.loading && !health.data" class="muted">백엔드 상태를 확인하고 있습니다…</p>

    <template v-else-if="health.data">
      <dl class="rows">
        <div class="row">
          <dt>백엔드</dt>
          <dd>
            <span class="badge" :data-status="overall">{{ statusLabel[overall] ?? overall }}</span>
            <span class="muted">{{ health.data.service }} {{ health.data.version }} · 프로필
              {{ health.data.activeProfiles.join(', ') || 'default' }}</span>
          </dd>
        </div>
        <div v-for="[name, comp] in components" :key="name" class="row">
          <dt>{{ name === 'database' ? '데이터베이스' : name }}</dt>
          <dd>
            <span class="badge" :data-status="comp.status">{{ statusLabel[comp.status] ?? comp.status }}</span>
            <span class="muted">{{ comp.detail }}</span>
          </dd>
        </div>
        <div class="row">
          <dt>지도 (Kakao Maps)</dt>
          <dd>
            <span class="badge" :data-status="integrations.kakaoMap === 'CONFIGURED' ? 'UP' : 'NOT_CONFIGURED'">
              {{ integrations.kakaoMap === 'CONFIGURED' ? '키 설정됨' : '미연결' }}
            </span>
            <span class="muted">추천 화면에서 출발역과 후보 역을 지도에 표시</span>
          </dd>
        </div>
      </dl>
    </template>

    <div v-else-if="health.error" class="error" role="alert">
      <strong>백엔드에 연결하지 못했습니다.</strong>
      <span>{{ health.error.message }} ({{ health.error.code }})</span>
      <span class="muted">API 주소: {{ env.apiBaseUrl }}</span>
    </div>

    <p v-if="health.checkedAt" class="muted small">
      마지막 확인: {{ health.checkedAt.toLocaleTimeString('ko-KR') }}
    </p>
  </section>
</template>

<style scoped>
.cta {
  font-weight: 700;
}
.intro h1 {
  font-size: clamp(22px, 4vw, 30px);
  line-height: 1.3;
  margin: 0 0 12px;
}
.intro p {
  margin: 0 0 8px;
  max-width: 64ch;
}
.card {
  margin-top: 32px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-surface);
  padding: 20px;
}
.card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.card__head h2 {
  font-size: 18px;
  margin: 0;
}
button {
  border: 1px solid var(--color-border);
  background: var(--color-bg);
  color: var(--color-text);
  border-radius: 8px;
  padding: 6px 12px;
  cursor: pointer;
}
button:disabled {
  cursor: default;
  opacity: 0.6;
}
.rows {
  margin: 0;
}
.row {
  display: grid;
  grid-template-columns: 140px 1fr;
  gap: 12px;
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
  gap: 8px;
  align-items: center;
}
.badge {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--color-neutral-bg);
  color: var(--color-neutral);
}
.badge[data-status='UP'] {
  background: var(--color-good-bg);
  color: var(--color-good);
}
.badge[data-status='DOWN'],
.badge[data-status='UNREACHABLE'] {
  background: var(--color-bad-bg);
  color: var(--color-bad);
}
.badge[data-status='DEGRADED'] {
  background: var(--color-warn-bg);
  color: var(--color-warn);
}
.error {
  display: flex;
  flex-direction: column;
  gap: 4px;
  color: var(--color-bad);
}
.muted {
  color: var(--color-text-muted);
}
.small {
  font-size: 12px;
  margin: 12px 0 0;
}
@media (max-width: 480px) {
  .row {
    grid-template-columns: 1fr;
    gap: 4px;
  }
}
</style>
