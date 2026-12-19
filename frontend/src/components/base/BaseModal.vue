<script setup>
/**
 * 단계 입력 창 (12-19 개편, ufree 참고). 폰은 아래에서 올라오는 시트, 웹은 가운데 창.
 * open 이 true 면 뒤를 어둡게 덮고 첫 입력칸에 초점, Esc · 바깥 누르기 · X 로 닫는다(close).
 */
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import RdvIcon from '@/components/app/RdvIcon.vue'

const props = defineProps({
  open: { type: Boolean, default: false },
  title: { type: String, required: true },
  closable: { type: Boolean, default: true },
})
const emit = defineEmits(['close'])
const box = ref(null)

function onKey(e) {
  if (e.key === 'Escape' && props.closable) emit('close')
}
watch(() => props.open, async (v) => {
  if (v) {
    window.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    await nextTick()
    box.value?.querySelector('input, textarea, select, button:not(.modal__x)')?.focus()
  } else {
    window.removeEventListener('keydown', onKey)
    document.body.style.overflow = ''
  }
}, { immediate: true })
onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
})
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="open" class="modal" @click.self="closable && emit('close')">
        <div ref="box" class="modal__box" role="dialog" aria-modal="true" :aria-label="title">
          <div class="modal__head">
            <h2 class="modal__title">{{ title }}</h2>
            <button v-if="closable" type="button" class="modal__x" aria-label="닫기" @click="emit('close')"><RdvIcon name="x" :size="24" /></button>
          </div>
          <slot />
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal { position: fixed; inset: 0; z-index: 90; display: grid; align-items: end; justify-items: center; background: rgb(20 20 20 / .42); }
.modal__box { width: 100%; max-width: 520px; max-height: 92dvh; overflow: auto; padding: 28px 24px calc(24px + env(safe-area-inset-bottom, 0px));
  border-radius: 28px 28px 0 0; background: var(--color-surface); color: var(--color-text); }
.modal__head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; margin-bottom: 18px; }
.modal__title { margin: 0; font-size: 21px; font-weight: 700; letter-spacing: -0.03em; line-height: 1.4; }
.modal__x { flex: none; width: 40px; height: 40px; margin: -6px -8px 0 0; padding: 0; border: 0; border-radius: 50%; background: none; display: grid; place-items: center; color: var(--color-text); }
.modal__x:hover { background: var(--color-fill); }
.modal-enter-active, .modal-leave-active { transition: opacity .2s; }
.modal-enter-active .modal__box, .modal-leave-active .modal__box { transition: transform .32s cubic-bezier(.2,.9,.3,1); }
.modal-enter-from, .modal-leave-to { opacity: 0; }
.modal-enter-from .modal__box, .modal-leave-to .modal__box { transform: translateY(40px); }
@media (min-width: 768px) {
  .modal { align-items: center; padding: 24px; }
  .modal__box { border-radius: 28px; padding: 32px; }
  .modal-enter-from .modal__box, .modal-leave-to .modal__box { transform: translateY(16px) scale(.98); }
}
</style>
