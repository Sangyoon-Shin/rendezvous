<script setup>
import { computed, ref } from 'vue'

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
  <section class="evaluation" aria-labelledby="evaluation-heading">
    <h3 id="evaluation-heading">모임 평가 기록</h3>
    <template v-if="record">
      <p role="status">응답을 확정했습니다. 결과 1·2 버튼에서 추천 방식을 확인할 수 있어요.</p>
      <button type="button" class="action" @click="download">평가 기록 내려받기</button>
    </template>
    <template v-else>
      <div class="evaluation-top">
        <label>모임 ID
          <input v-model.trim="groupId" type="text" placeholder="E01" maxlength="5" autocomplete="off" />
        </label>
        <span class="muted">기록 {{ answeredCount }}/{{ answers.length }}</span>
      </div>
      <h4>결과 {{ activeIndex + 1 }} 평가</h4>

      <p v-if="answer.state === 'TECHNICAL_FAILURE'" role="status">
        이 결과는 기술 실패로 기록됩니다. ({{ answer.errorCode }})
      </p>
      <p v-else-if="answer.state === 'ANSWERED'" role="status">후보가 없어 ‘아니오’로 기록됩니다.</p>
      <fieldset v-else>
        <legend>이 결과의 후보 중 한 곳으로 이번 모임을 잡겠습니까?</legend>
        <div class="choices">
          <label v-for="[value, text] in [['YES', '예'], ['NO', '아니오'], ['NO_CONSENSUS', '합의 못함']]" :key="value">
            <input v-model="answer.choice" type="radio" name="evaluation-choice" :value="value" @change="changeChoice" />
            {{ text }}
          </label>
        </div>
        <template v-if="answer.choice === 'YES'">
          <label>고른 후보
            <select v-model="answer.cardRank" @change="answer.benefitCode = ''">
              <option value="">후보를 선택하세요</option>
              <option v-for="card in resultCards" :key="card.rank" :value="card.rank">
                {{ card.rank }}. {{ card.displayName }}
              </option>
            </select>
          </label>
          <label v-if="selectedCard?.selectionBenefits?.length">결정에 도움 된 문구 (선택)
            <select v-model="answer.benefitCode">
              <option value="">선택 안 함</option>
              <option v-for="benefit in selectedCard.selectionBenefits" :key="benefit.code" :value="benefit.code">
                {{ benefit.text }}
              </option>
            </select>
          </label>
          <label>고른 이유 (선택)
            <input v-model.trim="answer.note" type="text" maxlength="200" placeholder="이름이나 연락처는 적지 마세요" />
          </label>
        </template>
        <label v-else-if="answer.choice === 'NO'">거절 이유
          <select v-model="answer.rejectReason">
            <option value="">이유를 선택하세요</option>
            <option v-for="[value, text] in rejectReasons" :key="value" :value="value">{{ text }}</option>
          </select>
        </label>
      </fieldset>
      <p class="muted">두 결과를 기록하고 모임 ID를 입력하면 방식을 공개할 수 있어요. 내려받은 파일로 기록을 보관하세요.</p>
      <button type="button" class="action" :disabled="!canFinish" @click="finish">평가 기록 후 방식 확인</button>
    </template>
  </section>
</template>

<style scoped>
.evaluation {
  display: grid;
  gap: 12px;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: var(--color-surface);
}
.evaluation h3, .evaluation h4, .evaluation p { margin: 0; }
.evaluation-top, .choices { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.evaluation fieldset { display: grid; gap: 10px; padding: 10px; border: 1px solid var(--color-border); border-radius: 8px; }
.evaluation label { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; }
.evaluation input:not([type='radio']), .evaluation select, .action {
  min-width: 0;
  max-width: 100%;
  font: inherit;
  color: inherit;
  background: var(--color-bg);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 6px 10px;
}
.action { justify-self: start; cursor: pointer; }
.action:disabled { opacity: 0.55; cursor: not-allowed; }
</style>
