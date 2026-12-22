<script setup>
/**
 * 시작 화면 (W-9.6, 12-19 개편): 오프화이트 바탕에 랑이가 위에서 폴짝 내려앉고, 베리 워드마크가 떠오른 뒤
 * 사라진다 (2초). 브라우저 탭마다 한 번, 움직임 줄이기 설정이면 보이지 않는다.
 */
import { onMounted, ref } from 'vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import { splashShowing } from '@/components/app/introState'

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
  splashShowing.value = true
  try { sessionStorage.setItem('rdv-splash', '1') } catch { /* 무시 */ }
  setTimeout(() => { show.value = false; splashShowing.value = false; emit('done') }, 2000)
})
</script>

<template>
  <Transition name="splash">
    <div v-if="show" class="splash" role="presentation">
      <div class="splash__inner">
        <RdvMascot class="splash__mascot" mood="cheer" :size="96" />
        <p class="splash__mark wordmark">Rendezvous</p>
        <p class="splash__tag">모두에게 공평한 약속 장소</p>
      </div>
    </div>
  </Transition>
</template>

<style scoped>
.splash { position: fixed; inset: 0; z-index: 100; display: grid; place-items: center; background: var(--color-bg); color: var(--color-text); }
.splash__mascot { animation: land .8s cubic-bezier(.3,1.4,.5,1) both; }
@keyframes land { from { transform: translateY(-120px); opacity: 0; } to { transform: none; opacity: 1; } }
.splash__inner { text-align: center; }
.splash__mark { margin: 6px 0 0; font-size: 44px; line-height: 1.3; animation: rise 2s cubic-bezier(.2,.8,.2,1) forwards; }
.splash__tag { margin: 4px 0 0; font-size: 15px; font-weight: 600; color: var(--color-text-muted); opacity: 0; animation: fadeup 2s cubic-bezier(.2,.8,.2,1) forwards; }
@keyframes rise { 0% { transform: translateY(48px); opacity: 0; } 30% { transform: none; opacity: 1; } 78% { transform: translateY(-4px); opacity: 1; } 100% { transform: translateY(-56px); opacity: 0; } }
@keyframes fadeup { 0%, 15% { transform: translateY(24px); opacity: 0; } 40% { transform: none; opacity: .9; } 78% { opacity: .9; } 100% { opacity: 0; transform: translateY(-30px); } }
.splash-leave-active { transition: opacity .25s; }
.splash-leave-to { opacity: 0; }
</style>
