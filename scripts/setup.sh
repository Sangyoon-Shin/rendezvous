#!/usr/bin/env bash
# 새 PC 한 번에 설정 (git pull 직후). 여러 번 실행해도 된다 — 이미 된 단계는 건너뛴다.
#
#   bash scripts/setup.sh              # 키 복원 → DB → 마이그레이션 → 역 데이터 적재 → 프론트 패키지
#   bash scripts/setup.sh --reset-db   # 로컬 DB 를 지우고 처음부터 (Flyway 검증 오류가 날 때, 모임·추천 기록도 지워짐)
#
# 필요한 것: Git Bash(Windows) 또는 bash(macOS), Docker, JDK 21, Python 3.9+, Node.js 20+, openssl
# 키 복원(secrets.enc 가 있을 때)은 암호를 직접 입력해야 한다. 없으면 .env.example 을 복사한다. 끝나면 서버 실행 방법을 출력한다.
set -euo pipefail
cd "$(dirname "$0")/.."

RESET_DB=false
[ "${1:-}" = "--reset-db" ] && RESET_DB=true

step() { printf '\n== %s\n' "$*"; }
fail() { printf '\n!! %s\n' "$*" >&2; exit 1; }
PY=$(command -v python3 || command -v python || true)
[ -n "$PY" ] || fail "Python 3 가 없음"

step "1/6 git 커밋 전 비밀값 검사 훅"
git config core.hooksPath .githooks
echo "core.hooksPath = .githooks"

step "2/6 API 키 (.env 세 파일)"
if [ -f backend/.env ] && [ -f .env ] && [ -f frontend/.env.local ]; then
  echo "이미 있음 (바꾸려면 bash scripts/secrets.sh unlock)"
elif [ -f secrets.enc ]; then
  echo "secrets.enc 를 풉니다. 암호를 입력하세요."
  bash scripts/secrets.sh unlock
else
  # secrets.enc 가 없는 저장소(공개 사본 등): 양식을 복사하고 키는 직접 넣는다
  [ -f .env ] || cp .env.example .env
  [ -f backend/.env ] || cp backend/.env.example backend/.env
  [ -f frontend/.env.local ] || cp frontend/.env.example frontend/.env.local
  echo "양식(.env.example)을 복사했습니다. 키 없이도 TRANSIT_PROVIDER=estimate 로 추정 추천은 됩니다."
  echo "카카오 실제 경로·가게·지도는 backend/.env 의 KAKAO_REST_API_KEY 와 frontend/.env.local 의 VITE_KAKAO_MAP_APP_KEY 가 필요합니다."
fi

step "3/6 DB (Docker, meetpoint-db)"
command -v docker >/dev/null || fail "docker 가 없음 (Windows: Docker Desktop, macOS: brew install colima docker docker-compose && colima start)"
if $RESET_DB; then
  echo "로컬 DB 를 지웁니다 (볼륨 meetpoint-db-data)"
  docker compose down -v
fi
docker compose up -d db
for i in $(seq 1 60); do
  status=$(docker inspect -f '{{.State.Health.Status}}' meetpoint-db 2>/dev/null || echo none)
  [ "$status" = healthy ] && break
  sleep 2
done
[ "$status" = healthy ] || fail "DB 가 healthy 가 되지 않음 (docker logs meetpoint-db)"
echo "healthy"

step "4/6 DB 마이그레이션 (Flyway, 백엔드를 한 번 띄웠다가 바로 끝냄)"
LOG=backend/build/setup-migrate.log
mkdir -p backend/build
if ! (cd backend && ./gradlew -q bootRun --args='--spring.profiles.active=local --migrate-only') >"$LOG" 2>&1; then
  if grep -qiE "validate failed|failed validation|checksum mismatch" "$LOG"; then
    fail "이 PC 의 DB 가 예전 마이그레이션 번호로 만들어져 있음 (D-61). bash scripts/setup.sh --reset-db 로 다시 실행"
  fi
  tail -20 "$LOG" >&2
  fail "마이그레이션 실패 (전체 로그: $LOG)"
fi
grep -E "DbMigrate" "$LOG" | sed 's/.*DbMigrate *: //' || true

step "5/6 역 데이터 적재 (data/build/*.json → DB)"
"$PY" -m pipeline.db.load_stage1 | tail -2

step "6/6 프론트 패키지"
if [ -d frontend/node_modules ]; then
  echo "이미 있음"
else
  (cd frontend && npm install --no-fund --no-audit | tail -2)
fi

cat <<'EOF'

== 끝. 서버 실행 (터미널 두 개)
  cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'   # http://localhost:8080
  cd frontend && npm run dev                                                # http://localhost:5173
EOF
