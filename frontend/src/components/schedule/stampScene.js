/**
 * 랑이가 붓으로 글씨를 쓰고, 도장을 안고 다시 날아와 찍고 티켓 위에 올라서는 장면 (12-22 상윤, 약 6.5초).
 * 랑이의 원래 자리는 티켓 위(다 끝난 모습)이고, 장면은 거기서 거꾸로 잰 위치로 움직인다. 끝나면 애니메이션을 모두 지워 원래 모습만 남긴다.
 * @param parts { actor, spot, body, print, cast, puffs } 화면 요소. spot = 도장이 찍힐 네모
 * @returns {{ done: Promise<boolean>, stop: Function }} done = 끝까지 갔으면 true
 */
const DURATION = 2900
const DELAY = 450
const HIT = 0.42
const LIFT = 0.66

// 글씨 쓰기: 글자가 많든 적든 같은 시간에 끝나야 도장과 폭죽 시각이 맞는다
const WRITE = 2400
const COME = 300
const LEAVE = 620
const STAMP_DELAY = DELAY + WRITE + LEAVE - 100

/** 장면이 시작되고 도장이 티켓에 닿기까지 (초). 폭죽을 여기에 맞춘다 */
export const HIT_SECONDS = (STAMP_DELAY + DURATION * HIT) / 1000

/** 애니메이션 묶음. 끝나면 모두 지워 원래 모습만 남긴다 */
function finish(running) {
  const stop = () => running.forEach((a) => a.cancel())
  return { stop, done: Promise.all(running.map((a) => a.finished)).then(() => { stop(); return true }, () => false) }
}

/** 붓 든 랑이가 글씨를 쓰고(playWriting) 이어서 도장을 찍는다(playStamp) */
export function playTicket(parts) {
  const writing = playWriting(parts)
  const stamp = playStamp(parts, STAMP_DELAY)
  const stop = () => { writing.stop(); stamp.stop() }
  // 쓴 글씨는 도장까지 끝난 뒤 함께 정리한다
  return { stop, done: stamp.done.then((ok) => { stop(); return ok }) }
}

/**
 * 글씨를 왼쪽부터 드러내고 붓끝을 드러나는 자리에 맞춰 움직인다 (12-22 상윤).
 * @param parts { stage, writer, lines } lines = 쓰는 순서대로 놓인 글자 요소. writer 는 transform-origin 이 붓끝
 */
function playWriting({ stage, writer, lines }) {
  const origin = stage.getBoundingClientRect()
  const [tipX, tipY] = getComputedStyle(writer).transformOrigin.split(' ').map(parseFloat)
  const HOP = 85
  const strokes = lines.map((el) => {
    const range = document.createRange()
    range.selectNodeContents(el)
    const text = range.getBoundingClientRect()
    const box = el.getBoundingClientRect()
    return { el, text, box, weight: 60 + text.width * (el.tagName === 'DT' ? 0.8 : 1.5) }
  })
  const unit = (WRITE - HOP * (strokes.length - 1)) / strokes.reduce((sum, s) => sum + s.weight, 0)
  const total = COME + WRITE + LEAVE
  const running = []
  const frames = []
  const put = (ms, x, y, turn = 0, opacity = 1, easing = 'linear', size = 1) => frames.push({
    offset: ms / total, opacity, easing,
    transform: `translate(${x - origin.left - tipX}px, ${y - origin.top - tipY}px) rotate(${turn}deg) scale(${size})`,
  })

  let clock = COME
  strokes.forEach(({ el, text, box, weight }, i) => {
    const time = weight * unit
    const middle = text.top + text.height * 0.62
    if (!i) put(0, text.left - 30, middle - 130, -14, 0, 'cubic-bezier(.2,.7,.4,1)')
    // 글자를 따라 위아래로 까딱인다
    const steps = Math.max(2, Math.round(text.width / (text.height * 0.42)))
    for (let k = 0; k <= steps; k++) {
      const wave = k === 0 || k === steps ? 0 : k % 2 ? -1 : 1
      put(clock + (time * k) / steps, text.left + (text.width * k) / steps, middle + wave * text.height * 0.2, wave * 4)
    }
    running.push(el.animate([
      { clipPath: `inset(-10px ${box.right - text.left + 10}px -14px -10px)` },
      { clipPath: `inset(-10px ${box.right - text.right - 10}px -14px -10px)` },
    ], { duration: time, delay: DELAY + clock - COME, fill: 'both' }))
    clock += time
    const next = strokes[i + 1]
    if (next) put(clock + HOP / 2, (text.right + next.text.left) / 2, Math.min(middle, next.text.top + next.text.height * 0.62) - 14, 8)
    else {
      // 다 썼다: 폴짝 뛰며 뿌듯해하고 위로 사라진다
      put(clock + 90, text.right + 4, middle + 4, -4, 1, 'ease-out', 0.95)
      put(clock + 230, text.right + 6, middle - 26, 9, 1, 'ease-in', 1.08)
      put(clock + 360, text.right + 6, middle, 0, 1, 'cubic-bezier(.5,0,.9,.4)')
      put(total, text.right + 20, middle - 280, -12, 0)
    }
    clock += HOP
  })
  running.push(writer.animate(frames, { duration: total, delay: DELAY - COME, fill: 'both' }))
  const done = (COME + WRITE) / total
  for (const el of writer.querySelectorAll('[data-mood]')) {
    const proud = el.dataset.mood === 'proud' ? 1 : 0
    running.push(el.animate(
      [{ offset: 0, opacity: 1 - proud, easing: 'steps(1)' }, { offset: done, opacity: proud }, { offset: 1, opacity: proud }],
      { duration: total, delay: DELAY - COME, fill: 'both' }))
  }
  return finish(running)
}

function playStamp({ actor, spot, body, print, cast, puffs }, delay) {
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
  face('joy', 0.62, 0.88)
  face('wink', 0.88, 1)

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

  return finish(running)
}
