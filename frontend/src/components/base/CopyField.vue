<script setup>
import { onBeforeUnmount, ref } from 'vue'
import RdvIcon from '@/components/app/RdvIcon.vue'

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
    <!-- 12-19 개편: 흰 상자 하나에 링크 + 안쪽 복사 버튼 -->
    <div class="copy__row" :class="{ 'is-copied': state === 'copied' }">
      <RdvIcon class="copy__link" name="link" :size="18" />
      <input :id="id" ref="input" type="text" readonly :value="value" @focus="$event.target.select()" />
      <button type="button" class="copy__btn" @click="copy">
        <RdvIcon :name="state === 'copied' ? 'check' : 'copy'" :size="16" :stroke="2" />{{ state === 'copied' ? '복사됨' : '복사' }}
      </button>
    </div>
    <p class="copy__status small" :class="{ 'copy__status--failed': state === 'failed' }" role="status">
      <template v-if="state === 'copied'">{{ name }}를 복사했어요.</template>
      <template v-else-if="state === 'failed'">
        자동 복사가 안 돼요. 선택된 {{ name }}를 직접 복사해 주세요 (⌘C, Ctrl+C, 휴대폰은 길게 누르기).
      </template>
    </p>
  </div>
</template>

<style scoped>
.copy__row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 6px 6px 14px;
  border: 1.5px solid var(--color-border);
  border-radius: 18px;
  background: var(--color-surface);
  transition: border-color .2s;
}
.copy__row.is-copied { border-color: var(--color-pick); }
.copy__link { color: var(--color-text-muted); }
.copy__row input,
.copy__row input:focus {
  flex: 1;
  min-width: 0;
  min-height: 40px;
  padding: 0;
  border: 0;
  background: transparent;
  box-shadow: none;
  font-size: 15px;
  text-overflow: ellipsis;
}
@media (pointer: coarse) { .copy__row input, .copy__row input:focus { font-size: 16px; } }
.copy__btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 40px;
  padding: 0 16px;
  border: 0;
  border-radius: 13px;
  background: var(--color-primary);
  color: var(--color-on-primary);
  font-weight: 700;
  font-size: 14px;
}
.is-copied .copy__btn { background: var(--color-pick); color: var(--color-on-pick); }
.copy__status {
  margin: var(--space-1) 0 0;
  min-height: 1lh;
  color: var(--color-text-muted);
}
.copy__status--failed {
  color: var(--color-text);
}
</style>
