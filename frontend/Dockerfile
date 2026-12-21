# 화면 빌드 + 웹 서버(Caddy) 이미지 (W-9.1).
# Caddy 가 HTTPS 인증서를 Let's Encrypt 에서 자동으로 받고(갱신 포함), 화면 파일을 주고, /api 등은 백엔드로 넘긴다.
# frontend/.env.local 의 VITE_ 값(카카오 지도 JS 키 등 공개 값)이 빌드에 들어간다.
FROM node:20-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-fund --no-audit
COPY . .
RUN npm run build

FROM caddy:2-alpine
COPY --from=build /src/dist /srv
COPY deploy/Caddyfile /etc/caddy/Caddyfile
