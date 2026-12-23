/**
 * 모임 목적 화면 표시 (이름은 서버 /api/prototype/purposes 의 label 을 쓴다).
 * 목적이 8개로 늘어 두 묶음으로 나눠 보여 준다 (D-58). 묶음에 없는 새 목적은 "그 밖의 목적"으로.
 */
// "AI에게 말하기"(직접 입력)는 화면에서만 쓰며, 해석이 어려울 때는 친목 목적을 기준으로 삼는다.
export const OTHER_PURPOSE = '__OTHER__'
export const OTHER_PURPOSE_LABEL = 'AI에게 말하기'
export const OTHER_PURPOSE_FALLBACK = 'SOCIAL_GENERAL'

export const PURPOSE_HINT = {
  SOCIAL_GENERAL: '밥, 술, 카페 두루',
  DINING_MEAL: '식사가 중심',
  DRINKING_GENERAL: '술자리, 2차까지',
  CAFE_TALK: '카페에서 오래 이야기',
  HOBBY_KARAOKE: '노래방, 오락실, PC방',
  HOBBY_BOARDGAME: '보드게임카페, 방탈출',
  SPORTS_INDOOR: '볼링, 당구, 탁구 등',
  STUDY_GROUP: '스터디카페, 조용한 카페',
}

export const PURPOSE_GROUPS = [
  { key: 'eat', title: '먹고 마시기', codes: ['DINING_MEAL', 'DRINKING_GENERAL', 'CAFE_TALK', 'SOCIAL_GENERAL'] },
  { key: 'do', title: '함께 하기', codes: ['HOBBY_KARAOKE', 'HOBBY_BOARDGAME', 'SPORTS_INDOOR', 'STUDY_GROUP'] },
]

/** 서버 목적 목록 → [{ key, title, options[{value,label,hint}] }] (빈 묶음은 뺀다) */
export function groupPurposes(purposes) {
  const byCode = Object.fromEntries(purposes.map((p) => [p.code, p]))
  const option = (p) => ({ value: p.code, label: p.label, hint: PURPOSE_HINT[p.code] })
  const known = new Set(PURPOSE_GROUPS.flatMap((g) => g.codes))
  const groups = PURPOSE_GROUPS.map((g) => ({
    key: g.key,
    title: g.title,
    options: g.codes.filter((c) => byCode[c]).map((c) => option(byCode[c])),
  }))
  const rest = purposes.filter((p) => !known.has(p.code)).map(option)
  if (rest.length) groups.push({ key: 'other', title: '그 밖의 목적', options: rest })
  return groups.filter((g) => g.options.length)
}
