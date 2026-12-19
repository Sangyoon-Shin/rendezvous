/**
 * 수도권 지하철 노선 색 · 짧은 이름 (12-19 개편: 출발역 검색 결과에 노선 배지).
 * 색은 각 운영사 공식 노선색. 모르는 노선은 회색.
 */
const LINES = {
  '1호선': '#0052a4', '2호선': '#00a84d', '3호선': '#ef7c1c', '4호선': '#00a5de', '5호선': '#996cac',
  '6호선': '#cd7c2f', '7호선': '#747f00', '8호선': '#e6186c', '9호선': '#bdb092',
  신분당선: '#d4003b', 경의중앙선: '#77c4a3', 공항철도: '#0090d2', 수인분당선: '#fabe00', 경춘선: '#0c8e72',
  우이신설선: '#b0ce18', 신림선: '#6789ca', 서해선: '#8fc31f', 김포골드라인: '#a17800', 인천1호선: '#7ca8d5',
  인천2호선: '#ed8b00', 의정부경전철: '#fda600', 용인경전철: '#509f22', 에버라인: '#509f22', 경강선: '#0054a6',
  'GTX-A': '#9a6292',
}

/** "2호선 · 신분당선" → [{ name, short, color }] */
export function parseLines(detail) {
  return String(detail ?? '').split(/\s*[·,]\s*/).filter(Boolean).map((name) => {
    const n = name.trim()
    const num = /^(\d)호선$/.exec(n)
    return {
      name: n,
      short: num ? num[1] : n.replace(/(선|철도)$/, '').replace('인천', '인천 '),
      color: LINES[n] ?? '#8a8f98',
      round: Boolean(num),
    }
  })
}
