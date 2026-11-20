<script setup>
import { onBeforeUnmount, ref } from 'vue'
import BaseButton from './BaseButton.vue'

/**
 * 읽기 전용 값 + 복사 버튼 (공유 링크·주최자 링크).
 * - 성공: 버튼이 2초 동안 "복사됨", 읽기 프로그램에는 "복사했어요"를 알린다
 * - 실패(권한 거부, localhost 가 아닌 http 주소 등): 입력 칸 글자를 선택해 두고 직접 복사하도록 안내한다
 */
const props = defineProps({
  value: { type: String, required: true },
  id: { type: String, required: true },
  /** 알림 문구에 쓰는 이름 (예: "공유 링크") */
  name: { type: String, default: '링크' },
})

const input = ref(null)
const state = ref('idle') // idle | copied | failed
let timer

async function copy() {
  clearTimeout(timer)
  try {
    if (!navigator.clipboard?.writeText) throw new Error('clipboard unavailable')
    await navigator.clipboard.writeText(props.value)
    state.value = 'copied'
    timer = setTimeout(() => (state.value = 'idle'), 2000)
  } catch {
    state.value = 'failed'
    input.value?.focus()
    input.value?.select()
  }
}

onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <div class="copy">
    <div class="copy__row">
      <input :id="id" ref="input" type="text" readonly :value="value" @focus="$event.target.select()" />
      <BaseButton @click="copy">{{ state === 'copied' ? '복사됨' : '복사' }}</BaseButton>
    </div>
    <p class="copy__status small" :class="{ 'copy__status--failed': state === 'failed' }" role="status">
      <template v-if="state === 'copied'">{{ name }}를 복사했어요.</template>
      <template v-else-if="state === 'failed'">
        자동 복사가 안 돼요. 선택된 {{ name }}를 직접 복사해 주세요 (⌘C·Ctrl+C, 휴대폰은 길게 누르기).
      </template>
    </p>
  </div>
</template>

<style scoped>
.copy__row {
  display: flex;
  gap: var(--space-2);
}
.copy__row input {
  flex: 1;
  min-width: 0;
}
.copy__status {
  margin: var(--space-1) 0 0;
  min-height: 1lh;
  color: var(--color-text-muted);
}
.copy__status--failed {
  color: var(--color-text);
}
</style>
