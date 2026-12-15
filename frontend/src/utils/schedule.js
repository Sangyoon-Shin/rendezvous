/**
 * 시간 조율 화면 계산 (specs/003-schedule research R11). 서버와 같은 규칙: 30분 단위, 끝은 24:00 까지,
 * 겹치거나 맞닿은 구간은 하나로. 다른 모듈에 의존하지 않아 node 테스트에서 바로 불러온다.
 */
export const SLOT = 30
const DAYS = ['일', '월', '화', '수', '목', '금', '토']

/** "18:30" → 1110 */
export function toMinutes(hhmm) {
  const [h, m] = hhmm.split(':').map(Number)
  return h * 60 + m
}

/** 1110 → "18:30" */
export function toTime(minutes) {
  return `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`
}

/** 고를 수 있는 시각 목록 [{ value: "HH:mm", label }]. 시작은 00:00 ~ 23:30, 끝은 00:30 ~ 24:00 */
export function timeOptions(kind) {
  const out = []
  const from = kind === 'end' ? SLOT : 0
  const to = kind === 'end' ? 24 * 60 : 24 * 60 - SLOT
  for (let t = from; t <= to; t += SLOT) out.push({ value: toTime(t), label: toTime(t) })
  return out
}

/** 겹치거나 맞닿은 구간 합치기 (FR-010). 입력 [{start, end}] "HH:mm" */
export function mergeRanges(ranges) {
  const sorted = ranges.map((r) => [toMinutes(r.start), toMinutes(r.end)]).sort((a, b) => a[0] - b[0] || a[1] - b[1])
  const out = []
  for (const [s, e] of sorted) {
    const last = out[out.length - 1]
    if (last && s <= last[1]) last[1] = Math.max(last[1], e)
    else out.push([s, e])
  }
  return out.map(([s, e]) => ({ start: toTime(s), end: toTime(e) }))
}

/** 구간 하나가 올바른가: 시작 < 끝 */
export function validRange(r) {
  return Boolean(r.start && r.end) && toMinutes(r.start) < toMinutes(r.end)
}

/** "2026-12-19" → "12/19(토)" */
export function dateLabel(iso) {
  const [y, m, d] = iso.split('-').map(Number)
  const day = new Date(Date.UTC(y, m - 1, d)).getUTCDay()
  return `${m}/${d}(${DAYS[day]})`
}

/** "12/19(토) 18:00 ~ 21:00" */
export function timeLabel(t) {
  return t ? `${dateLabel(t.date)} ${t.start} ~ ${t.end}` : ''
}

/** 오늘(한국 시간) "YYYY-MM-DD" */
export function todaySeoul(now = new Date()) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' }).format(now)
}

/** "YYYY-MM-DD" + n 일 */
export function addDays(iso, n) {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(Date.UTC(y, m - 1, d + n)).toISOString().slice(0, 10)
}

/** 히트맵 칸 진하기 0 ~ 4 (가능 인원 / 전체) */
export function heatLevel(available, total) {
  if (!total || !available) return 0
  return Math.max(1, Math.round((available / total) * 4))
}

/**
 * 히트맵에서 고른 두 칸(같은 날짜) → 확정 범위. 끝은 마지막 칸 시작 + 30분 (FR-022)
 * @returns {{date, start, end} | null}
 */
export function pickedRange(a, b) {
  if (!a || !b || a.date !== b.date) return null
  const s = Math.min(toMinutes(a.start), toMinutes(b.start))
  const e = Math.max(toMinutes(a.start), toMinutes(b.start)) + SLOT
  return { date: a.date, start: toTime(s), end: toTime(e) }
}

/** 칠한 칸 시작 시각(분) 목록 → 이어진 구간 [{ start, end }] "HH:mm" (드래그 입력 → 저장 형식) */
export function slotsToRanges(starts) {
  const sorted = [...new Set(starts)].sort((a, b) => a - b)
  const out = []
  for (const s of sorted) {
    const last = out[out.length - 1]
    if (last && last[1] === s) last[1] = s + SLOT
    else out.push([s, s + SLOT])
  }
  return out.map(([s, e]) => ({ start: toTime(s), end: toTime(e) }))
}

/** 구간 [{ start, end }] → 칸 시작 시각(분) 목록 (저장된 응답 → 드래그 표) */
export function rangesToSlots(ranges) {
  const out = []
  for (const r of ranges ?? []) {
    for (let t = toMinutes(r.start); t < toMinutes(r.end); t += SLOT) out.push(t)
  }
  return out
}

/** 표 세로 칸 시작 시각(분) 목록 [from, to) */
export function slotRows(from, to) {
  const out = []
  for (let t = from; t < to; t += SLOT) out.push(t)
  return out
}
