<script setup>
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { createMeeting } from '@/api/meetingApi'
import { fetchPurposes } from '@/api/prototypeApi'
import { saveTokens } from '@/stores/meetingTokens'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import ChoiceCards from '@/components/base/ChoiceCards.vue'
import CopyField from '@/components/base/CopyField.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'

/** 모임 만들기 (명세서 3.1-1~2): 목적 고르기 → 공유 링크·주최자 링크 발급. 주최자 링크는 이때 한 번만 보여 준다. */
const purposes = ref([])
const purpose = ref('DINING_MEAL')
const title = ref('')
const loading = ref(false)
const error = ref(null)
const created = ref(null)

onMounted(async () => {
  try {
    purposes.value = (await fetchPurposes()).map((p) => ({ value: p.code, label: p.label }))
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
    const r = await createMeeting({ subpurposeCode: purpose.value, title: title.value.trim() || null })
    saveTokens(r.shareToken, { hostToken: r.hostToken })
    created.value = r
  } catch (e) {
    error.value = e
  } finally {
    loading.value = false
  }
}

</script>

<template>
  <PageHeader eyebrow="모임 만들기" title="어떤 모임인가요?">
    <p>모임을 만든 뒤 함께할 사람의 출발지와 최대 이동시간을 직접 넣어요. 스스로 입력하고 싶은 사람에게는 링크를 보낼 수도 있어요.</p>
  </PageHeader>

  <BaseAlert v-if="error" tone="error" title="모임을 만들지 못했어요." class="gap">{{ error.message }}</BaseAlert>

  <BasePanel v-if="!created" as="form" padding="lg" @submit.prevent="submit">
    <fieldset class="plain">
      <legend>모임 목적</legend>
      <ChoiceCards v-model="purpose" name="purpose" :options="purposes" />
    </fieldset>
    <FormField label="모임 이름 (선택)" for="meeting-title">
      <input id="meeting-title" v-model="title" type="text" maxlength="40" placeholder="예: 금요일 저녁" />
    </FormField>
    <BaseButton type="submit" variant="primary" block :disabled="loading">
      {{ loading ? '만드는 중…' : '모임 만들기' }}
    </BaseButton>
  </BasePanel>

  <BasePanel v-else padding="lg" title="모임을 만들었어요">
    <p class="plain">다음으로 모임 페이지에서 함께할 사람을 추가해 주세요.</p>
    <RouterLink :to="'/m/' + created.shareToken" class="go">참여자 추가하러 가기 →</RouterLink>
    <FormField label="주최자 링크 — 다른 기기에서 주최자로 들어갈 때만. 남에게 보내지 마세요" for="host-url">
      <CopyField id="host-url" :value="hostUrl" name="주최자 링크" />
    </FormField>
    <BaseAlert tone="warning">주최자 링크는 지금만 보여 드려요. 이 브라우저에는 저장해 두었어요.</BaseAlert>
    <BaseDisclosure summary="직접 입력하고 싶은 사람에게 링크 보내기 (선택)">
      <FormField label="공유 링크 — 받은 사람이 자기 출발지와 조건을 스스로 입력해요" for="share-url">
        <CopyField id="share-url" :value="shareUrl" name="공유 링크" />
      </FormField>
    </BaseDisclosure>
  </BasePanel>
</template>

<style scoped>
.gap {
  margin-bottom: var(--space-4);
}
.plain {
  border: 0;
  margin: 0;
  padding: 0;
  min-width: 0;
}
legend {
  font-weight: 700;
  margin-bottom: var(--space-2);
  padding: 0;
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
