<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { createMeeting } from '@/api/meetingApi'
import { fetchPurposes, interpretPurpose } from '@/api/prototypeApi'
import { saveTokens } from '@/stores/meetingTokens'
import BaseAlert from '@/components/base/BaseAlert.vue'
import BaseModal from '@/components/base/BaseModal.vue'
import BaseSelect from '@/components/base/BaseSelect.vue'
import BaseSwitch from '@/components/base/BaseSwitch.vue'
import CopyField from '@/components/base/CopyField.vue'
import ShareButton from '@/components/base/ShareButton.vue'
import ConfettiBurst from '@/components/app/ConfettiBurst.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import PurposePicker from '@/components/prototype/PurposePicker.vue'
import MonthCalendar from '@/components/schedule/MonthCalendar.vue'
import { dateLabel, defaultEnd, timeOptions } from '@/utils/schedule'
import { OTHER_PURPOSE, OTHER_PURPOSE_FALLBACK } from '@/config/purposes'
import { useAuthStore } from '@/stores/auth'

/**
 * 모임 만들기 (명세서 3.1-1~2).
 * 목적과 일정 결정 방식을 고른 뒤 날짜를 선택한다.
 * "다음"은 아직 안 채운 칸을 알려 주고 그 칸으로 데려간다. 다 채우면 마지막 창에서 모임 이름을 정하고 만든다.
 * 만들면 랑이가 폭죽과 함께 뛰고 참여 링크 공유로 이어진다.
 * 001-member: 방장은 회원만. 로그인한 방장은 어느 기기에서든 로그인으로 방장 기능을 쓴다.
 */
const purposeIcons = {
  DINING_MEAL: 'food', DRINKING_GENERAL: 'bar', CAFE_TALK: 'cafe', SOCIAL_GENERAL: 'users',
  HOBBY_KARAOKE: 'mic', HOBBY_BOARDGAME: 'dice', SPORTS_INDOOR: 'ball', STUDY_GROUP: 'book',
  [OTHER_PURPOSE]: 'pencil',
}
const auth = useAuthStore()
const purposes = ref([])
const purpose = ref('DINING_MEAL')
// 직접 입력 목적 (D-40): 만들기 전에 해석하고, 모임에는 해석 결과만 저장한다 (원문은 보내지 않음)
const customText = ref('')
const dates = ref([])
// 추가 설정: 방장이 날짜 · 시간을 정한다 (끄면 참여자와 함께 정하기, W-5 US1)
const hostMode = ref(false)
const start = ref('18:00')
const end = ref('20:00')
const START = timeOptions('start')
const END = timeOptions('end')
const title = ref('')
const askName = ref(false)
const loading = ref(false)
const error = ref(null)
const created = ref(null)
const shake = ref('')
const secPurpose = ref(null)
const secDate = ref(null)
const secTime = ref(null)

onMounted(async () => {
  try {
    purposes.value = await fetchPurposes()
  } catch (e) {
    error.value = e
  }
})

function setHostMode(v) {
  hostMode.value = v
  dates.value = v ? dates.value.slice(0, 1) : dates.value
}

/** 시작을 바꾸면 끝은 2시간 뒤로 맞춘다 (끝은 그다음에 따로 바꿀 수 있음) */
function setStart(v) {
  start.value = v
  end.value = defaultEnd(v)
}

/** 아직 안 채운 칸 (첫 번째만 안내) */
const missing = computed(() => {
  if (purpose.value === OTHER_PURPOSE && !customText.value.trim()) return { key: 'purpose', text: '모임 목적을 적어 주세요' }
  if (!dates.value.length) return { key: 'date', text: hostMode.value ? '만날 날짜를 골라 주세요' : '후보 날짜를 골라 주세요' }
  if (hostMode.value && start.value >= end.value && end.value !== '24:00') return { key: 'time', text: '끝 시각을 시작보다 늦게 해 주세요' }
  return null
})

async function next() {
  if (!missing.value) {
    askName.value = true
    return
  }
  const el = { purpose: secPurpose, date: secDate, time: secTime }[missing.value.key]?.value
  el?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  shake.value = ''
  await nextTick()
  shake.value = missing.value.key
  setTimeout(() => { shake.value = '' }, 600)
}

const purposeLabel = computed(() => (purpose.value === OTHER_PURPOSE ? customText.value.trim()
  : purposes.value.find((p) => p.code === purpose.value)?.label ?? '모임'))
const suggestion = computed(() => (dates.value[0] ? `${dateLabel(dates.value[0])} ${purposeLabel.value}` : purposeLabel.value))

const shareUrl = computed(() => created.value && `${location.origin}/m/${created.value.shareToken}`)
const hostUrl = computed(() => created.value && `${shareUrl.value}#host=${created.value.hostToken}`)

async function submit() {
  loading.value = true
  error.value = null
  try {
    const selection = purpose.value
    const fallback = selection === OTHER_PURPOSE ? OTHER_PURPOSE_FALLBACK : selection
    const interpretation = selection === OTHER_PURPOSE ? await interpretPurpose(customText.value.trim(), fallback) : null
    const r = await createMeeting({
      subpurposeCode: interpretation?.purpose ?? fallback,
      title: (title.value.trim() || suggestion.value).slice(0, 40),
      customPurpose: interpretation && {
        themeCode: interpretation.themeCode,
        keyword: interpretation.keyword,
        source: interpretation.source,
      },
      schedule: hostMode.value
        ? { mode: 'HOST', time: { date: dates.value[0], start: start.value, end: end.value } }
        : { mode: 'POLL', candidateDates: dates.value },
    })
    saveTokens(r.shareToken, { hostToken: r.hostToken })
    askName.value = false
    created.value = r
    window.scrollTo({ top: 0 })
  } catch (e) {
    if (e.code === 'LOGIN_REQUIRED') await auth.check()   // 로그인이 풀렸으면 로그인 안내로
    askName.value = false
    error.value = e
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <!-- 만든 뒤: 한 단계가 끝난 것처럼 랑이 + 폭죽 -->
  <section v-if="created" class="done" aria-labelledby="done-title">
    <ConfettiBurst />
    <p class="done__badge">LET'S MEET!</p>
    <RdvMascot class="done__mascot" mood="cheer" :size="132" />
    <h1 id="done-title" class="done__title">모임을 만들었어요</h1>
    <p class="done__lead">이제 함께할 사람들에게 링크를 보내<br />출발역과 되는 시간을 모아 보세요.</p>
    <div class="done__actions">
      <ShareButton class="done__share" variant="primary" label="참여 링크 공유하기" :url="shareUrl"
        :text="`${created.meeting?.title || '모임'} — 출발역을 알려 주세요`" button-title="참여하기" />
      <RouterLink :to="'/m/' + created.shareToken" class="done__go">모임 화면으로 가기</RouterLink>
    </div>
    <CopyField id="done-share-url" class="done__copy" :value="shareUrl" name="참여 링크" />
    <BaseAlert v-if="created.hostToken" tone="warning" class="done__host">
      다른 기기에서 방장으로 들어갈 때만 쓰는 링크예요. 남에게 보내지 마세요.
      <CopyField id="done-host-url" :value="hostUrl" name="주최자 링크" />
    </BaseAlert>
  </section>

  <template v-else>
    <header class="head">
      <h1>모임 만들기</h1>
      <RdvMascot v-if="!auth.loggedIn" class="head__mascot" mood="idle" holding="calendar" :size="80" />
    </header>

    <BaseAlert v-if="error" tone="error" title="모임을 만들지 못했어요." class="gap">{{ error.message }}</BaseAlert>

    <section v-if="auth.checked && !auth.loggedIn" class="card login">
      <RdvMascot mood="wave" :size="88" />
      <h2>모임은 로그인하고 만들어요</h2>
      <p>방장만 카카오로 로그인해요. 참여하는 친구들은 로그인 없이 링크로 들어와요.</p>
      <a :href="auth.loginUrl('/meetings/new')" class="btn-big">카카오로 시작하기</a>
    </section>

    <div v-else-if="auth.checked" class="layout">
      <section ref="secPurpose" class="sec" :class="{ shake: shake === 'purpose' }">
        <h2 class="sec__title">무엇을 할까요?</h2>
        <PurposePicker v-model="purpose" v-model:custom-text="customText" :purposes="purposes">
          <template #icon="{ code }">
            <RdvIcon :name="purposeIcons[code] || 'target'" :size="20" />
          </template>
        </PurposePicker>
        <!-- 스위치 자리: PC 는 목적 아래(왼쪽 칸), 폰은 "언제가 좋을까요?" 아래. 한쪽만 보인다 -->
        <div class="opt-box opt-box--wide">
          <div class="opt">
            <strong>방장이 날짜와 시간 정하기</strong>
            <BaseSwitch :model-value="hostMode" label="방장이 날짜와 시간 정하기" @update:model-value="setHostMode" />
          </div>
          <p class="opt-help">끄면 친구들이 가능한 시간을 함께 골라요.</p>
        </div>
      </section>

      <section>
        <div ref="secDate" class="sec" :class="{ shake: shake === 'date' }">
          <h2 class="sec__title">언제가 좋을까요?</h2>
          <div class="opt-box opt-box--phone">
            <div class="opt">
              <strong>방장이 날짜와 시간 정하기</strong>
              <BaseSwitch :model-value="hostMode" label="방장이 날짜와 시간 정하기" @update:model-value="setHostMode" />
            </div>
            <p class="opt-help">끄면 친구들이 가능한 시간을 함께 골라요.</p>
          </div>
          <MonthCalendar v-model="dates" :single="hostMode" />
        </div>

        <div v-if="hostMode" ref="secTime" class="sec" :class="{ shake: shake === 'time' }">
          <h2 class="sec__title">만날 시간</h2>
          <div class="times">
            <BaseSelect :model-value="start" :options="START" aria-label="시작 시각" @update:model-value="setStart" />
            <span aria-hidden="true">~</span>
            <BaseSelect v-model="end" :options="END" aria-label="끝 시각" />
          </div>
        </div>
      </section>

      <div class="actions">
        <p class="actions__hint" aria-live="polite">{{ missing ? missing.text : '좋아요! 이제 이름만 정하면 돼요' }}</p>
        <button type="button" class="btn-big" :class="{ 'btn-big--wait': missing }" @click="next">
          다음 <RdvIcon name="arrow" :size="20" :stroke="2.2" />
        </button>
      </div>
    </div>

    <BaseModal :open="askName" title="마지막으로, 모임 이름을 정해 주세요" @close="askName = false">
      <form class="name-form" @submit.prevent="submit">
        <label for="meeting-title" class="name-form__label">모임 이름 <span>(선택)</span></label>
        <div class="name-form__field">
          <input id="meeting-title" v-model="title" type="text" maxlength="40" :placeholder="suggestion" />
          <button v-if="title" type="button" class="name-form__clear" aria-label="지우기" @click="title = ''"><RdvIcon name="x" :size="14" :stroke="2.4" /></button>
        </div>
        <p class="name-form__hint">비워 두면 "{{ suggestion }}"(으)로 만들어요. 초대 링크에 함께 보여요.</p>
        <button type="submit" class="btn-big" :disabled="loading">
          {{ loading ? '만드는 중…' : '모임 만들기' }} <RdvIcon v-if="!loading" name="arrow" :size="20" :stroke="2.2" />
        </button>
        <button type="button" class="back" @click="askName = false"><RdvIcon name="arrow-left" :size="18" /> 내용 수정하기</button>
      </form>
    </BaseModal>
  </template>
</template>

<style scoped>
.head, .layout, .done { width: 100%; }
.head { display: flex; align-items: flex-end; justify-content: space-between; margin: 8px 0 24px; }
.head h1 { margin: 0; font-size: clamp(30px, 7vw, 44px); font-weight: 800; letter-spacing: -0.04em; }
.gap { margin-bottom: 16px; }
.layout { display: grid; gap: 18px; padding-top: 18px; border-top: 1px solid var(--color-border); }
.card { display: grid; border: 1px solid var(--color-border); border-radius: 28px; background: var(--color-surface); }
.sec { min-width: 0; }
.sec + .sec { margin-top: 20px; }
.sec__title { margin: 0 0 12px; font-size: 18px; font-weight: 700; }
.layout :deep(.pills) { display: grid; grid-template-columns: repeat(3, 1fr); gap: 6px; }
.layout :deep(.pill) {
  justify-content: center; gap: 4px; padding: 2px; border: 1px solid var(--color-border);
  border-radius: 9px; background: transparent; font-size: 13px;
}
.layout :deep(.pill:hover) { background: var(--color-fill); }
.layout :deep(.pill[data-on="true"]) {
  color: var(--color-brand-text); border-color: currentColor;
  background: color-mix(in srgb, var(--color-brand) 9%, transparent);
}
.opt { display: flex; justify-content: space-between; align-items: center; font-size: 15px; }
.opt-help { margin: 4px 0 14px; font-size: 13px; color: var(--color-text-muted); }
.layout :deep(.cal__icon) { display: none; }
.layout :deep(.cal__title) { font-size: 16px; }
.layout :deep(.cal__day.today:not(.on)) { color: var(--color-brand-text); }
.actions { grid-column: 1 / -1; border-top: 1px solid var(--color-border); padding-top: 14px; }
.actions__hint { margin: 0 0 10px; text-align: center; font-size: 14px; color: var(--color-text-muted); }
.actions .btn-big { min-height: 50px; border-radius: 10px; }
.times { display: grid; grid-template-columns: 1fr auto 1fr; align-items: center; gap: 10px; color: var(--color-text-muted); }
.shake { animation: shake .5s; }
@keyframes shake { 20%, 60% { transform: translateX(-6px); } 40%, 80% { transform: translateX(6px); } }

.btn-big { display: flex; align-items: center; justify-content: center; gap: 8px; width: 100%; min-height: 58px; border: 0; border-radius: 18px;
  background: var(--color-primary); color: var(--color-on-primary); font-size: 17px; font-weight: 700; text-decoration: none; cursor: pointer; box-shadow: none; transition: filter .2s, color .2s, transform .12s; }
.btn-big:hover:not(:disabled) { background: var(--color-primary-hover); }
.btn-big:active { transform: scale(.98); }
.btn-big--wait { background: var(--color-fill); color: var(--color-text-muted); box-shadow: none; }

.login { justify-items: center; text-align: center; padding: 36px 24px; gap: 10px; }
.login h2 { margin: 8px 0 0; font-size: 20px; }
.login p { margin: 0 0 12px; color: var(--color-text-muted); }

.name-form { display: grid; gap: 10px; }
.name-form__label { font-weight: 700; font-size: 15px; }
.name-form__label span { color: var(--color-text-muted); font-weight: 500; }
.name-form__field { position: relative; }
.name-form__field input { width: 100%; padding-right: 48px; }
.name-form__clear { position: absolute; right: 12px; top: 50%; transform: translateY(-50%); width: 26px; height: 26px; padding: 0; border: 0; border-radius: 50%; display: grid; place-items: center; background: var(--color-border-strong); color: var(--color-surface); }
.name-form__hint { margin: 0 0 12px; font-size: 13px; color: var(--color-text-muted); }
.back { display: flex; align-items: center; justify-content: center; gap: 6px; border: 0; background: none; min-height: 44px; font-weight: 600; color: var(--color-text-muted); }

/* 만든 뒤 축하 */
.done { position: relative; display: grid; justify-items: center; text-align: center; padding: 24px 0 8px; max-width: 520px; margin: 0 auto; }
.done__badge { margin: 0; padding: 6px 18px; border-radius: 10px; background: var(--color-primary); color: #fff; font-size: clamp(30px, 9vw, 44px); font-weight: 900; letter-spacing: -0.03em; transform: rotate(-3deg); animation: stamp .5s .15s both cubic-bezier(.3,1.6,.5,1); }
@keyframes stamp { from { transform: rotate(-3deg) scale(1.8); opacity: 0; } to { transform: rotate(-3deg) scale(1); opacity: 1; } }
.done__mascot { margin-top: 18px; }
.done__title { margin: 12px 0 0; font-size: 28px; font-weight: 800; letter-spacing: -0.03em; }
.done__lead { margin: 10px 0 0; font-size: 17px; line-height: 1.6; color: var(--color-text-muted); }
.done__actions { width: 100%; display: grid; gap: 4px; margin-top: 32px; }
.done__share { display: grid; width: 100%; }
.done__share :deep(.share__button) { width: 100%; min-height: 58px; }
.done__go { display: flex; justify-content: center; align-items: center; min-height: 48px; font-weight: 600; color: var(--color-text-muted); text-decoration: none; }
.done__copy { width: 100%; margin-top: 8px; }
.done__host { width: 100%; margin-top: 12px; text-align: left; }

@media (max-width: 767px) {
  .opt-box--wide { display: none; }
  .head:has(+ .layout) { margin: 0 0 12px; }
  .layout { padding-top: 12px; gap: 12px; }
  .sec__title { margin-bottom: 8px; }
  .actions { padding-top: 8px; }
  .layout :deep(.pill svg) { width: 17px; }
  .layout :deep(.cal) { gap: 6px; }
  .layout :deep(.cal__grid) { row-gap: 0; }
  .layout :deep(.cal__cell) { height: 32px; }
  .layout :deep(.cal__day) { width: 32px; height: 32px; font-size: 14px; }
  .layout :deep(.cal__sum) { font-size: 13px; }
}
@media (min-width: 768px) {
  .opt-box--phone { display: none; }
  .opt-box--wide { margin-top: 32px; }
  .head:has(+ .layout) { margin: 32px 0 44px; }
  .layout { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 34px 7%; padding-top: 40px; }
  .sec__title { font-size: 24px; margin-bottom: 24px; }
  .layout :deep(.pills) { gap: 9px; }
  .layout :deep(.pill) { min-height: 72px; gap: 7px; font-size: 16px; }
  .layout :deep(.cal__title), .opt { font-size: 18px; }
  .opt-help { font-size: 16px; margin: 12px 0 0; }
  .actions__hint { text-align: right; }
  .actions { padding-top: 26px; }
  .actions .btn-big { width: 280px; margin-left: auto; min-height: 56px; }
}
@media (prefers-reduced-motion: reduce) { .shake, .done__badge { animation: none; } }
</style>
