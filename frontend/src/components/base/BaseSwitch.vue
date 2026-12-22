<script setup>
/** 켜고 끄는 스위치 (12-19 개편). v-model: boolean, label 은 화면 읽기용 이름. */
const model = defineModel({ type: Boolean, default: false })
defineProps({ label: { type: String, required: true } })
</script>

<template>
  <button type="button" class="switch" role="switch" :aria-checked="String(model)" :aria-label="label" @click="model = !model">
    <span class="switch__knob" />
  </button>
</template>

<style scoped>
.switch { flex: none; position: relative; width: 56px; height: 32px; padding: 0; border: 0; border-radius: 999px; background: var(--color-border-strong); cursor: pointer; transition: background-color .2s; }
.switch[aria-checked='true'] { background: var(--color-accent); }
.switch__knob { position: absolute; top: 3px; left: 3px; width: 26px; height: 26px; border-radius: 50%; background: #fff; box-shadow: 0 2px 6px rgb(0 0 0 / .2); transition: transform .25s cubic-bezier(.3,1.4,.5,1); }
.switch[aria-checked='true'] .switch__knob { transform: translateX(24px); }
.switch:focus-visible { outline: 2px solid var(--color-accent); outline-offset: 2px; }
</style>
