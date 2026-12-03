import { ref } from 'vue'

/**
 * 화면 테마 (D-65): 'system'(운영체제 따라감, 기본) | 'light' | 'dark'.
 * 고른 값은 브라우저에만 저장한다 (localStorage 'mp-theme'). 실제 적용은 <html data-theme>.
 * 첫 적용은 index.html 의 스크립트가 해서 깜빡임이 없다.
 */
const KEY = 'mp-theme'
const ORDER = ['system', 'light', 'dark']

function read() {
  try {
    const v = localStorage.getItem(KEY)
    return ORDER.includes(v) ? v : 'system'
  } catch {
    return 'system'
  }
}

const preference = ref(read())
const media = typeof window !== 'undefined' && window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null

function apply() {
  const dark = preference.value === 'dark' || (preference.value === 'system' && !!media?.matches)
  document.documentElement.dataset.theme = dark ? 'dark' : 'light'
}

media?.addEventListener?.('change', () => {
  if (preference.value === 'system') apply()
})

export function useTheme() {
  function set(value) {
    preference.value = ORDER.includes(value) ? value : 'system'
    try {
      localStorage.setItem(KEY, preference.value)
    } catch {
      // 저장이 막힌 브라우저(사생활 보호 모드 등)는 이번 화면에서만 적용
    }
    apply()
  }
  function cycle() {
    set(ORDER[(ORDER.indexOf(preference.value) + 1) % ORDER.length])
  }
  return { preference, set, cycle }
}
