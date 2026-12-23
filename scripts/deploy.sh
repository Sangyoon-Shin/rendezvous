#!/usr/bin/env bash
# 운영 서버 배포 (W-9.1). EC2 의 저장소 폴더에서 실행한다. 여러 번 실행해도 된다.
#
#   bash scripts/deploy.sh            # origin/master 를 받아 빌드 · 재시작
#   bash scripts/deploy.sh --no-pull  # 지금 폴더 그대로 빌드 · 재시작 (서버에서 직접 고쳐 볼 때)
#
# GitLab CI 는 master 에 병합되면 이 스크립트를 부른다 (.gitlab-ci.yml). 키 파일(.env 세 개)은 git 에 없고
# 서버에서 한 번 scripts/secrets.sh unlock 으로 만들어 둔다 (scripts/server-setup.sh).
set -euo pipefail
cd "$(dirname "$0")/.."
step() { printf '\n== %s\n' "$*"; }
fail() { printf '\n!! %s\n' "$*" >&2; exit 1; }
COMPOSE="docker compose -f docker-compose.prod.yml"

[ -f .env ] && [ -f backend/.env ] && [ -f frontend/.env.local ] || fail "키 파일이 없음: bash scripts/secrets.sh unlock 먼저"
grep -q '^DOMAIN=' .env || fail "루트 .env 에 DOMAIN=주소.duckdns.org 를 넣어 주세요"
DOMAIN=$(grep '^DOMAIN=' .env | cut -d= -f2-)

if [ "${1:-}" != "--no-pull" ]; then
  step "1/5 최신 master 받기"
  git fetch --quiet origin master
  before=$(git rev-parse --short HEAD)
  git reset --quiet --hard origin/master
  echo "$before → $(git rev-parse --short HEAD) ($(git log -1 --format=%s))"
fi

step "2/5 이미지 빌드 (백엔드 · 화면)"
$COMPOSE build --pull

step "3/5 재시작 (바뀐 컨테이너만)"
$COMPOSE up -d --remove-orphans

step "4/5 역 데이터 적재 (처음 한 번 또는 data/build 가 바뀌었을 때)"
for i in $(seq 1 60); do
  [ "$(docker inspect -f '{{.State.Health.Status}}' meetpoint-backend 2>/dev/null)" = healthy ] && break
  sleep 3
done
[ "$(docker inspect -f '{{.State.Health.Status}}' meetpoint-backend 2>/dev/null)" = healthy ] \
  || { $COMPOSE logs --tail 60 backend; fail "백엔드가 뜨지 않음 (위 로그)"; }
STAMP=.deploy-data-stamp
SUM=$(cat data/build/*.json | sha256sum | cut -c1-16)
if [ "$(cat "$STAMP" 2>/dev/null)" != "$SUM" ]; then
  python3 -m pipeline.db.load_stage1 | tail -2
  echo "$SUM" > "$STAMP"
  # 백엔드는 처음 요청 때 읽은 데이터를 계속 쓴다: 적재 전에 읽었을 수 있어 다시 띄운다
  $COMPOSE restart backend
else
  echo "바뀐 것 없음"
fi

step "5/5 확인"
for i in $(seq 1 20); do
  code=$(curl -s -o /dev/null -w '%{http_code}' "https://$DOMAIN/api/health" || true)
  [ "$code" = 200 ] && break
  sleep 3
done
echo "https://$DOMAIN/api/health → $code"
docker image prune -f >/dev/null
[ "$code" = 200 ] || fail "외부 주소 확인 실패 (DuckDNS IP · 보안 그룹 80/443 · docker compose logs web)"
echo "배포 끝: https://$DOMAIN"
