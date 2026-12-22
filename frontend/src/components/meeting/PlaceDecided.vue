<script setup>
import ConfettiBurst from '@/components/app/ConfettiBurst.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import ShareButton from '@/components/base/ShareButton.vue'
import AppointmentSummary from '@/components/schedule/AppointmentSummary.vue'

/** 만날 곳이 확정된 순간 한 번 뜨는 창 (12-22 상윤): 폭죽, 약속 카드, 다음에 할 일 */
defineProps({
  open: { type: Boolean, default: false },
  schedule: { type: Object, default: null },
  placeName: { type: String, default: '' },
  title: { type: String, default: '' },
  people: { type: Number, default: 0 },
  isHost: { type: Boolean, default: false },
  shareText: { type: String, required: true },
  shareUrl: { type: String, required: true },
})
defineEmits(['close'])
</script>

<template>
  <BaseModal :open="open" :title="schedule?.confirmedTime ? '약속이 정해졌어요!' : '만날 곳이 정해졌어요!'" @close="$emit('close')">
    <ConfettiBurst wide />
    <div class="decided">
      <RdvMascot mood="cheer" holding="yes" :size="104" />
      <AppointmentSummary v-if="schedule?.confirmedTime" class="decided__ticket" :schedule="schedule" :place-name="placeName" :title="title" :people="people" />
      <strong v-else class="decided__place">{{ placeName }}</strong>
      <button type="button" class="decided__main" @click="$emit('close')">약속 보기</button>
      <ShareButton v-if="isHost" class="decided__share" :text="shareText" :url="shareUrl" label="카카오톡으로 알리기" button-title="모임 보기" />
    </div>
  </BaseModal>
</template>

<style scoped>
.decided { display: grid; grid-template-columns: minmax(0, 1fr); justify-items: center; gap: 12px; }
.decided__ticket { width: 100%; margin-bottom: 8px; }
.decided__place { font-size: 28px; font-weight: 800; letter-spacing: -0.03em; }
.decided__main { width: 100%; min-height: 56px; border: 0; border-radius: var(--radius-sm); background: var(--color-primary); color: var(--color-on-primary); font-size: 17px; font-weight: 700; }
.decided__share { width: 100%; }
.decided__share :deep(.share__button) { width: 100%; min-height: 52px; }
</style>
