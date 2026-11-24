/**
 * 지도·이동 흐름 그래프가 함께 쓰는 색.
 * - 수단 색: 선 안쪽 (지하철 파랑, 버스 초록, 도보 회색 점선)
 * - 사람 색: 선 바깥 테두리와 출발 표시. 수단 색(파랑·초록·회색)과 헷갈리지 않는 계열만 쓴다.
 */
export const MODE_STYLES = {
  SUBWAY: { label: '지하철', color: '#3b6fd8', dashed: false },
  BUS: { label: '버스', color: '#2f9e6a', dashed: false },
  WALKING: { label: '도보', color: '#8a8f98', dashed: true },
  BUS_AND_SUBWAY: { label: '버스·지하철', color: '#6b7cc4', dashed: false },
  UNKNOWN: { label: '수단 미확인', color: '#6b7280', dashed: false },
}

export const modeStyle = (mode) => MODE_STYLES[mode] ?? MODE_STYLES.UNKNOWN

export const PERSON_COLORS = ['#e11d48', '#d97706', '#7c3aed', '#db2777', '#ea580c', '#92400e', '#a21caf', '#0f766e']

export const personColor = (index) => PERSON_COLORS[index % PERSON_COLORS.length]
