<script setup>
/**
 * 시작 화면 (W-9.6, DESIGN.md 3장): 베리 그라데이션 바탕에 손글씨 워드마크가 아래에서 떠올라 잠깐 멈췄다가
 * 위로 사라진다 (2초). 브라우저 탭마다 한 번, 움직임 줄이기 설정이면 보이지 않는다.
 */
import { onMounted, ref } from 'vue'

const emit = defineEmits(['done'])
const show = ref(false)

onMounted(() => {
  let seen = false
  try { seen = sessionStorage.getItem('rdv-splash') === '1' } catch { /* 저장 안 돼도 한 번 보여 주고 끝 */ }
  const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches
  if (seen || reduced) {
    emit('done')
    return
  }
  show.value = true
  try { sessionStorage.setItem('rdv-splash', '1') } catch { /* 무시 */ }
  setTimeout(() => { show.value = false; emit('done') }, 2000)
})
</script>

<template>
  <Transition name="splash">
    <div v-if="show" class="splash" role="presentation">
      <div class="splash__inner">
        <p class="splash__mark">Rendezvous</p>
        <p class="splash__tag">모두에게 공평한 약속 장소</p>
      </div>
    </div>
  </Transition>
</template>

<style scoped>
.splash { position: fixed; inset: 0; z-index: 100; display: grid; place-items: center; background: var(--gradient-splash); color: #fff; }
.splash__inner { text-align: center; }
.splash__mark { margin: 0; font-family: var(--font-wordmark); font-size: 48px; line-height: 1.3; animation: rise 2s cubic-bezier(.2,.8,.2,1) forwards; }
.splash__tag { margin: 8px 0 0; font-size: 15px; font-weight: 600; opacity: 0; animation: fadeup 2s cubic-bezier(.2,.8,.2,1) forwards; }
@keyframes rise { 0% { transform: translateY(48px); opacity: 0; } 30% { transform: none; opacity: 1; } 78% { transform: translateY(-4px); opacity: 1; } 100% { transform: translateY(-56px); opacity: 0; } }
@keyframes fadeup { 0%, 15% { transform: translateY(24px); opacity: 0; } 40% { transform: none; opacity: .9; } 78% { opacity: .9; } 100% { opacity: 0; transform: translateY(-30px); } }
.splash-leave-active { transition: opacity .25s; }
.splash-leave-to { opacity: 0; }
</style>
