<script setup>
import { ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { updateMe, withdraw } from '@/api/memberApi'
import { useAuthStore } from '@/stores/auth'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseButton from '@/components/base/BaseButton.vue'
import BasePanel from '@/components/base/BasePanel.vue'
import FormField from '@/components/base/FormField.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'

/** 내 정보 (001-member US6): 랑데부 닉네임 바꾸기 · 탈퇴. */
const auth = useAuthStore()
const router = useRouter()
const nickname = ref('')
const error = ref(null)
const saved = ref(false)
const busy = ref(false)

watch(() => auth.me, (me) => {
  if (me) nickname.value = me.nickname
}, { immediate: true })

async function save() {
  busy.value = true
  error.value = null
  saved.value = false
  try {
    auth.me = await updateMe(nickname.value.trim())
    saved.value = true
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}

async function leave() {
  if (!confirm('탈퇴할까요? 내 장소와 내 모임 목록이 지워지고, 카카오와 랑데부의 연결도 끊겨요.')) return
  busy.value = true
  error.value = null
  try {
    await withdraw()
    auth.me = null
    router.push('/')
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <PageHeader eyebrow="내 정보" title="내 정보" />

  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me" />
  <template v-else-if="auth.loggedIn">
    <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />

    <BasePanel as="form" title="닉네임" class="gap" @submit.prevent="save">
      <FormField label="랑데부에서 쓸 이름 (카카오 닉네임과 따로)" for="me-nick">
        <input id="me-nick" v-model="nickname" type="text" maxlength="20" required />
      </FormField>
      <p v-if="saved" class="muted" role="status">저장했어요. 이미 참여한 모임 안의 이름은 바뀌지 않아요.</p>
      <BaseButton type="submit" variant="primary" :disabled="busy || !nickname.trim()">저장</BaseButton>
    </BasePanel>

    <BasePanel title="바로가기" class="gap">
      <nav class="links">
        <RouterLink to="/me/meetings">내 모임</RouterLink>
        <RouterLink to="/me/places">내 장소</RouterLink>
      </nav>
    </BasePanel>

    <BasePanel title="탈퇴">
      <p class="muted">
        진행 중인 모임을 주최하고 있으면 먼저 그 모임을 지우거나 확정해야 해요.
        참여한 모임에는 이름이 남고 계정 연결만 끊겨요.
      </p>
      <BaseButton variant="ghost" :disabled="busy" @click="leave">탈퇴하기</BaseButton>
    </BasePanel>
  </template>
</template>

<style scoped>
.gap {
  margin-bottom: var(--space-4);
}
.muted {
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}
.links {
  display: flex;
  gap: var(--space-4);
}
</style>
