/**
 * Tailwind 설정 (W-9.6, frontend/DESIGN.md 2 · 6장). 색은 assets/main.css 의 CSS 변수를 읽기만 한다 — 다크 모드는 변수만 바뀐다.
 * preflight(기본 리셋)는 끈다: 기존 화면은 main.css 리셋 위에서 그려져 있어서, 켜면 제목 · 목록 모양이 한꺼번에 바뀐다.
 */
/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{vue,js}'],
  // container 도 끈다: Tailwind 의 .container(1280px 등)가 main.css 의 .container(1080px)를 덮어 웹에서 본문이 위 메뉴보다 넓어졌다
  corePlugins: { preflight: false, container: false },
  theme: {
    extend: {
      colors: {
        bg: 'var(--color-bg)',
        surface: 'var(--color-surface)',
        ink: { DEFAULT: 'var(--color-text)', muted: 'var(--color-text-muted)' },
        line: 'var(--color-border)',
        fill: 'var(--color-fill)',
        accent: 'var(--color-brand)',
      },
      fontFamily: { wm: ['Pacifico', 'cursive'] },
      borderRadius: { card: '20px', sheet: '24px', btn: '16px' },
    },
  },
  plugins: [],
}
