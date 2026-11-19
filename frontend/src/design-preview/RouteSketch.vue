<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { candidates, origins } from './scenario.js'

const props = defineProps({ selected: Number, person: Number })
const emit = defineEmits(['pick'])
const canvas = ref(null)
let observer

function draw() {
  const element = canvas.value
  const width = element.clientWidth
  const height = element.clientHeight
  if (!width || !height) return
  const ratio = Math.min(window.devicePixelRatio, 2)
  element.width = width * ratio
  element.height = height * ratio
  const ctx = element.getContext('2d')
  ctx.scale(ratio, ratio)
  ctx.fillStyle = '#e9eee5'
  ctx.fillRect(0, 0, width, height)

  const project = ([x, y]) => [x * width / 100, y * height / 100]
  function line(points, color, size, dash = []) {
    ctx.beginPath()
    for (const [i, point] of points.entries()) {
      const [x, y] = project(point)
      if (i) ctx.lineTo(x, y)
      else ctx.moveTo(x, y)
    }
    ctx.strokeStyle = color
    ctx.lineWidth = size
    ctx.lineJoin = 'round'
    ctx.lineCap = 'round'
    ctx.setLineDash(dash)
    ctx.stroke()
    ctx.setLineDash([])
  }
  for (let n = -15; n < 110; n += 4) {
    line([[n - 10, 0], [n, 31], [n + 8, 58], [n + 1, 100]], '#faf9f4', n % 3 === 0 ? 4 : 2)
    line([[0, n + 5], [29, n - 3], [54, n + 3], [77, n - 5], [100, n]], '#fbfaf6', n % 2 === 0 ? 3 : 2)
  }
  line([[-5, 83], [14, 74], [27, 68], [40, 69], [53, 73], [68, 66], [80, 58], [105, 65]], '#b7d6e8', Math.max(19, height * .055))
  const labels = [['마포구', 24, 34], ['용산구', 44, 58], ['성동구', 80, 23], ['동작구', 39, 84], ['한강', 82, 69]]
  ctx.fillStyle = '#52676a'
  ctx.font = '600 11px system-ui'
  for (const [label, x, y] of labels) ctx.fillText(label, ...project([x, y]))

  const point = candidates[props.selected].point
  const order = props.person < 0 ? [0, 1, 2] : [0, 1, 2].filter((i) => i !== props.person).concat(props.person)
  for (const i of order) {
    const origin = origins[i]
    const active = props.person < 0 || props.person === i
    const route = [origin.map, origin.bend, [point[0], origin.bend[1]], point]
    const dash = candidates[props.selected].modes[i].includes('버스') ? [5, 4] : []
    ctx.globalAlpha = active ? 1 : .24
    line(route, '#fff', active ? 8 : 5)
    line(route, origin.color, active ? 4 : 3, dash)
    const [x, y] = project(origin.map)
    ctx.beginPath()
    ctx.arc(x, y, 6, 0, 2 * Math.PI)
    ctx.fillStyle = origin.color
    ctx.fill()
    ctx.strokeStyle = '#fff'
    ctx.lineWidth = 2
    ctx.stroke()
  }
  ctx.globalAlpha = 1
}

onMounted(() => {
  observer = new ResizeObserver(draw)
  observer.observe(canvas.value)
  draw()
})
onBeforeUnmount(() => observer?.disconnect())
watch(() => [props.selected, props.person], draw)
</script>

<template>
  <div class="sketch" aria-label="모임 후보와 예시 이동 경로">
    <canvas ref="canvas" aria-hidden="true"></canvas>
    <button v-for="(candidate, i) in candidates" :key="candidate.name" class="map-pin"
      type="button" :class="{ 'map-pin--on': i === selected }" :aria-pressed="i === selected"
      :style="{ left: candidate.point[0] + '%', top: candidate.point[1] + '%' }"
      @click="emit('pick', i)">{{ candidate.name }}</button>
    <span class="map-caption">경로 예시 · 지도 축척 없음</span>
  </div>
</template>
