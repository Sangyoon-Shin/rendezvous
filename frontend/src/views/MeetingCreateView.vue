<script setup>
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { createMeeting } from '@/api/meetingApi'
import { fetchPurposes, interpretPurpose } from '@/api/prototypeApi'
import { saveTokens } from '@/stores/meetingTokens'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import ChoiceCards from '@/components/base/ChoiceCards.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'

/** 모임 만들기 (명세서 3.1-1~2): 목적 고르기 → 공유 링크·주최자 링크 발급. 주최자 링크는 이때 한 번만 보여 준다. */
const purposes = ref([])
const purpose = ref('DINING_MEAL')
const title = ref('')
// 직접 입력 목적 (D-40): 만들기 전에 해석하고, 모임에는 해석 결과만 저장한다 (원문은 보내지 않음)
const customText = ref('')
const loading = ref(false)
const error = ref(null)
const created = ref(null)
const copied = ref('')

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
    const text = customText.value.trim()
    const interpretation = text ? await interpretPurpose(text, purpose.value) : null
    const r = await createMeeting({
      subpurposeCode: interpretation?.purpose ?? purpose.value,
      title: title.value.trim() || null,
      customPurpose: interpretation && {
        themeCode: interpretation.themeCode,
        keyword: interpretation.keyword,
        source: interpretation.source,
      },
    })
    saveTokens(r.shareToken, { hostToken: r.hostToken })
    created.value = r
  } catch (e) {
    error.value = e
  } finally {
    loading.value = false
  }
}

function sourceTag(source) {
  return source === 'LLM' ? 'AI 해석' : source === 'DICTIONARY' ? '입력 해석' : '해석 못 함'
}

async function copy(text, which) {
  try {
    await navigator.clipboard.writeText(text)
    copied.value = which
  } catch {
    copied.value = ''
  }
}
</script>

<template>
  <PageHeader eyebrow="모임 만들기" title="어떤 모임인가요?">
    <p>모임을 만들면 공유 링크가 생겨요. 참여자는 링크로 들어와 각자 출발지와 최대 이동시간을 적어요.</p>
  </PageHeader>

  <BaseAlert v-if="error" tone="error" title="모임을 만들지 못했어요." class="gap">{{ error.message }}</BaseAlert>

  <BasePanel v-if="!created" as="form" padding="lg" @submit.prevent="submit">
    <fieldset class="plain">
      <legend>모임 목적</legend>
      <ChoiceCards v-model="purpose" name="purpose" :options="purposes" />
      <FormField
        class="custom-purpose"
        label="직접 입력 (선택)"
        for="meeting-custom-purpose"
        hint="입력하면 위 선택보다 먼저 봐요. 글은 목적을 알아내는 데만 쓰고, 모임에는 해석 결과만 저장해요. 사전에 없는 말은 AI가 해석해요."
      >
        <input
          id="meeting-custom-purpose"
          v-model="customText"
          type="text"
          maxlength="40"
          autocomplete="off"
          placeholder="예: 삼겹살, 코인노래방, 조용한 와인바, 방탈출"
        />
      </FormField>
    </fieldset>
    <FormField label="모임 이름 (선택)" for="meeting-title">
      <input id="meeting-title" v-model="title" type="text" maxlength="40" placeholder="예: 금요일 저녁" />
    </FormField>
    <BaseButton type="submit" variant="primary" block :disabled="loading">
      {{ loading ? '만드는 중…' : '모임 만들기' }}
    </BaseButton>
  </BasePanel>

  <BasePanel v-else padding="lg" title="모임을 만들었어요">
    <p v-if="created.meeting.customPurpose" class="interpretation" role="status">
      <span class="interpretation__tag">{{ sourceTag(created.meeting.customPurpose.source) }}</span>
      {{ created.meeting.customPurpose.message }}
    </p>
    <FormField label="공유 링크 — 참여자에게 보내세요" for="share-url">
      <div class="copy-row">
        <input id="share-url" type="text" readonly :value="shareUrl" />
        <BaseButton @click="copy(shareUrl, 'share')">{{ copied === 'share' ? '복사됨' : '복사' }}</BaseButton>
      </div>
    </FormField>
    <FormField label="주최자 링크 — 다른 기기에서 주최자로 들어갈 때만. 남에게 보내지 마세요" for="host-url">
      <div class="copy-row">
        <input id="host-url" type="text" readonly :value="hostUrl" />
        <BaseButton @click="copy(hostUrl, 'host')">{{ copied === 'host' ? '복사됨' : '복사' }}</BaseButton>
      </div>
    </FormField>
    <BaseAlert tone="warning">주최자 링크는 지금만 보여 드려요. 이 브라우저에는 저장해 두었어요.</BaseAlert>
    <RouterLink :to="'/m/' + created.shareToken" class="go">모임 페이지로 가기 →</RouterLink>
  </BasePanel>
</template>

<style scoped>
.custom-purpose {
  margin-top: var(--space-3);
}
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
legend {
  font-weight: 700;
  margin-bottom: var(--space-2);
  padding: 0;
}
.copy-row {
  display: flex;
  gap: var(--space-2);
}
.copy-row input {
  flex: 1;
}
.go {
  font-weight: 700;
}
</style>
