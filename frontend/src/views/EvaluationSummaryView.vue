<script setup>
import { ref } from 'vue'
import { readEvaluationFiles, summarizeEvaluations } from '@/evaluation/evaluationSummary'
import BaseDisclosure from '@/components/base/BaseDisclosure.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'

const summary = ref(null)
const reading = ref(false)
let readRequest = 0

const rows = [['PURPOSE_FIT', '목적에 맞는 추천'], ['MIDPOINT', '지도상 중간 역']]
const exclusionLabels = {
  invalidFiles: '형식 오류 파일',
  duplicateFiles: '중복 파일',
  conflictingGroups: '충돌 모임',
  technicalFailure: '기술 실패 모임',
  unanswered: '미응답 모임',
  estimated: '추정 모드 모임',
}
const number = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 1 })

async function selectFiles(event) {
  const files = Array.from(event.target.files ?? [])
  event.target.value = ''
  if (!files.length) return
  const requestId = ++readRequest
  reading.value = true
  summary.value = null
  try {
    const parsed = await readEvaluationFiles(files)
    if (requestId === readRequest) {
      summary.value = { ...summarizeEvaluations(parsed), fileCount: files.length }
    }
  } finally {
    if (requestId === readRequest) reading.value = false
  }
}

function differenceLabel(value) {
  return (value > 0 ? '+' : '') + number.format(value) + '%p'
}
</script>

<template>
  <section class="evaluation-summary">
    <PageHeader eyebrow="1단계 · 명세서 22.9" title="모임 평가 집계">
      <p>비교 화면에서 내려받은 평가 JSON을 한 번에 선택하세요. 파일은 이 브라우저에서 처리합니다.</p>
    </PageHeader>
    <BasePanel>
      <FormField label="모임 평가 JSON 파일" for="evaluation-files">
        <input id="evaluation-files" type="file" accept=".json,application/json" multiple @change="selectFiles" />
      </FormField>
      <p v-if="reading" role="status">파일을 읽는 중…</p>
    </BasePanel>

    <template v-if="summary">
      <BasePanel title="선택 의향 비교" :level="2">
        <p role="status">선택한 파일 {{ summary.fileCount }}개 · 유효 모임 {{ summary.eligibleGroups }}개</p>
        <table v-if="summary.eligibleGroups">
          <thead>
            <tr><th scope="col">추천 방식</th><th scope="col">예 / 유효 모임</th><th scope="col">선택 의향</th></tr>
          </thead>
          <tbody>
            <tr v-for="[key, label] in rows" :key="key">
              <th scope="row">{{ label }}</th>
              <td>{{ summary.methods[key].yes }} / {{ summary.eligibleGroups }}</td>
              <td>{{ number.format(summary.methods[key].rate) }}%</td>
            </tr>
          </tbody>
        </table>
        <p v-else>비교할 수 있는 모임이 없습니다. 아래 제외 사유를 확인해 주세요.</p>
        <template v-if="summary.eligibleGroups">
          <p><strong>목적 맞춤 추천의 차이 {{ differenceLabel(summary.difference) }}</strong></p>
          <p v-if="summary.eligibleGroups < 10" class="muted">유효 모임 10개부터 목표 달성 여부를 표시합니다.</p>
          <p v-else>평가 목표 {{ summary.goalMet ? '충족' : '미충족' }} · 목적 맞춤 추천 80% 이상이면서 중간 역보다 높음</p>
        </template>
      </BasePanel>

      <BasePanel v-if="summary.issues.length" title="집계에서 제외한 항목" :level="2">
        <ul class="counts">
          <li v-for="[key, count] in Object.entries(summary.excluded).filter(([, value]) => value > 0)" :key="key">
            {{ exclusionLabels[key] }} {{ count }}개
          </li>
        </ul>
        <BaseDisclosure summary="제외 사유 보기">
          <ul>
            <li v-for="(issue, index) in summary.issues" :key="index">
              <strong>{{ issue.label }}</strong> · {{ issue.reason }}
              <span v-if="issue.files" class="muted"> ({{ issue.files.join(', ') }})</span>
            </li>
          </ul>
        </BaseDisclosure>
      </BasePanel>
    </template>
  </section>
</template>

<style scoped>
.evaluation-summary { display: grid; gap: var(--space-4); }
.evaluation-summary :deep(.page-header) { margin-bottom: 0; }
p { margin: 0; }
input[type='file'] { font: inherit; max-width: 100%; }
table { border-collapse: collapse; width: 100%; font-variant-numeric: tabular-nums; }
th, td { text-align: left; padding: 8px 4px; border-bottom: 1px solid var(--color-border); }
td, th:not(:first-child) { text-align: right; }
.counts { display: flex; flex-wrap: wrap; gap: 6px 18px; list-style: none; padding: 0; margin: 0; }
details li { overflow-wrap: anywhere; }
</style>

