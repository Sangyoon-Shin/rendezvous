/**
 * 랑이가 날아와 티켓에 도장을 찍고 티켓 위에 올라서는 장면 (12-22 상윤, 약 3초).
 * 랑이의 원래 자리는 티켓 위(다 끝난 모습)이고, 장면은 거기서 거꾸로 잰 위치로 움직인다. 끝나면 애니메이션을 모두 지워 원래 모습만 남긴다.
 * @param parts { actor, spot, body, print, cast, puffs } 화면 요소. spot = 도장이 찍힐 네모
 * @returns {{ done: Promise<boolean>, stop: Function }} done = 끝까지 갔으면 true
 */
const DURATION = 2900
const DELAY = 450
const HIT = 0.42
const LIFT = 0.66

/** 장면이 시작되고 도장이 티켓에 닿기까지 (초). 폭죽을 여기에 맞춘다 */
export const HIT_SECONDS = (DELAY + DURATION * HIT) / 1000

export function playStamp({ actor, spot, body, print, cast, puffs }, delay = DELAY) {
  const seat = { w: actor.offsetWidth, h: actor.offsetHeight }
  const size = spot.offsetWidth
  // 도장을 찍을 때의 크기는 도장 자국보다 조금 크게
  const grow = (size * 1.16) / seat.w
  const full = { w: seat.w * grow, h: seat.h * grow }
  const drop = spot.offsetTop + size * 1.03 - 0.06 * full.h - (actor.offsetTop + seat.h * 0.94)
  const side = spot.offsetLeft + size / 2 - (actor.offsetLeft + seat.w / 2)
  const running = []
  const go = (el, frames) => running.push(el.animate(frames, { duration: DURATION, delay, fill: 'both' }))

  // x, y 는 찍는 자리에서 벗어난 정도(몸 크기의 %), s 는 찍을 때 대비 크기
  const at = (offset, x, y, s, turn = 0, easing = 'ease-in-out', sy = s, opacity = 1) => ({
    offset, opacity, easing,
    transform: `translate(${side + (x / 100) * full.w}px, ${drop + (y / 100) * full.h}px) rotate(${turn}deg) scale(${s * grow}, ${sy * grow})`,
  })
  const home = (offset, y, sx, sy, turn, easing) => ({
    offset, opacity: 1, easing, transform: `translate(0px, ${y}px) rotate(${turn}deg) scale(${sx}, ${sy})`,
  })
  go(actor, [
    at(0, 0, -200, 1.7, 0, 'cubic-bezier(.2,.7,.4,1)', 1.7, 0), at(0.12, -24, -130, 1.5, -16), at(0.24, 20, -80, 1.3, 12),
    at(0.35, 0, -72, 1.3, 0, 'cubic-bezier(.7,0,1,.5)'), at(HIT, 0, 0, 1, 0, 'ease-out'), at(0.45, 0, 0, 1.09, 0, 'ease-in-out', 0.88),
    at(0.52, 0, 0, 1.03, -3, 'ease-in-out', 0.95), at(0.6, 0, 0, 1.03, 3, 'ease-in-out', 0.95),
    at(LIFT, 0, 0, 1.07, 0, 'cubic-bezier(.2,.8,.4,1)', 0.9),
    home(0.78, -seat.h * 0.45, 1.4, 1.4, -8, 'cubic-bezier(.6,0,.9,.5)'), home(0.88, 0, 1, 1, 0, 'ease-out'),
    home(0.91, 0, 1.1, 0.86, 0, 'ease-out'), home(1, 0, 1, 1, 0, 'linear'),
  ])

  const face = (name, from, to) => {
    const el = actor.querySelector(`[data-face="${name}"]`)
    go(el, [{ offset: 0, opacity: from ? 0 : 1, easing: 'steps(1)' }, ...(from ? [{ offset: from, opacity: 1, easing: 'steps(1)' }] : []),
      ...(to < 1 ? [{ offset: to, opacity: 0 }] : []), { offset: 1, opacity: to < 1 ? 0 : 1 }])
  }
  face('open', 0, HIT - 0.03)
  face('hit', HIT - 0.03, 0.62)
  face('joy', 0.62, 1)

  go(body, [[0, 0, 0, 0], [HIT, 0, 0, 0], [HIT + 0.012, 6, 5, -0.9], [HIT + 0.045, -3, -2, 0.5], [HIT + 0.08, 2, 1, -0.25], [HIT + 0.12, 0, 0, 0], [1, 0, 0, 0]]
    .map(([offset, y, x, z]) => ({ offset, transform: `translateY(${y}px) rotateX(${x}deg) rotate(${z}deg)` })))
  // 도장을 떼는 만큼 아래쪽부터 자국이 드러난다
  go(print, [[0, 100], [LIFT, 100], [0.71, -20], [1, -20]]
    .map(([offset, top]) => ({ offset, clipPath: `inset(${top}% -20% -20% -20%)`, easing: 'cubic-bezier(.2,.8,.4,1)' })))
  go(cast, [[0, 0, 0.3], [0.26, 0.3, 1.5], [HIT, 0.8, 1], [0.64, 0.5, 1], [0.74, 0, 1.4], [1, 0, 1.4]]
    .map(([offset, opacity, s]) => ({ offset, opacity, transform: `scale(${s})` })))
  puffs.forEach((puff, i) => {
    const angle = (i / puffs.length) * Math.PI * 2 + 0.3
    const out = (x, y, s) => `translate(${Math.cos(angle) * size * x}px, ${Math.sin(angle) * size * y}px) scale(${s})`
    go(puff, [
      { offset: 0, opacity: 0, transform: out(0.42, 0.3, 0.4) }, { offset: HIT, opacity: 0, transform: out(0.42, 0.3, 0.4) },
      { offset: HIT + 0.02, opacity: 0.95, easing: 'ease-out', transform: out(0.55, 0.4, 1 + (i % 3) * 0.3) },
      { offset: HIT + 0.2, opacity: 0, transform: out(0.95, 0.62, 0.5) }, { offset: 1, opacity: 0, transform: out(0.95, 0.62, 0.2) },
    ])
  })

  const stop = () => running.forEach((a) => a.cancel())
  return { stop, done: Promise.all(running.map((a) => a.finished)).then(() => { stop(); return true }, () => false) }
}
