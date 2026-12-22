<script setup>
/** 눌러서 고르는 사람 칸: 얼굴 아래 이름, 고르면 체크. 친구 초대와 그룹 설정에서 함께 쓴다. */
import RdvIcon from './RdvIcon.vue'
import UserAvatar from './UserAvatar.vue'

defineProps({
  name: { type: String, required: true },
  src: { type: String, default: null },
  picked: { type: Boolean, default: false },
})
</script>

<template>
  <button type="button" class="person" :aria-pressed="String(picked)">
    <span class="person__face">
      <UserAvatar :src="src" :name="name" :size="52" />
      <span v-if="picked" class="person__check"><RdvIcon name="check" :size="12" :stroke="3.2" /></span>
    </span>
    <span class="person__name">{{ name }}</span>
  </button>
</template>

<style scoped>
.person { display: grid; justify-items: center; gap: 6px; min-width: 0; padding: 10px 4px; border: 0; border-radius: var(--radius-sm); background: none; font: inherit; color: var(--color-text); cursor: pointer; }
.person:hover { background: var(--color-hover-bg); }
.person[aria-pressed='true'] { background: var(--color-pick-band); }
.person:focus-visible { outline: 2px solid var(--color-primary); outline-offset: -2px; }
.person__face { position: relative; display: grid; }
.person__check { position: absolute; right: -3px; bottom: -3px; width: 22px; height: 22px; display: grid; place-items: center; border: 2px solid var(--color-surface); border-radius: 50%; background: var(--color-primary); color: var(--color-on-primary); }
.person__name { max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; font-weight: 600; }
</style>
