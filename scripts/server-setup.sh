#!/usr/bin/env bash
# EC2(Ubuntu 24.04) 처음 한 번 설정 (W-9.1). 저장소를 clone 한 폴더에서 ubuntu 사용자로 실행한다.
#
#   bash scripts/server-setup.sh                 # Docker · 스왑 · 키 복원 · 도메인 · 첫 배포
#   bash scripts/server-setup.sh --runner        # + GitLab Runner 설치 · 등록 (master 병합 → 자동 배포)
#   bash scripts/server-setup.sh --auto-pull     # Runner 를 못 쓸 때: 2분마다 master 를 확인해 바뀌면 배포
#
# 암호 · 토큰은 직접 입력한다 (화면에 남기지 않음). 여러 번 실행해도 된다.
set -euo pipefail
cd "$(dirname "$0")/.."
REPO_DIR=$(pwd)
DEPLOY_USER=$(id -un)
step() { printf '\n== %s\n' "$*"; }

step "1/6 기본 프로그램 (git · python3 · curl)"
sudo apt-get update -qq
sudo apt-get install -y -qq git python3 curl ca-certificates >/dev/null

step "2/6 Docker"
if ! command -v docker >/dev/null; then
  curl -fsSL https://get.docker.com | sudo sh >/dev/null
fi
sudo usermod -aG docker "$DEPLOY_USER"
sudo systemctl enable --now docker >/dev/null
docker --version 2>/dev/null || sudo docker --version

step "3/6 스왑 2GB (4GB 서버에서 빌드 · 테스트할 때 메모리 여유)"
if ! sudo swapon --show | grep -q /swapfile; then
  sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile >/dev/null && sudo swapon /swapfile
  echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
fi
free -h | head -2

step "4/6 키 파일 (.env 세 개)"
if [ -f .env ] && [ -f backend/.env ] && [ -f frontend/.env.local ]; then
  echo "이미 있음"
else
  echo "secrets.enc 를 풉니다. 팀 암호를 입력하세요."
  bash scripts/secrets.sh unlock
fi

step "5/6 도메인"
if ! grep -q '^DOMAIN=' .env; then
  read -rp "DuckDNS 주소 (예: rendezvous.duckdns.org): " domain
  printf '\n# 운영 도메인 (W-9.1)\nDOMAIN=%s\n' "$domain" >> .env
fi
grep '^DOMAIN=' .env

step "6/6 첫 배포"
sudo -u "$DEPLOY_USER" -g docker bash scripts/deploy.sh --no-pull

if [ "${1:-}" = "--runner" ]; then
  step "GitLab Runner (shell)"
  if ! command -v gitlab-runner >/dev/null; then
    curl -fsSL https://packages.gitlab.com/install/repositories/runner/gitlab-runner/script.deb.sh | sudo bash >/dev/null
    sudo apt-get install -y -qq gitlab-runner >/dev/null
  fi
  sudo usermod -aG docker gitlab-runner
  # Runner 는 배포 스크립트만 이 사용자로 실행할 수 있다
  echo "gitlab-runner ALL=($DEPLOY_USER) NOPASSWD: $REPO_DIR/scripts/deploy.sh" | sudo tee /etc/sudoers.d/rendezvous-deploy >/dev/null
  sudo chmod 440 /etc/sudoers.d/rendezvous-deploy
  echo "GitLab → Settings → CI/CD → Runners → New project runner (태그: rendezvous) 에서 받은 토큰(glrt-...)을 붙여 넣으세요."
  read -rsp "Runner 토큰: " token; echo
  sudo gitlab-runner register --non-interactive --url https://lab.ssafy.com --token "$token" \
    --executor shell --description "rendezvous-ec2"
  echo "DEPLOY_DIR=$REPO_DIR / DEPLOY_USER=$DEPLOY_USER 를 GitLab CI/CD 변수로 넣거나 .gitlab-ci.yml 기본값을 그대로 쓰세요."
fi

if [ "${1:-}" = "--auto-pull" ]; then
  step "자동 받기 (2분마다)"
  sed -e "s#__DIR__#$REPO_DIR#g" -e "s#__USER__#$DEPLOY_USER#g" deploy/rendezvous-autodeploy.service \
    | sudo tee /etc/systemd/system/rendezvous-autodeploy.service >/dev/null
  sudo cp deploy/rendezvous-autodeploy.timer /etc/systemd/system/
  sudo systemctl daemon-reload && sudo systemctl enable --now rendezvous-autodeploy.timer
  systemctl list-timers rendezvous-autodeploy.timer --no-pager | head -3
fi
printf '\n끝. 다시 로그인하면 sudo 없이 docker 를 쓸 수 있어요.\n'
