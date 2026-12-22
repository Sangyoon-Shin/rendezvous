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

/** 고를 수 있는 시각 목록 [{ value: "HH:mm", label: "오후 6시" }]. 시작은 00:00 ~ 23:30, 끝은 00:30 ~ 24:00 */
export function timeOptions(kind) {
  const out = []
  const from = kind === 'end' ? SLOT : 0
  const to = kind === 'end' ? 24 * 60 : 24 * 60 - SLOT
  for (let t = from; t <= to; t += SLOT) out.push({ value: toTime(t), label: hourLabel(t) })
  return out
}

/** 시작 시각을 바꿨을 때 맞춰 줄 끝 시각: 2시간 뒤, 자정을 넘으면 24:00 */
export function defaultEnd(start) {
  return toTime(Math.min(toMinutes(start) + 120, 24 * 60))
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

/** "2026-12-19" → "12월 19일 토요일" (정해진 약속처럼 크게 보여 줄 때) */
export function dateLong(iso) {
  const [y, m, d] = iso.split('-').map(Number)
  return `${m}월 ${d}일 ${DAYS[new Date(Date.UTC(y, m - 1, d)).getUTCDay()]}요일`
}

/** "2026-12-19" → "Sat, Dec 19" (약속 티켓) */
export function dateEn(iso) {
  const [y, m, d] = iso.split('-').map(Number)
  return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString('en-US', { timeZone: 'UTC', weekday: 'short', month: 'short', day: 'numeric' })
}

/** "18:30" → "6:30 PM", 정각은 "6 PM" (약속 티켓) */
export function timeEn(hhmm) {
  const t = toMinutes(hhmm)
  const h = Math.floor(t / 60)
  return `${h % 12 || 12}${t % 60 ? ':' + String(t % 60).padStart(2, '0') : ''} ${h % 24 < 12 ? 'AM' : 'PM'}`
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

/** 모두 되는 시간 덩어리 [{ date, from(칸 번호), len(칸 수) }] */
export function allBlocks(schedule) {
  const total = schedule?.participants?.length ?? 0
  const out = []
  if (!total) return out
  for (const day of schedule.grid?.days ?? []) {
    let last = null
    day.slots.forEach((s, i) => {
      if (s.available.length !== total) last = null
      else if (last) last.len++
      else out.push((last = { date: day.date, from: i, len: 1 }))
    })
  }
  return out
}

const pad = (n) => String(n).padStart(2, '0')
/**
 * 약속까지 남은 시간 (한국 시간). dday 는 날짜 기준, left 는 시작 시각까지 초 단위.
 * @returns {{ dday: string, left: string }} { "D-4", "4일 06:39:12" } · 당일 { "D-DAY", "03:10:05" } · 시작 뒤 left 는 ""
 */
export function countdown(date, start, now = new Date()) {
  const days = Math.round((Date.parse(date) - Date.parse(todaySeoul(now))) / 86400000)
  const dday = days > 0 ? `D-${days}` : days === 0 ? 'D-DAY' : `D+${-days}`
  const sec = Math.floor((Date.parse(`${date}T${start || '00:00'}:00+09:00`) - now.getTime()) / 1000)
  if (!start || sec <= 0) return { dday, left: '' }
  const d = Math.floor(sec / 86400)
  const clock = [Math.floor(sec / 3600) % 24, Math.floor(sec / 60) % 60, sec % 60].map(pad).join(':')
  return { dday, left: d ? `${d}일 ${clock}` : clock }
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

/** 1080 · "18:00" → "오후 6시", "18:30" → "오후 6시 30분", 0 → "자정", 1440 → "밤 12시", 720 → "낮 12시" (12-21: 딱딱한 24시 표기 대신) */
export function hourLabel(t) {
  const m = typeof t === 'number' ? t : toMinutes(t)
  if (m === 0) return '자정'
  if (m === 24 * 60) return '밤 12시'
  const h = Math.floor(m / 60)
  const min = m % 60
  const base = h === 12 ? '낮 12시' : h < 12 ? `오전 ${h}시` : `오후 ${h - 12}시`
  return min ? `${base} ${min}분` : base
}

/** { start, end } "HH:mm" → "오후 6시 ~ 10시" (같은 오전 · 오후면 뒤쪽 앞말을 줄인다) */
export function rangeLabel(r) {
  const a = hourLabel(r.start)
  const b = hourLabel(r.end)
  const pa = a.split(' ')[0]
  return b.startsWith(pa + ' ') && !b.startsWith('낮') ? `${a} ~ ${b.slice(pa.length + 1)}` : `${a} ~ ${b}`
}

/**
 * 가장 많이 겹치는 후보 시간 n개 (12-21 상윤: 방장이 표에서 다시 끌지 않고 셋 중 하나를 고르게).
 * 날짜마다 "k명 이상 되는 이어진 칸"을 k = 전원 → 절반까지 모아, 사람 수 많은 순 → 긴 순(4시간까지 같게) → 날짜 · 시각 순.
 * 1시간 넘는 구간을 먼저 쓰고, 같은 날짜에서 겹치는 구간은 하나만. 반환 [{ date, start, end, count, total, missing[] }]
 * schedule.grid.days[{ date, slots[{ start, available[ids] }] }], schedule.participants[{ id }]
 */
export function topTimeCandidates(schedule, n = 3) {
  const total = schedule?.participants?.length ?? 0
  const days = schedule?.grid?.days ?? []
  if (!total || !days.length) return []
  const runs = []
  for (const day of days) {
    for (let k = total; k >= Math.max(1, Math.ceil(total / 2)); k--) {
      let from = null
      const close = (i) => {
        if (from === null) return
        const slots = day.slots.slice(from, i)
        const count = Math.min(...slots.map((s) => s.available.length))
        const common = slots.map((s) => new Set(s.available)).reduce((a, b) => new Set([...a].filter((x) => b.has(x))))
        runs.push({ date: day.date, start: slots[0].start, end: toTime(toMinutes(slots.at(-1).start) + SLOT), count, total,
          minutes: slots.length * SLOT, ids: [...common] })
        from = null
      }
      day.slots.forEach((s, i) => {
        if (s.available.length >= k) { if (from === null) from = i } else close(i)
      })
      close(day.slots.length)
    }
  }
  const score = (a, b) => (b.count - a.count) || (Math.min(b.minutes, 240) - Math.min(a.minutes, 240))
    || a.date.localeCompare(b.date) || toMinutes(a.start) - toMinutes(b.start)
  const overlaps = (a, b) => a.date === b.date && toMinutes(a.start) < toMinutes(b.end) && toMinutes(b.start) < toMinutes(a.end)
  const pick = []
  for (const pool of [runs.filter((r) => r.minutes >= 60), runs]) {
    for (const r of [...pool].sort(score)) {
      if (pick.length >= n) break
      if (!pick.some((p) => overlaps(p, r))) pick.push(r)
    }
  }
  const everyone = schedule.participants.map((p) => p.id)
  return pick.sort(score).map(({ ids, minutes, ...r }) => ({ ...r, missing: everyone.filter((id) => !ids.includes(id)) }))
}

/**
 * 티켓에 쓰는 남은 시간 (한국 시간). days = 달력 날짜 차이(D-day), 시간은 하루를 넘어도 이어서 센다 (D-3 이면 74시간).
 * state: before(아직) | now(만나는 중) | past(지남)
 */
export function timeLeft({ date, start, end }, now = new Date()) {
  const at = (hhmm) => Date.parse(`${date}T00:00:00+09:00`) + toMinutes(hhmm) * 60000
  const sec = Math.max(0, Math.ceil((at(start) - now.getTime()) / 1000))
  return {
    days: Math.round((Date.parse(date) - Date.parse(todaySeoul(now))) / 86400000),
    state: sec > 0 ? 'before' : now.getTime() < at(end) ? 'now' : 'past',
    hours: pad(Math.floor(sec / 3600)),
    minutes: pad(Math.floor(sec / 60) % 60),
    seconds: pad(sec % 60),
  }
}
