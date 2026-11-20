<script setup>
import { onBeforeUnmount, ref } from 'vue'
import { shareToKakao } from '@/config/kakaoShare'
import BaseButton from './BaseButton.vue'

/**
 * 카카오톡 공유 버튼. 카카오톡 공유를 못 쓰면(키 없음·SDK 실패) 휴대폰 공유 창(Web Share),
 * 그것도 없으면 링크 복사로 넘어간다. 어떤 방법을 썼는지 role="status" 로 알린다.
 */
const props = defineProps({
  text: { type: String, required: true },
  url: { type: String, required: true },
  label: { type: String, default: '카카오톡으로 공유' },
  buttonTitle: { type: String, default: '열기' },
  variant: { type: String, default: 'secondary' },
})

const status = ref('')
let timer

function say(msg) {
  status.value = msg
  clearTimeout(timer)
  timer = setTimeout(() => (status.value = ''), 4000)
}

async function share() {
  try {
    await shareToKakao({ text: props.text, url: props.url, buttonTitle: props.buttonTitle })
    return
  } catch {
    // 아래 방법으로
  }
  if (navigator.share) {
    try {
      await navigator.share({ text: props.text, url: props.url })
      return
    } catch (e) {
      if (e?.name === 'AbortError') return   // 사용자가 공유 창을 닫음
    }
  }
  try {
    await navigator.clipboard.writeText(`${props.text}\n${props.url}`)
    say('카카오톡 공유를 쓸 수 없어 내용과 링크를 복사했어요. 대화방에 붙여넣어 주세요.')
  } catch {
    say('공유하지 못했어요. 링크를 직접 복사해 주세요.')
  }
}

onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <span class="share">
    <BaseButton :variant="variant" class="share__button" @click="share">{{ label }}</BaseButton>
    <span class="share__status small" role="status">{{ status }}</span>
  </span>
</template>

<style scoped>
.share {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-1) var(--space-2);
}
.share__button {
  min-height: 44px;
}
.share__status:empty {
  display: none;
}
.share__status {
  color: var(--color-text-muted);
}
</style>
