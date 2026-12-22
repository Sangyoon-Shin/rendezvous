/**
 * 지도·이동 흐름 그래프가 함께 쓰는 색.
 * - 수단 색: 선 안쪽 (지하철 파랑, 버스 초록, 도보 회색 점선)
 * - 사람 색: 지도에서 그 사람의 경로 선 전체와 출발 표시 (12-19 개편: 수단 구분 없이 사람마다 한 색 선).
 *   서로 잘 구분되는 선명한 색 순서.
 */
export const MODE_STYLES = {
  SUBWAY: { label: '지하철', color: '#3b6fd8', dashed: false },
  BUS: { label: '버스', color: '#2f9e6a', dashed: false },
  WALKING: { label: '도보', color: '#8a8f98', dashed: true },
  BUS_AND_SUBWAY: { label: '버스, 지하철', color: '#6b7cc4', dashed: false },
  UNKNOWN: { label: '수단 미확인', color: '#6b7280', dashed: false },
}

export const modeStyle = (mode) => MODE_STYLES[mode] ?? MODE_STYLES.UNKNOWN

export const PERSON_COLORS = ['#ff4f9a', '#f97316', '#3b82f6', '#8b5cf6', '#10b981', '#f59e0b', '#14b8a6', '#ef4444']

export const personColor = (index) => PERSON_COLORS[index % PERSON_COLORS.length]
