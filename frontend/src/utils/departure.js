import { hourLabel } from './schedule.js'

/**
 * 출발 · 귀가 표시와 내 모임 나눔 (specs/006-departure-time). 서버 계산 값을 보여 주기만 한다.
 */

/** { time, dayOffset } → "17:10" · "전날 23:30" · "다음 날 00:40" */
export function clockLabel(c) {
  if (!c) return ''
  if (c.dayOffset < 0) return '전날 ' + c.time
  if (c.dayOffset > 0) return '다음 날 ' + c.time
  return c.time
}

/** 화면용: "17:30" → "오후 5시 30분" (다른 시간 표기와 같게) */
export function clockText(c) {
  return clockLabel(c).replace(/\d{2}:\d{2}/, (t) => hourLabel(t))
}

/** 귀가 마감 고르기: "00:00" ~ "23:30" 30분 단위. 저녁 약속이 많아 18:00 부터 먼저, 새벽은 뒤에 둔다 */
export function homeByOptions() {
  const all = []
  for (let m = 0; m < 24 * 60; m += 30) {
    all.push(`${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`)
  }
  const evening = all.filter((t) => t >= '18:00')
  const night = all.filter((t) => t < '06:00').map((t) => t)
  const day = all.filter((t) => t >= '06:00' && t < '18:00')
  return [...evening, ...night, ...day]
}

/** 한 사람 줄의 귀가 문장. homeStatus: NONE · OK · LATE */
export function homeText(row) {
  if (!row?.homeArrival) return ''
  const arrive = '집 도착 ' + clockLabel(row.homeArrival)
  if (row.homeStatus === 'OK') return `${arrive}, 마감 ${row.homeBy} 안`
  if (row.homeStatus === 'LATE') return `${arrive}, 마감 ${row.homeBy}보다 ${row.lateMinutes}분 늦어요`
  return arrive
}

/**
 * 내 모임 나눔 (FR-015 · FR-016). today = "YYYY-MM-DD"(서울).
 * 다가오는 = 약속 날짜 ≥ 오늘 (이른 순), 지난 = < 오늘 (최근 순), 정하는 중 = 시간 없음 (서버 순서 = 최근 만든 순)
 */
export function groupMeetings(list, today) {
  const key = (m) => m.timeDate + ' ' + (m.timeStart ?? '')
  const upcoming = list.filter((m) => m.timeDate && m.timeDate >= today).sort((a, b) => key(a).localeCompare(key(b)))
  const past = list.filter((m) => m.timeDate && m.timeDate < today).sort((a, b) => key(b).localeCompare(key(a)))
  const deciding = list.filter((m) => !m.timeDate)
  return { upcoming, deciding, past }
}
