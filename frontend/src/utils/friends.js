/** 친구 목록 정렬 (12-22 상윤). 같으면 이름순. 만난 적 없는 친구는 최근 만난순에서 맨 뒤. */
export const FRIEND_SORTS = [
  { value: 'name', label: '이름순' },
  { value: 'recent', label: '최근 만난순' },
  { value: 'met', label: '많이 만난순' },
]

const byName = (a, b) => a.nickname.localeCompare(b.nickname, 'ko')
const COMPARE = {
  name: byName,
  recent: (a, b) => (b.lastMet ?? '').localeCompare(a.lastMet ?? '') || byName(a, b),
  met: (a, b) => b.met - a.met || byName(a, b),
}

export function sortFriends(friends, sort) {
  return [...friends].sort(COMPARE[sort] ?? byName)
}
