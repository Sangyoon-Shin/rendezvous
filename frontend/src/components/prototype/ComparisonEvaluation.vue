<script setup>
import { computed, ref } from 'vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import ChoiceCards from '@/components/base/ChoiceCards.vue'
import FormField from '@/components/base/FormField.vue'

const props = defineProps({
  groups: { type: Array, required: true },
  activeIndex: { type: Number, required: true },
  midpointIndex: { type: Number, required: true },
  context: { type: Object, required: true },
})
const emit = defineEmits(['reveal'])

const rejectReasons = [
  ['TOO_FAR', '이동이 멂'],
  ['PURPOSE_MISMATCH', '목적에 맞지 않음'],
  ['UNFAMILIAR', '익숙하지 않은 곳'],
  ['UNCLEAR_EVIDENCE', '근거가 불명확함'],
  ['OTHER', '기타'],
]
const choiceOptions = [
  { value: 'YES', label: '예' },
  { value: 'NO', label: '아니오' },
  { value: 'NO_CONSENSUS', label: '합의 못함' },
]
const rejectOptions = rejectReasons.map(([value, label]) => ({ value, label }))
const technicalCodes = new Set(['ROUTE_NOT_FOUND', 'API_TIMEOUT', 'QUOTA_EXCEEDED', 'API_ERROR'])
const groupId = ref('')
const record = ref(null)

function initialAnswer(group) {
  const result = group.value
  const cards = result?.recommendations ?? []
  const technicalWarning = result?.warnings?.find((warning) => technicalCodes.has(warning.code))
  if (group.status === 'rejected' || result?.status === 'FAILED'
      || (!cards.length && result?.status === 'PARTIAL' && technicalWarning)) {
    return { state: 'TECHNICAL_FAILURE', errorCode: group.reason?.code ?? technicalWarning?.code ?? 'REQUEST_FAILED' }
  }
  if (!cards.length) return { state: 'ANSWERED', choice: 'NO', rejectReason: 'NO_CANDIDATE' }
  return { state: 'OPEN', choice: '', cardRank: '', rejectReason: '', benefitCode: '', note: '' }
}

const answers = ref(props.groups.map(initialAnswer))
const answer = computed(() => answers.value[props.activeIndex])
const resultCards = computed(() => props.groups[props.activeIndex].value?.recommendations ?? [])
const selectedCard = computed(() => resultCards.value.find((card) => card.rank === answer.value.cardRank))

function ready(item) {
  if (item.state !== 'OPEN') return true
  if (item.choice === 'NO') return Boolean(item.rejectReason)
  if (item.choice === 'YES') return Boolean(item.cardRank)
  return item.choice === 'NO_CONSENSUS'
}

const answeredCount = computed(() => answers.value.filter(ready).length)
const validId = computed(() => /^E\d{2,4}$/i.test(groupId.value.trim()))
const canFinish = computed(() => validId.value && answeredCount.value === answers.value.length)

function setChoice(value) {
  answer.value.choice = value
  changeChoice()
}

function setCard(value) {
  answer.value.cardRank = value
  answer.value.benefitCode = ''
}

function changeChoice() {
  answer.value.cardRank = ''
  answer.value.rejectReason = ''
  answer.value.benefitCode = ''
  answer.value.note = ''
}

function exportAnswer(item, index) {
  const usage = props.groups[index].value?.usage
  const outcome = {
    resultNumber: index + 1,
    method: index === props.midpointIndex ? 'MIDPOINT' : 'PURPOSE_FIT',
    transitProvider: usage?.transitProvider ?? null,
  }
  if (item.state === 'TECHNICAL_FAILURE') return { ...outcome, errorCode: item.errorCode }
  if (item.choice === 'YES') {
    return {
      ...outcome, choice: item.choice, cardRank: item.cardRank,
      benefitCode: item.benefitCode || null, note: item.note.trim() || null,
    }
  }
  if (item.choice === 'NO') return { ...outcome, choice: item.choice, rejectReason: item.rejectReason }
  return { ...outcome, choice: 'NO_CONSENSUS' }
}

function finish() {
  if (!canFinish.value || record.value) return
  const failed = answers.value.some((item) => item.state === 'TECHNICAL_FAILURE')
  const unanswered = answers.value.some((item) => item.choice === 'NO_CONSENSUS')
  record.value = {
    schemaVersion: 1,
    groupId: groupId.value.trim().toUpperCase(),
    evaluatedAt: new Date().toISOString(),
    status: failed ? 'TECHNICAL_FAILURE' : unanswered ? 'UNANSWERED' : 'COMPLETE',
    subpurposeCode: props.context.subpurposeCode,
    participants: props.context.participants,
    results: answers.value.map(exportAnswer),
  }
  emit('reveal')
}

function download() {
  if (!record.value) return
  const file = new Blob([JSON.stringify(record.value, null, 2) + '\n'], { type: 'application/json' })
  const url = URL.createObjectURL(file)
  const link = document.createElement('a')
  link.href = url
  link.download = 'meetpoint-evaluation-' + record.value.groupId + '.json'
  document.body.append(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
</script>

<template>
  <BasePanel title="모임 평가 기록" aria-label="모임 평가 기록">
    <template v-if="record">
      <p role="status" class="plain">응답을 확정했습니다. 결과 1·2 버튼에서 추천 방식을 확인할 수 있어요.</p>
      <BaseButton class="start" @click="download">평가 기록 내려받기</BaseButton>
    </template>
    <template v-else>
      <div class="evaluation-top">
        <FormField label="모임 ID" for="evaluation-group-id">
          <input id="evaluation-group-id" v-model.trim="groupId" type="text" placeholder="E01" maxlength="5"
                 autocomplete="off" class="group-id" />
        </FormField>
        <span class="muted">기록 {{ answeredCount }}/{{ answers.length }}</span>
      </div>
      <h4 class="plain">결과 {{ activeIndex + 1 }} 평가</h4>

      <p v-if="answer.state === 'TECHNICAL_FAILURE'" role="status" class="plain">
        이 결과는 기술 실패로 기록됩니다. ({{ answer.errorCode }})
      </p>
      <p v-else-if="answer.state === 'ANSWERED'" role="status" class="plain">후보가 없어 ‘아니오’로 기록됩니다.</p>
      <fieldset v-else class="question">
        <legend>이 결과의 후보 중 한 곳으로 이번 모임을 잡겠습니까?</legend>
        <ChoiceCards
          :model-value="answer.choice"
          name="evaluation-choice"
          :columns="3"
          :options="choiceOptions"
          @update:model-value="setChoice"
        />
        <template v-if="answer.choice === 'YES'">
          <FormField label="고른 후보" for="evaluation-card">
            <BaseSelect
              id="evaluation-card"
              :model-value="answer.cardRank"
              placeholder="후보를 선택하세요"
              :options="resultCards.map((card) => ({ value: card.rank, label: `${card.rank}. ${card.displayName}` }))"
              @update:model-value="setCard"
            />
          </FormField>
          <FormField v-if="selectedCard?.selectionBenefits?.length" label="결정에 도움 된 문구 (선택)" for="evaluation-benefit">
            <BaseSelect
              id="evaluation-benefit"
              v-model="answer.benefitCode"
              placeholder="선택 안 함"
              :options="selectedCard.selectionBenefits.map((b) => ({ value: b.code, label: b.text }))"
            />
          </FormField>
          <FormField label="고른 이유 (선택)" for="evaluation-note">
            <input id="evaluation-note" v-model.trim="answer.note" type="text" maxlength="200"
                   placeholder="이름이나 연락처는 적지 마세요" />
          </FormField>
        </template>
        <FormField v-else-if="answer.choice === 'NO'" label="거절 이유" for="evaluation-reject">
          <BaseSelect id="evaluation-reject" v-model="answer.rejectReason" placeholder="이유를 선택하세요"
                      :options="rejectOptions" />
        </FormField>
      </fieldset>
      <p class="muted plain">두 결과를 기록하고 모임 ID를 입력하면 방식을 공개할 수 있어요. 내려받은 파일로 기록을 보관하세요.</p>
      <BaseButton class="start" :disabled="!canFinish" @click="finish">평가 기록 후 방식 확인</BaseButton>
    </template>
  </BasePanel>
</template>

<style scoped>
.plain {
  margin: 0;
}
.evaluation-top {
  display: flex;
  align-items: flex-end;
  gap: var(--space-3);
  flex-wrap: wrap;
}
.group-id {
  width: 8em;
}
.question {
  display: grid;
  gap: 10px;
  margin: 0;
  padding: 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  min-width: 0;
}
.question legend {
  padding: 0 4px;
  font-weight: 600;
}
.start {
  align-self: flex-start;
}
</style>
