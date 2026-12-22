import { http } from './http'

/**
 * 친구 · 그룹 · 초대 API (specs/002-friends plan "API"). 친구는 회원 번호가 아니라 친구 코드로 가리킨다.
 * 로그인 세션 쿠키로 부르고, 변경 요청의 CSRF 헤더는 axios 가 붙인다.
 */

/** { code, friends[{code, nickname, groups[ids], met, favorite, lastMet}], received[{code, nickname}], sent[...], groups[{id, name, count}] } */
export async function fetchFriends() {
  const { data } = await http.get('/api/me/friends')
  return data
}

/** → { status: 'REQUESTED' | 'FRIENDS', person: {code, nickname} } */
export async function requestFriend(code) {
  const { data } = await http.post('/api/me/friends/requests', { code })
  return data
}

export async function acceptFriend(code) {
  const { data } = await http.post(`/api/me/friends/requests/${encodeURIComponent(code)}/accept`)
  return data
}

/** 받은 요청 거절 또는 보낸 요청 취소 */
export async function dropFriendRequest(code) {
  await http.delete(`/api/me/friends/requests/${encodeURIComponent(code)}`)
}

export async function unfriend(code) {
  await http.delete(`/api/me/friends/${encodeURIComponent(code)}`)
}

/** 즐겨찾기 켜기 · 끄기 (그룹 · 순위와 따로, 나만 봄) */
export async function setFavorite(code, favorite) {
  await http.put(`/api/me/friends/${encodeURIComponent(code)}/favorite`, { favorite })
}

export async function setFriendGroups(code, groupIds) {
  await http.put(`/api/me/friends/${encodeURIComponent(code)}/groups`, { groupIds })
}

/** 그 친구와 함께한 확정 모임, 최근 날짜부터 → [{ title, purposeLabel, date, start, place, with[{nickname, code}], shareToken }] */
export async function fetchSharedMeetings(code) {
  const { data } = await http.get(`/api/me/friends/${encodeURIComponent(code)}/meetings`)
  return data
}

/** 그룹에 든 친구를 통째로 바꾼다 */
export async function setGroupMembers(id, codes) {
  await http.put(`/api/me/friends/groups/${id}/members`, { codes })
}

export async function addGroup(name) {
  const { data } = await http.post('/api/me/friends/groups', { name })
  return data
}

export async function renameGroup(id, name) {
  await http.patch(`/api/me/friends/groups/${id}`, { name })
}

export async function deleteGroup(id) {
  await http.delete(`/api/me/friends/groups/${id}`)
}

/** 방장이 친구를 모임에 초대 → { invited } */
export async function inviteFriends(shareToken, codes, hostToken) {
  const { data } = await http.post(`/api/meetings/${encodeURIComponent(shareToken)}/invites`, { codes },
    hostToken ? { headers: { Authorization: `Bearer ${hostToken}` } } : undefined)
  return data
}
