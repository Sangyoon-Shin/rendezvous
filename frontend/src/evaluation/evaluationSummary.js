const METHODS = ['PURPOSE_FIT', 'MIDPOINT']
const STATUS = ['COMPLETE', 'TECHNICAL_FAILURE', 'UNANSWERED']
const CHOICES = ['YES', 'NO', 'NO_CONSENSUS']
const PROVIDERS = ['kakao', 'estimate']

function validate(record) {
  if (record?.schemaVersion !== 1) throw new Error('지원하는 모임 평가 파일 형식이 아닙니다.')
  if (typeof record.groupId !== 'string' || !/^E\d{2,4}$/i.test(record.groupId)) {
    throw new Error('모임 ID가 올바르지 않습니다.')
  }
  if (!STATUS.includes(record.status) || !Array.isArray(record.results) || record.results.length !== 2
      || !METHODS.every((method) => record.results.some((result) => result?.method === method))) {
    throw new Error('두 추천 방식의 평가 결과를 확인할 수 없습니다.')
  }

  const results = METHODS.map((method) => {
    const result = record.results.find((item) => item.method === method)
    const failed = typeof result.errorCode === 'string' && result.errorCode.trim().length > 0
    const provider = result.transitProvider
    if ((failed && (result.choice != null || (provider != null && !PROVIDERS.includes(provider))))
        || (!failed && (!CHOICES.includes(result.choice) || !PROVIDERS.includes(provider)))) {
      throw new Error('선택 의향 또는 교통 조회 방식이 올바르지 않습니다.')
    }
    return { method, provider: provider ?? null, choice: result.choice ?? null, failed }
  })
  const status = results.some((result) => result.failed) ? 'TECHNICAL_FAILURE'
    : results.some((result) => result.choice === 'NO_CONSENSUS') ? 'UNANSWERED' : 'COMPLETE'
  if (record.status !== status) throw new Error('모임 상태가 결과별 응답과 일치하지 않습니다.')
  return { groupId: record.groupId.toUpperCase(), status, results }
}

export async function readEvaluationFiles(files) {
  return Promise.all(Array.from(files, async (file) => {
    let raw
    try {
      raw = await file.text()
    } catch {
      return { name: file.name, error: '파일을 읽지 못했습니다.' }
    }
    let record
    try {
      record = JSON.parse(raw.replace(/^\uFEFF/, ''))
    } catch {
      return { name: file.name, error: 'JSON 형식을 읽을 수 없습니다.' }
    }
    try {
      return { name: file.name, record: validate(record) }
    } catch (error) {
      return { name: file.name, error: error.message }
    }
  }))
}

export function summarizeEvaluations(files) {
  const issues = []
  const groups = new Map()
  const excluded = {
    invalidFiles: 0,
    duplicateFiles: 0,
    conflictingGroups: 0,
    technicalFailure: 0,
    unanswered: 0,
    estimated: 0,
  }

  for (const file of files) {
    if (file.error) {
      excluded.invalidFiles++
      issues.push({ label: file.name, reason: file.error })
      continue
    }
    const { groupId } = file.record
    const groupFiles = groups.get(groupId) ?? []
    groupFiles.push(file)
    groups.set(groupId, groupFiles)
  }

  const yes = Object.fromEntries(METHODS.map((method) => [method, 0]))
  let eligibleGroups = 0
  for (const [groupId, groupFiles] of groups) {
    const { record } = groupFiles[0]
    const signatures = new Set(groupFiles.map((file) => JSON.stringify(file.record)))
    if (signatures.size > 1) {
      excluded.conflictingGroups++
      issues.push({
        label: groupId,
        reason: '같은 모임 ID의 평가 결과가 충돌합니다. 최종 파일 하나만 선택해 주세요.',
        files: groupFiles.map((file) => file.name),
      })
      continue
    }
    for (const duplicate of groupFiles.slice(1)) {
      excluded.duplicateFiles++
      issues.push({ label: duplicate.name, reason: groupId + '의 같은 집계 응답이 이미 포함되어 있습니다.' })
    }

    const { status, results } = record
    if (status === 'TECHNICAL_FAILURE') {
      excluded.technicalFailure++
      issues.push({ label: groupId, reason: '기술 실패' })
    } else if (status === 'UNANSWERED') {
      excluded.unanswered++
      issues.push({ label: groupId, reason: '미응답 또는 합의 못함' })
    } else if (results.some((result) => result.provider !== 'kakao')) {
      excluded.estimated++
      issues.push({ label: groupId, reason: '지하철 그래프 추정 모드가 포함된 평가' })
    } else {
      eligibleGroups++
      for (const result of results) {
        if (result.choice === 'YES') yes[result.method]++
      }
    }
  }

  const methods = Object.fromEntries(METHODS.map((method) => [
    method,
    { yes: yes[method], rate: eligibleGroups ? 100 * yes[method] / eligibleGroups : null },
  ]))
  return {
    eligibleGroups,
    methods,
    difference: eligibleGroups ? 100 * (yes.PURPOSE_FIT - yes.MIDPOINT) / eligibleGroups : null,
    goalMet: eligibleGroups
      ? yes.PURPOSE_FIT * 5 >= eligibleGroups * 4 && yes.PURPOSE_FIT > yes.MIDPOINT : null,
    excluded,
    issues,
  }
}

