<script setup>
import RdvIcon from '@/components/app/RdvIcon.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { deleteAvatar, fetchMyMeetings, fetchPlaces, updateMe, uploadAvatar, withdraw } from '@/api/memberApi'
import { fetchFriends } from '@/api/friendApi'
import { useAuthStore } from '@/stores/auth'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import UserAvatar from '@/components/app/UserAvatar.vue'
import { favoritePlaces } from '@/components/prototype/placeFavorites'
import ThemeToggle from '@/components/base/ThemeToggle.vue'
import LoginRequired from '@/components/member/LoginRequired.vue'

/**
 * 마이페이지 (001-member US6, W-9.6 디자인): 프로필 카드(닉네임 바로 고치기) · 숫자 3칸 · 메뉴 목록 · 맨 아래 탈퇴.
 * 상윤 12-17: 밑줄 글자 링크 · 긴 설명 대신 앱에서 흔한 메뉴 줄로.
 */
const auth = useAuthStore()
const router = useRouter()
const nickname = ref('')
const editing = ref(false)
const error = ref(null)
const toast = ref('')
const busy = ref(false)
const likes = favoritePlaces().length
const counts = ref({ meetings: '–', friends: '–', places: '–' })

watch(() => auth.me, (me) => { if (me) nickname.value = me.nickname }, { immediate: true })
onMounted(async () => {
  if (!auth.loggedIn) await auth.check()
  if (!auth.loggedIn) return
  const [m, f, p] = await Promise.allSettled([fetchMyMeetings(), fetchFriends(), fetchPlaces()])
  counts.value = {
    meetings: m.status === 'fulfilled' ? m.value.length : '–',
    friends: f.status === 'fulfilled' ? f.value.friends.length : '–',
    places: p.status === 'fulfilled' ? p.value.length : '–',
  }
})
// ---------------- 프로필 사진 (12-21): 랑이 캐릭터 고르기 · 내 사진 올리기 · 기본으로
const CHARACTERS = [
  { key: 'berry', name: '베리' }, { key: 'mint', name: '민트' }, { key: 'lemon', name: '레몬' },
  { key: 'sky', name: '하늘' }, { key: 'peach', name: '복숭아' }, { key: 'grape', name: '포도' },
].map((c) => ({ ...c, src: `/avatars/rangi-${c.key}.png` }))
const photoOpen = ref(false)
const fileInput = ref(null)

/** 고른 사진을 256px 정사각형(가운데 자르기) JPEG 로 줄인다 — 서버는 300KB 까지 */
async function squareJpeg(file) {
  const bmp = await createImageBitmap(file)
  const side = Math.min(bmp.width, bmp.height)
  const canvas = document.createElement('canvas')
  canvas.width = canvas.height = 256
  canvas.getContext('2d').drawImage(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side, 0, 0, 256, 256)
  return new Promise((res) => canvas.toBlob(res, 'image/jpeg', 0.86))
}

async function setPhoto(make, done) {
  busy.value = true
  error.value = null
  try {
    await make()
    await auth.refreshAvatar()
    toast.value = done
    photoOpen.value = false
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}
const pickCharacter = (c) => setPhoto(async () => uploadAvatar(await (await fetch(c.src)).blob()), `${c.name} 랑이로 바꿨어요`)
const onFile = (e) => {
  const file = e.target.files?.[0]
  e.target.value = ''
  if (file) setPhoto(async () => uploadAvatar(await squareJpeg(file)), '프로필 사진을 바꿨어요')
}
const resetPhoto = () => setPhoto(() => deleteAvatar(), '기본 프로필로 되돌렸어요')

async function save() {
  busy.value = true
  error.value = null
  try {
    auth.me = await updateMe(nickname.value.trim())
    editing.value = false
    toast.value = '닉네임을 바꿨어요'
    setTimeout(() => (toast.value = ''), 1800)
  } catch (e) {
    error.value = e
  } finally {
    busy.value = false
  }
}
async function signOut() {
  await auth.logout()
  router.push('/')
}
async function leave() {
  if (!confirm('탈퇴할까요? 내 장소, 친구, 내 모임 목록이 지워지고 카카오 연결도 끊겨요. 진행 중인 모임을 주최하고 있으면 먼저 지우거나 확정해야 해요.')) return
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
const openTour = () => window.dispatchEvent(new CustomEvent('rdv:tour'))
</script>

<template>
  <h1 class="title">마이페이지</h1>

  <LoginRequired v-if="auth.checked && !auth.loggedIn" redirect="/me" />
  <template v-else-if="auth.loggedIn">
    <BaseAlert v-if="error" tone="error" :title="error.message" class="gap" />

    <section class="profile">
      <button type="button" class="avatar-btn" aria-label="프로필 사진 바꾸기" @click="photoOpen = true">
        <UserAvatar :src="auth.avatarUrl" :name="auth.me.nickname" :size="64" />
        <span class="avatar-btn__cam"><RdvIcon name="pencil" :size="12" :stroke="2.4" /></span>
      </button>
      <div v-if="!editing" class="who">
        <strong>{{ auth.me.nickname }}</strong>
      </div>
      <form v-else class="edit" @submit.prevent="save">
        <label class="sr-only" for="my-nickname">닉네임</label>
        <input id="my-nickname" v-model="nickname" type="text" maxlength="20" autocomplete="nickname" />
        <button type="submit" class="pill pill--dark" :disabled="busy || !nickname.trim()">저장</button>
        <button type="button" class="pill" @click="editing = false; nickname = auth.me.nickname">취소</button>
      </form>
      <button v-if="!editing" type="button" class="pill" @click="editing = true">수정</button>
    </section>
    <p v-if="toast" class="toast" role="status">{{ toast }}</p>

    <nav class="stats" aria-label="내 기록">
      <RouterLink to="/me/meetings"><b>{{ counts.meetings }}</b><span>모임</span></RouterLink>
      <RouterLink to="/me/friends"><b>{{ counts.friends }}</b><span>친구</span></RouterLink>
      <RouterLink to="/me/places"><b>{{ counts.places }}</b><span>내 장소</span></RouterLink>
    </nav>

    <ul class="menu">
      <li><RouterLink to="/me/meetings" class="row"><span class="ic"><RdvIcon name="calendar" /></span>내 모임<RdvIcon name="chevron" :size="18" class="row__chev" /></RouterLink></li>
      <li><RouterLink to="/me/friends" class="row"><span class="ic"><RdvIcon name="users" /></span>친구와 그룹<RdvIcon name="chevron" :size="18" class="row__chev" /></RouterLink></li>
      <li><RouterLink to="/me/places" class="row"><span class="ic"><RdvIcon name="home" /></span>내 장소<RdvIcon name="chevron" :size="18" class="row__chev" /></RouterLink></li>
      <li><RouterLink to="/me/likes" class="row"><span class="ic"><RdvIcon name="heart" /></span>좋아요한 가게<b class="row__count">{{ likes }}</b><RdvIcon name="chevron" :size="18" class="row__chev" /></RouterLink></li>
    </ul>
    <ul class="menu">
      <li><div class="row"><span class="ic"><RdvIcon name="sun" /></span>화면 테마<ThemeToggle class="row__end" /></div></li>
      <li><RouterLink to="/guide" class="row"><span class="ic"><RdvIcon name="book" /></span>사용법과 자주 묻는 질문<RdvIcon name="chevron" :size="18" class="row__chev" /></RouterLink></li>
      <li><button type="button" class="row" @click="openTour"><span class="ic"><RdvIcon name="bulb" /></span>화면 안내 다시 보기<RdvIcon name="chevron" :size="18" class="row__chev" /></button></li>
      <li><button type="button" class="row" @click="signOut"><span class="ic"><RdvIcon name="logout" /></span>로그아웃<RdvIcon name="chevron" :size="18" class="row__chev" /></button></li>
    </ul>
    <button type="button" class="leave" :disabled="busy" @click="leave">회원 탈퇴</button>

    <BaseModal :open="photoOpen" title="프로필 사진" @close="photoOpen = false">
      <div class="photo">
        <UserAvatar class="photo__now" :src="auth.avatarUrl" :name="auth.me.nickname" :size="96" />
        <p class="photo__label">랑이 캐릭터 고르기</p>
        <div class="photo__grid">
          <button v-for="c in CHARACTERS" :key="c.key" type="button" class="photo__pick" :disabled="busy" @click="pickCharacter(c)">
            <img :src="c.src" :alt="c.name + ' 랑이'" width="64" height="64" />
            <span>{{ c.name }}</span>
          </button>
        </div>
        <input ref="fileInput" type="file" accept="image/png,image/jpeg,image/webp" class="sr-only" @change="onFile" />
        <button type="button" class="photo__upload" :disabled="busy" @click="fileInput.click()"><RdvIcon name="plus" :size="16" :stroke="2.4" /> 내 사진 올리기</button>
        <button v-if="auth.avatarUrl" type="button" class="photo__reset" :disabled="busy" @click="resetPhoto">기본 프로필로 되돌리기</button>
      </div>
    </BaseModal>
  </template>
</template>

<style scoped>
.title { margin: 4px 0 20px; font-size: var(--font-title); font-weight: 800; line-height: 1.3; }
.gap { margin-bottom: 12px; }
.profile { display: flex; align-items: center; gap: 14px; padding: 18px; border: 1px solid var(--color-border); border-radius: var(--radius-lg); background: var(--color-surface); }
.avatar-btn { position: relative; flex: none; padding: 0; border: 0; border-radius: 50%; background: none; cursor: pointer; }
.avatar-btn__cam { position: absolute; right: -2px; bottom: -2px; width: 24px; height: 24px; border-radius: 50%; display: grid; place-items: center; background: var(--color-primary); color: var(--color-on-primary); border: 2px solid var(--color-surface); }
.photo { display: grid; justify-items: center; gap: 14px; }
.photo__label { justify-self: start; margin: 4px 0 0; font-size: 14px; font-weight: 700; }
.photo__grid { width: 100%; display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
.photo__pick { display: grid; justify-items: center; gap: 4px; padding: 10px 4px; border: 1px solid var(--color-border); border-radius: 16px; background: var(--color-surface); font-size: 13px; font-weight: 600; color: var(--color-text-muted); }
.photo__pick:hover { border-color: var(--color-accent); color: var(--color-text); }
.photo__upload { width: 100%; display: flex; align-items: center; justify-content: center; gap: 6px; min-height: 52px; border: 0; border-radius: 16px; background: var(--color-primary); color: var(--color-on-primary); font-size: 16px; font-weight: 700; }
.photo__reset { border: 0; background: none; min-height: 36px; font-size: 14px; font-weight: 600; color: var(--color-text-muted); }
.who { flex: 1; display: grid; min-width: 0; }
.who strong { font-size: 19px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.edit { flex: 1; display: flex; gap: 6px; min-width: 0; }
.edit input { flex: 1; min-width: 0; min-height: 40px; }
.pill { flex: none; border: 0; background: var(--color-fill); box-shadow: none; min-height: 40px; padding: 0 14px; border-radius: var(--radius-sm); font-size: 14px; font-weight: 600; }
.pill--dark { background: var(--color-accent); color: var(--color-on-accent); }
.toast { margin: 8px 4px 0; font-size: 13px; font-weight: 600; color: var(--color-good); }
.stats { display: grid; grid-template-columns: repeat(3, 1fr); margin-top: 12px; padding: 14px 0; border: 1px solid var(--color-border); border-radius: var(--radius-lg); background: var(--color-surface); }
.stats a { display: grid; justify-items: center; gap: 2px; text-decoration: none; color: inherit; }
.stats a + a { border-left: 1px solid var(--color-border); }
.stats b { font-size: 22px; letter-spacing: -0.03em; font-variant-numeric: tabular-nums; }
.stats span { font-size: 12px; color: var(--color-text-muted); }
.menu { list-style: none; overflow: hidden; margin: 12px 0 0; padding: 6px 0; border: 1px solid var(--color-border); border-radius: var(--radius-lg); background: var(--color-surface); }
.row { width: 100%; display: flex; align-items: center; gap: 12px; padding: 14px 18px; border: 0; border-radius: 0; background: none; box-shadow: none; font: inherit; font-size: 15px; font-weight: 600; color: var(--color-text); text-decoration: none; text-align: left; cursor: pointer; }
a.row:hover, button.row:hover { background: var(--color-hover-bg); }
.ic { width: 32px; height: 32px; border-radius: 10px; display: grid; place-items: center; background: var(--color-fill); font-size: 16px; }
.row__chev { margin-left: auto; color: var(--color-text-subtle); }
.row__count { color: var(--color-accent-text); font-variant-numeric: tabular-nums; }
.row__end { margin-left: auto; }
.leave { display: block; margin: 24px auto 0; border: 0; background: none; box-shadow: none; font-size: 13px; color: var(--color-text); text-decoration: underline; text-underline-offset: 3px; }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
</style>
