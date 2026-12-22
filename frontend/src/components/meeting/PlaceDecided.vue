<script setup>
import ConfettiBurst from '@/components/app/ConfettiBurst.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import ShareButton from '@/components/base/ShareButton.vue'
import { dateLong, rangeLabel } from '@/utils/schedule'

/**
 * 만날 곳이 확정된 순간 한 번 뜨는 창 (12-22 상윤). 시간까지 정해졌으면 여기서는 소식만 알리고,
 * "약속 보기"를 누르면 화면 맨 위 티켓에서 랑이가 도장을 찍는다(폭죽도 그때). 장소만 정해졌으면 여기서 폭죽이 터진다.
 */
defineProps({
  open: { type: Boolean, default: false },
  schedule: { type: Object, default: null },
  placeName: { type: String, default: '' },
  isHost: { type: Boolean, default: false },
  shareText: { type: String, required: true },
  shareUrl: { type: String, required: true },
})
defineEmits(['close'])
</script>

<template>
  <BaseModal :open="open" :title="schedule?.confirmedTime ? '약속이 정해졌어요!' : '만날 곳이 정해졌어요!'" @close="$emit('close')">
    <ConfettiBurst v-if="!schedule?.confirmedTime" wide />
    <div class="decided">
      <RdvMascot mood="cheer" :size="112" />
      <strong class="decided__place">{{ placeName }}</strong>
      <span v-if="schedule?.confirmedTime" class="decided__time">{{ dateLong(schedule.confirmedTime.date) }} {{ rangeLabel(schedule.confirmedTime) }}</span>
      <button type="button" class="decided__main" @click="$emit('close')">약속 보기</button>
      <ShareButton v-if="isHost" class="decided__share" :text="shareText" :url="shareUrl" label="카카오톡으로 알리기" button-title="모임 보기" />
    </div>
  </BaseModal>
</template>

<style scoped>
.decided { display: grid; grid-template-columns: minmax(0, 1fr); justify-items: center; gap: 12px; text-align: center; }
.decided__place { font-size: 32px; font-weight: 800; line-height: 1.2; letter-spacing: -0.03em; word-break: keep-all; }
.decided__time { margin-top: -6px; font-size: 17px; font-weight: 600; }
/* 눌러 보라고 숨 쉬듯 아주 살짝 커졌다 작아진다. 올려놓거나 누르면 멈춘다 */
.decided__main { width: 100%; min-height: 56px; margin-top: 10px; border: 0; border-radius: var(--radius-sm); background: var(--color-primary); color: var(--color-on-primary); font-size: 17px; font-weight: 700; animation: breathe 1.8s .7s ease-in-out infinite; }
.decided__main:hover, .decided__main:active { animation-play-state: paused; }
@keyframes breathe {
  0%, 100% { transform: scale(1); box-shadow: 0 0 0 0 color-mix(in srgb, var(--color-primary) 0%, transparent); }
  50% { transform: scale(1.03); box-shadow: 0 0 0 7px color-mix(in srgb, var(--color-primary) 18%, transparent); }
}
.decided__share { width: 100%; }
.decided__share :deep(.share__button) { width: 100%; min-height: 52px; }
@media (prefers-reduced-motion: reduce) { .decided__main { animation: none; } }
</style>
