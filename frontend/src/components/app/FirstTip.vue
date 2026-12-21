<script setup>
/**
 * 기능별 처음 한 번 안내 (12-21 상윤: 처음 쓰는 기능 옆에 작은 상자로, 랑이와 함께).
 * tip: 안내 이름(브라우저마다 한 번). "알겠어요"를 누르면 다시 보이지 않는다.
 * 저장이 막힌 브라우저에서는 매번 보일 수 있다 (닫으면 이 화면에서는 사라짐).
 */
import { ref } from 'vue'
import RdvMascot from '@/components/app/RdvMascot.vue'

const props = defineProps({
  tip: { type: String, required: true },
  mood: { type: String, default: 'wave' },
  holding: { type: String, default: '' },
})

const KEY = 'rdv-tip:' + props.tip
let seen = false
try { seen = localStorage.getItem(KEY) === '1' } catch { /* 저장 못 하면 보여 준다 */ }
const open = ref(!seen)

function close() {
  open.value = false
  try { localStorage.setItem(KEY, '1') } catch { /* 무시 */ }
}
</script>

<template>
  <Transition name="tip">
    <aside v-if="open" class="tip" role="note">
      <RdvMascot class="tip__mascot" :mood="mood" :holding="holding" :size="44" />
      <p class="tip__text"><slot /></p>
      <button type="button" class="tip__ok" @click="close">알겠어요</button>
    </aside>
  </Transition>
</template>

<style scoped>
.tip { position: relative; display: flex; align-items: center; gap: 10px; padding: 10px 10px 10px 8px; border-radius: 16px;
  background: var(--color-surface); border: 1px solid var(--color-pick); box-shadow: 0 8px 20px -14px rgb(124 58 237 / .5); }
.tip::before { content: 'TIP'; position: absolute; top: -9px; left: 14px; padding: 1px 8px; border-radius: 999px; background: var(--color-primary); color: #fff; font-size: 10px; font-weight: 800; letter-spacing: .06em; }
.tip__mascot { flex: none; }
.tip__text { flex: 1; margin: 0; font-size: 14px; line-height: 1.5; color: var(--color-text); }
.tip__ok { flex: none; min-height: 34px; padding: 0 12px; border: 0; border-radius: 10px; background: var(--color-fill); font-size: 13px; font-weight: 700; color: var(--color-text); }
.tip__ok:hover { background: var(--color-border); }
.tip-enter-active, .tip-leave-active { transition: opacity .25s, transform .25s; }
.tip-enter-from { opacity: 0; transform: translateY(6px); }
.tip-leave-to { opacity: 0; transform: scale(.97); }
</style>
