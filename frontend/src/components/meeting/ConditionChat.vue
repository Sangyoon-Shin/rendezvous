<script setup>
/**
 * "더 하고 싶은 말" (W-7, specs/005-nl-conditions · 005-nl-conditions-2). 본인 참여자만 쓴다.
 * 말로 적으면 AI 가 내 이동 조건 · 가능 시간 변경과 방장에게 보낼 제안으로 나눠 보여 주고, 확인을 눌러야 저장한다.
 * 원문은 저장 · 공개하지 않는다 (상윤 결정 2026-12-11).
 */
import FirstTip from '@/components/app/FirstTip.vue'
import DotSpinner from '@/components/app/DotSpinner.vue'
import { computed, ref } from 'vue'
import { applyConditions, previewConditions } from '@/api/meetingApi'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'

const props = defineProps({
  participantId: { type: Number, required: true },
  participantToken: { type: String, default: null },
})
const emit = defineEmits(['applied', 'edit'])

const MAX = 200
const text = ref('')
const preview = ref(null)
const busy = ref(false)
const error = ref(null)
const saved = ref('')

// 12-21: 귀가 마감은 쓰지 않는다 — 미리보기에서 빼고, 저장할 때도 보내지 않는다
const isTime = (c) => c.field.startsWith('availability:')
const shown = computed(() => preview.value?.changes.filter((c) => c.field !== 'homeBy') ?? [])
const moveChanges = computed(() => shown.value.filter((c) => !isTime(c)))
const timeChanges = computed(() => shown.value.filter(isTime))
const hasAnything = computed(() => preview.value && (shown.value.length || preview.value.suggestions.length))
const KIND_LABEL = { EXCLUDE_STATION: '후보에서 빼 주세요', PURPOSE: '이런 목적이면 좋겠어요' }

async function run(fn) {
  busy.value = true
  error.value = null
  try {
    await fn()
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}

const ask = () =>
  run(async () => {
    saved.value = ''
    preview.value = await previewConditions(props.participantId, props.participantToken, text.value.trim())
  })

const confirm = () =>
  run(async () => {
    const r = await applyConditions(props.participantId, props.participantToken,
      { ...preview.value.patch, homeBy: null, clearHomeBy: false })
    const parts = []
    if (moveChanges.value.length) parts.push('내 조건을 바꿨어요')
    if (r.availabilityDays) parts.push(`가능 시간 ${r.availabilityDays}일을 넣었어요`)
    if (r.suggestionsAdded) parts.push(`방장에게 제안 ${r.suggestionsAdded}개를 보냈어요`)
    saved.value = parts.join(' · ') || '바뀐 내용이 없어요'
    preview.value = null
    text.value = ''
    emit('applied')
  })
</script>

<template>
  <BasePanel title="더 하고 싶은 말" class="chat">
    <FirstTip tip="condition-chat" mood="idle">"일요일은 안 돼", "많이 걷기 싫어"처럼 말로 적으면 AI가 조건으로 바꿔 줘요. 저장 전에 꼭 확인할 수 있어요.</FirstTip>
    <form class="ask" @submit.prevent="ask">
      <label class="sr-only" for="nl-text">더 하고 싶은 말</label>
      <textarea id="nl-text" v-model="text" rows="2" :maxlength="MAX" placeholder="예: 많이 걷는 건 싫어, 일요일은 안 되고 토요일 저녁은 괜찮아" />
      <div class="row">
        <span class="muted small">{{ text.length }}/{{ MAX }}</span>
        <BaseButton type="submit" variant="primary" :disabled="busy || !text.trim()">
          {{ busy && !preview ? '읽는 중…' : '조건으로 바꿔 보기' }}
        </BaseButton>
      </div>
    </form>

    <div v-if="busy && !preview" class="thinking" aria-live="polite">
      <DotSpinner :size="36" label="말을 조건으로 바꾸는 중" />
      <span>랑이가 말을 읽고 조건으로 바꾸고 있어요…</span>
    </div>
    <BaseAlert v-if="error" tone="error" title="처리하지 못했어요.">{{ error.message }}</BaseAlert>
    <BaseAlert v-if="saved" tone="info" :title="saved" />

    <template v-if="preview">
      <BaseAlert v-if="preview.source === 'UNAVAILABLE'" tone="warning" title="지금은 글을 조건으로 바꿀 수 없어요.">
        "내 정보 수정"에서 직접 바꿔 주세요.
        <template #actions><BaseButton variant="ghost" @click="emit('edit')">내 정보 수정</BaseButton></template>
      </BaseAlert>
      <div v-else class="preview" aria-live="polite">
        <section v-if="moveChanges.length">
          <h4>내 조건</h4>
          <ul>
            <li v-for="c in moveChanges" :key="c.field">{{ c.label }}: <s>{{ c.before }}</s> → <strong>{{ c.after }}</strong></li>
          </ul>
        </section>
        <section v-if="timeChanges.length">
          <h4>내 시간</h4>
          <ul>
            <li v-for="c in timeChanges" :key="c.field">{{ c.label }}: <s>{{ c.before }}</s> → <strong>{{ c.after }}</strong></li>
          </ul>
        </section>
        <section v-if="preview.suggestions.length">
          <h4>방장에게 보낼 제안</h4>
          <ul>
            <li v-for="s in preview.suggestions" :key="s.kind + s.value">{{ KIND_LABEL[s.kind] }}: <strong>{{ s.label }}</strong></li>
          </ul>
        </section>
        <section v-if="preview.notApplied.length">
          <h4>반영하지 못한 말</h4>
          <ul class="muted">
            <li v-for="(n, i) in preview.notApplied" :key="i">{{ n }}</li>
          </ul>
        </section>
        <p v-if="!hasAnything" class="muted small plain">바꿀 조건을 찾지 못했어요. 다르게 적거나 직접 수정해 주세요.</p>
        <div class="row">
          <BaseButton v-if="hasAnything" variant="primary" :disabled="busy" @click="confirm">이대로 저장</BaseButton>
          <BaseButton variant="ghost" :disabled="busy" @click="preview = null">취소</BaseButton>
        </div>
      </div>
    </template>
  </BasePanel>
</template>

<style scoped>
.ask { display: flex; flex-direction: column; gap: var(--space-2); }
/* 12-21: 입력칸은 공통 모양(main.css 회색 채움)을 따른다 */
textarea { width: 100%; resize: vertical; }
.row { display: flex; align-items: center; justify-content: space-between; gap: var(--space-2); flex-wrap: wrap; }
.preview { display: flex; flex-direction: column; gap: var(--space-3); margin-top: var(--space-3); }
h4 { margin: 0 0 var(--space-1); font-size: 14px; }
ul { margin: 0; padding-left: 1.2em; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
.thinking { display: flex; align-items: center; gap: 12px; padding: 12px 14px; border-radius: 16px; background: linear-gradient(135deg, rgb(255 79 154 / .06), rgb(124 58 237 / .07)); font-size: 14px; color: var(--color-text-muted); }
</style>
