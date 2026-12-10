import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    strictPort: true,
    // 백엔드(8080)를 같은 출처로 보이게 한다 (001-member research R3): 로그인 세션 쿠키 · CSRF 토큰이
    // 기본 동작 그대로 쓰이고, 카카오 Redirect URI 도 http://localhost:5173/login/oauth2/code/kakao 하나로 된다.
    // Host 를 바꾸지 않아(changeOrigin: false) 백엔드가 만드는 redirect-uri 가 5173 주소가 된다.
    proxy: {
      '/api': { target: 'http://localhost:8080', changeOrigin: false },
      '/oauth2': { target: 'http://localhost:8080', changeOrigin: false },
      '/login/oauth2': { target: 'http://localhost:8080', changeOrigin: false },
    },
  },
})
