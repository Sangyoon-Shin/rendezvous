<script setup>
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { createMeeting } from '@/api/meetingApi'
import { fetchPurposes, interpretPurpose } from '@/api/prototypeApi'
import { saveTokens } from '@/stores/meetingTokens'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import PurposePicker from '@/components/prototype/PurposePicker.vue'
import CopyField from '@/components/base/CopyField.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import ScheduleSetup from '@/components/schedule/ScheduleSetup.vue'
import { addDays, todaySeoul } from '@/utils/schedule'
import { OTHER_PURPOSE, OTHER_PURPOSE_FALLBACK } from '@/config/purposes'
import { useAuthStore } from '@/stores/auth'

/**
 * 모임 만들기 (명세서 3.1-1~2): 목적 고르기 → 공유 링크 발급.
 * 001-member: 방장은 회원만. 로그인한 방장은 어느 기기에서든 로그인으로 방장 기능을 쓰므로 주최자 링크를 주지 않는다.
 */
const auth = useAuthStore()
const purposes = ref([])
const purpose = ref('DINING_MEAL')
const title = ref('')
// 직접 입력 목적 (D-40): 만들기 전에 해석하고, 모임에는 해석 결과만 저장한다 (원문은 보내지 않음)
const customText = ref('')
// 시간 정하는 방식 (W-5 US1): 기본은 참여자와 함께 정하기
const schedule = ref({ mode: 'POLL', candidateDates: [], time: { date: addDays(todaySeoul(), 1), start: '18:00', end: '20:00' } })
const scheduleReady = computed(() => (schedule.value.mode === 'POLL' ? schedule.value.candidateDates.length > 0
  : Boolean(schedule.value.time.date) && schedule.value.time.start < schedule.value.time.end))
const loading = ref(false)
const error = ref(null)
const created = ref(null)

onMounted(async () => {
  try {
    purposes.value = await fetchPurposes()
  } catch (e) {
    error.value = e
  }
})

const shareUrl = computed(() => created.value && `${location.origin}/m/${created.value.shareToken}`)
const hostUrl = computed(() => created.value && `${shareUrl.value}#host=${created.value.hostToken}`)

async function submit() {
  loading.value = true
  error.value = null
  try {
    const selection = purpose.value
    const fallback = selection === OTHER_PURPOSE ? OTHER_PURPOSE_FALLBACK : selection
    const interpretation = selection === OTHER_PURPOSE ? await interpretPurpose(customText.value.trim(), fallback) : null
    const r = await createMeeting({
      subpurposeCode: interpretation?.purpose ?? fallback,
      title: title.value.trim() || null,
      customPurpose: interpretation && {
        themeCode: interpretation.themeCode,
        keyword: interpretation.keyword,
        source: interpretation.source,
      },
      schedule: schedule.value.mode === 'POLL'
        ? { mode: 'POLL', candidateDates: schedule.value.candidateDates }
        : { mode: 'HOST', time: schedule.value.time },
    })
    saveTokens(r.shareToken, { hostToken: r.hostToken })
    created.value = r
  } catch (e) {
    if (e.code === 'LOGIN_REQUIRED') await auth.check()   // 로그인이 풀렸으면 로그인 안내로
    error.value = e
  } finally {
    loading.value = false
  }
}

function sourceTag(source) {
  return source === 'LLM' ? 'AI 해석' : source === 'DICTIONARY' ? '입력 해석' : '해석 못 함'
}
</script>

<template>
  <PageHeader eyebrow="모임 만들기" title="어떤 모임인가요?">
    <p>모임을 만든 뒤 함께할 사람의 출발지와 최대 이동시간을 직접 넣어요. 스스로 입력하고 싶은 사람에게는 링크를 보낼 수도 있어요.</p>
  </PageHeader>

  <BaseAlert v-if="error" tone="error" title="모임을 만들지 못했어요." class="gap">{{ error.message }}</BaseAlert>

  <BasePanel v-if="auth.checked && !auth.loggedIn && !created" padding="lg" title="모임은 로그인하고 만들어요">
    <p class="plain">
      방장은 카카오 로그인으로 모임을 관리해요. 다른 기기에서도 로그인만 하면 이어서 관리할 수 있어요.
      참여하는 친구들은 로그인 없이도 링크로 들어올 수 있어요.
    </p>
    <a :href="auth.loginUrl('/meetings/new')" class="go">카카오로 시작하기</a>
  </BasePanel>

  <BasePanel v-else-if="!created && auth.checked" as="form" padding="lg" @submit.prevent="submit">
    <fieldset class="plain">
      <legend><span class="sec-icon" aria-hidden="true">🎯</span>모임 목적</legend>
      <PurposePicker v-model="purpose" v-model:custom-text="customText" :purposes="purposes" />
    </fieldset>
    <fieldset class="plain sec">
      <legend><span class="sec-icon" aria-hidden="true">✏️</span>모임 이름 <span class="opt">선택</span></legend>
      <input id="meeting-title" v-model="title" type="text" maxlength="40" placeholder="예: 금요일 저녁" aria-label="모임 이름" />
    </fieldset>
    <fieldset class="plain sec">
      <legend><span class="sec-icon" aria-hidden="true">🗓️</span>만날 시간</legend>
      <ScheduleSetup v-model="schedule" id-prefix="create" />
    </fieldset>
    <BaseButton type="submit" variant="primary" block :disabled="loading || !scheduleReady">
      {{ loading ? '만드는 중…' : '모임 만들기' }}
    </BaseButton>
  </BasePanel>

  <BasePanel v-else-if="created" padding="lg" title="모임을 만들었어요">
    <p v-if="created.meeting.customPurpose" class="interpretation" role="status">
      <span class="interpretation__tag">{{ sourceTag(created.meeting.customPurpose.source) }}</span>
      {{ created.meeting.customPurpose.message }}
    </p>
    <p class="plain">다음으로 모임 페이지에서 함께할 사람을 추가해 주세요.</p>
    <RouterLink :to="'/m/' + created.shareToken" class="go">참여자 추가하러 가기 →</RouterLink>
    <template v-if="created.hostToken">
      <FormField label="주최자 링크 — 다른 기기에서 주최자로 들어갈 때만. 남에게 보내지 마세요" for="host-url">
        <CopyField id="host-url" :value="hostUrl" name="주최자 링크" />
      </FormField>
      <BaseAlert tone="warning">주최자 링크는 지금만 보여 드려요. 이 브라우저에는 저장해 두었어요.</BaseAlert>
    </template>
    <BaseDisclosure summary="직접 입력하고 싶은 사람에게 링크 보내기 (선택)">
      <FormField label="공유 링크 — 받은 사람이 자기 출발지와 조건을 스스로 입력해요" for="share-url">
        <CopyField id="share-url" :value="shareUrl" name="공유 링크" />
      </FormField>
    </BaseDisclosure>
  </BasePanel>
</template>

<style scoped>
.interpretation {
  margin: 0 0 var(--space-3);
  font-size: var(--font-sm);
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  align-items: baseline;
}
.interpretation__tag {
  font-size: var(--font-xs);
  font-weight: 800;
  color: var(--color-accent-text);
  border: 1px solid currentColor;
  border-radius: 999px;
  padding: 0 var(--space-2);
}
.gap {
  margin-bottom: var(--space-4);
}
.plain {
  border: 0;
  margin: 0;
  padding: 0;
  min-width: 0;
}
/* 12-19 개편: 칸마다 동그란 아이콘 머리 + 사이 구분선 */
legend {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 17px;
  font-weight: 800;
  margin-bottom: var(--space-3);
  padding: 0;
  /* 일반 흐름으로 (fieldset 테두리 위에 걸리지 않게) */
  float: left;
  width: 100%;
}
legend + * { clear: both; }
.sec { padding-top: var(--space-5); border-top: 1px solid var(--color-border); }
.sec-icon { width: 34px; height: 34px; border-radius: 50%; display: grid; place-items: center; background: var(--color-fill); font-size: 16px; }
.opt { font-size: 13px; font-weight: 600; color: var(--color-text-muted); }
#meeting-title { width: 100%; }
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
