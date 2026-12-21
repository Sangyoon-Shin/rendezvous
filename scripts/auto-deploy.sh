#!/usr/bin/env bash
# Runner 없이 자동 반영 (W-9.1): origin/master 가 바뀌었을 때만 deploy.sh 를 부른다. systemd 타이머가 2분마다 실행.
set -euo pipefail
cd "$(dirname "$0")/.."
git fetch --quiet origin master
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/master)" ] && exit 0
exec bash scripts/deploy.sh
