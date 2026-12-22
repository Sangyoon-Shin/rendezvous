export const concepts = [
  { id: 'map', name: '지도 탐색형', title: '지도에서 고르는 저녁 약속' },
  { id: 'guide', name: '동네 가이드형', title: '오늘 저녁, 어디에서 만날까요?' },
  { id: 'compare', name: '한눈에 비교형', title: '우리 모임에 맞는 한 곳' },
]

export const origins = [
  { name: '민지', station: '홍대입구', color: '#2157bd', map: [13, 47], bend: [35, 44] },
  { name: '준호', station: '왕십리', color: '#a03959', map: [87, 38], bend: [71, 33] },
  { name: '서연', station: '사당', color: '#087c65', map: [62, 83], bend: [57, 64] },
]

export const candidates = [
  {
    name: '종각', district: '종로구', lines: '1호선', strength: '여러 메뉴를 두고 고르기 좋아요',
    detail: '한식, 중식, 일식이 모여 있어 메뉴 취향이 달라도 후보를 고르기 쉬워요.',
    tradeoff: '왕십리 출발은 환승이 필요해요.',
    evidence: '음식점 업종 32종', places: ['한식집', '중식당', '일식집'],
    point: [47, 32], minutes: [23, 20, 25], transfers: [1, 1, 1],
    modes: ['지하철', '지하철', '지하철'],
  },
  {
    name: '충무로', district: '중구', lines: '3, 4호선', strength: '역 가까이서 바로 모일 수 있어요',
    detail: '역에서 주요 음식점 거리까지 도보 약 2분으로, 모인 뒤 이동이 짧아요.',
    tradeoff: '식사 선택지는 종각보다 적어요.',
    evidence: '역에서 음식점 거리까지 도보 약 2분', places: ['냉면집', '구이집', '한식당'],
    point: [56, 49], minutes: [27, 15, 25], transfers: [1, 1, 0],
    modes: ['지하철', '지하철', '지하철'],
  },
  {
    name: '혜화', district: '종로구', lines: '4호선', strength: '식사 뒤 카페를 들르기 좋아요',
    detail: '음식점 거리에서 카페까지 가깝고, 식사와 후식을 한 동네에서 해결할 수 있어요.',
    tradeoff: '홍대입구에서 출발하면 세 후보 중 가장 오래 걸려요.',
    evidence: '음식점 거리 도보 약 5분 내 카페 18곳', places: ['양식당', '분식집', '디저트 카페'],
    point: [62, 18], minutes: [34, 24, 31], transfers: [1, 1, 0],
    modes: ['지하철', '버스 + 도보', '지하철'],
  },
]
