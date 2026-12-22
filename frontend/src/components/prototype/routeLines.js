/**
 * 지도에 긋는 경로 선 계산 (12-22 상윤). 지도 SDK 없이 좌표만 다룬다.
 * 사람마다 내린 역까지는 자기 색 선, 역에서 만날 곳까지 걷는 길은 같은 역끼리 하나로 합친다 (여러 줄이 겹쳐 뭉개지지 않게).
 */
export function metersBetween(a, b) {
  const y = (b.lat - a.lat) * 111000
  const x = (b.lng - a.lng) * 111000 * Math.cos((a.lat * Math.PI) / 180)
  return Math.hypot(x, y)
}

/**
 * 마지막 도보를 떼어 낸다. 걷기만 하는 경로는 그대로 둔다.
 * @param legs [{ mode, points }] 좌표가 두 개 이상인 구간만
 * @returns {{ legs: Array, end: object|null, walk: Array }} end = 내린 자리, walk = 거기서 걷는 길
 */
export function splitArrival(legs) {
  const last = legs[legs.length - 1]
  if (!last) return { legs, end: null, walk: [] }
  if (last.mode !== 'WALKING') return { legs, end: last.points[last.points.length - 1], walk: [] }
  if (legs.length === 1) return { legs, end: null, walk: [] }
  return { legs: legs.slice(0, -1), end: last.points[0], walk: last.points }
}

/**
 * 내린 자리가 가까운(기본 60m) 사람끼리 묶는다. 걷는 길은 가장 자세한 것 하나.
 * @param arrivals [{ nickname, end, walk }]
 */
export function groupArrivals(arrivals, destination, within = 60) {
  const groups = []
  for (const { nickname, end, walk } of arrivals) {
    let group = groups.find((g) => metersBetween(g.end, end) <= within)
    if (!group) groups.push(group = { end, walk: [], nicknames: [] })
    group.nicknames.push(nickname)
    if (walk.length > group.walk.length) group.walk = walk
  }
  return groups.map((g) => ({
    end: g.end,
    nicknames: g.nicknames,
    walk: metersBetween(g.end, destination) <= 30 ? [] : [g.end, ...g.walk.slice(1, -1), destination],
  }))
}

/**
 * 선을 옆으로 비켜 그리되, 끝나는 자리에서는 taper(m) 앞에서부터 제자리로 모은다.
 * @param snap { start, end } 그 끝을 제자리에 맞출지
 */
export function shiftPath(points, meters, taper, snap = {}) {
  const move = (p) => ({ lat: p.lat - meters / 111000, lng: p.lng + meters / (111000 * Math.cos((p.lat * Math.PI) / 180)) })
  const out = points.map(move)
  if (snap.end) out.splice(-1, 1, ...landing(points[points.length - 2], points[points.length - 1], move, taper))
  if (snap.start) out.splice(0, 1, ...landing(points[1], points[0], move, taper).reverse())
  return out
}

function landing(from, to, move, taper) {
  const length = metersBetween(from, to)
  if (length <= taper) return [to]
  const t = 1 - taper / length
  return [move({ lat: from.lat + (to.lat - from.lat) * t, lng: from.lng + (to.lng - from.lng) * t }), to]
}
