<script setup>
/**
 * 모임을 만든 직후 방장이 이어서 하는 일 (D-92). 출발지는 모임 화면의 참여 창에서 받고, 여기서는
 * ② 되는 시간(함께 정하는 모임만) → ③ 링크 공유를 차례로 보여 준다. 언제든 닫거나 건너뛸 수 있다.
 */
import { ref } from 'vue'
import { saveAvailability } from '@/api/scheduleApi'
import AvailabilityForm from '@/components/schedule/AvailabilityForm.vue'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import CopyField from '@/components/base/CopyField.vue'
import ShareButton from '@/components/base/ShareButton.vue'
import ConfettiBurst from '@/components/app/ConfettiBurst.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'

const props = defineProps({
  /** null | 'time' | 'share' ('origin' 은 모임 화면의 참여 창이 맡는다) */
  stage: { type: String, default: null },
  participantId: { type: Number, default: null },
  participantToken: { type: String, default: null },
  candidateDates: { type: Array, default: () => [] },
  shareUrl: { type: String, required: true },
  shareText: { type: String, required: true },
})
const emit = defineEmits(['saved', 'skip', 'close'])

const busy = ref(false)
const error = ref(null)

async function save(days) {
  busy.value = true
  error.value = null
  try {
    await saveAvailability(props.participantId, props.participantToken, days)
    emit('saved')
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <BaseModal :open="stage === 'time'" title="언제 만날 수 있나요?" @close="emit('close')">
    <p class="lead">내가 되는 시간을 먼저 칠해 두면, 친구들이 겹치는 시간을 찾기 쉬워요.</p>
    <BaseAlert v-if="error" tone="error" :title="error.message" class="error" />
    <AvailabilityForm :candidate-dates="candidateDates" :busy="busy" @save="save" />
    <button type="button" class="later" @click="emit('skip')">나중에 칠할게요</button>
  </BaseModal>

  <BaseModal :open="stage === 'share'" title="이제 친구를 초대해요" @close="emit('close')">
    <div class="share">
      <ConfettiBurst />
      <RdvMascot mood="cheer" :size="112" />
      <p class="lead">링크를 받은 친구는 로그인 없이 바로 참여할 수 있어요.</p>
      <ShareButton class="share__main" variant="primary" label="참여 링크 공유하기" :url="shareUrl" :text="shareText"
        button-title="참여하기" />
      <CopyField id="start-share-url" class="share__copy" :value="shareUrl" name="참여 링크" />
      <button type="button" class="later" @click="emit('close')">모임 화면 보기</button>
    </div>
  </BaseModal>
</template>

<style scoped>
.lead { margin: -4px 0 16px; color: var(--color-text-muted); line-height: 1.6; }
.error { margin-bottom: 12px; }
.later { display: block; width: 100%; min-height: 44px; margin-top: 8px; border: 0; background: none; font-weight: 600; color: var(--color-text-muted); }
/* 칸 폭을 고정한다: 긴 초대 주소가 칸을 밀어내 아이폰에서 복사 버튼이 잘렸다 (12-23) */
.share { position: relative; display: grid; grid-template-columns: minmax(0, 1fr); justify-items: center; gap: 12px; text-align: center; }
.share .lead { margin: 0 0 8px; }
.share__main { display: grid; width: 100%; }
.share__main :deep(.share__button) { width: 100%; min-height: 56px; }
.share__copy { width: 100%; text-align: left; }
</style>
