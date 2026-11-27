#!/usr/bin/env bash
# 비밀값(.env) 들을 암호를 걸어 한 파일(secrets.enc)로 묶어 git 으로 옮긴다.
#   잠그기 (키를 바꾼 뒤):  bash scripts/secrets.sh lock     → secrets.enc 를 커밋
#   풀기   (새 PC, pull 후): bash scripts/secrets.sh unlock   → .env 파일들이 제자리에 생김
# 암호는 실행할 때 직접 입력한다 (어디에도 저장하지 않음). 잊으면 복구할 수 없으니 따로 보관.
# 필요한 것: openssl (Git for Windows 의 Git Bash 에 들어 있음)
set -euo pipefail
cd "$(dirname "$0")/.."

FILES=(backend/.env .env frontend/.env.local)
OUT=secrets.enc
CIPHER=(-aes-256-cbc -pbkdf2 -iter 300000 -salt -a)

case "${1:-}" in
  lock)
    present=()
    for f in "${FILES[@]}"; do [ -f "$f" ] && present+=("$f"); done
    [ ${#present[@]} -gt 0 ] || { echo "묶을 .env 파일이 없음"; exit 1; }
    tar -cf - "${present[@]}" | openssl enc "${CIPHER[@]}" -out "$OUT"
    echo "잠금: ${present[*]} → $OUT (이제 git add $OUT 후 커밋)"
    ;;
  unlock)
    [ -f "$OUT" ] || { echo "$OUT 이 없음 (git pull 먼저)"; exit 1; }
    for f in "${FILES[@]}"; do
      [ -f "$f" ] && cp "$f" "$f.bak" && echo "기존 $f → $f.bak 로 보관"
    done
    openssl enc -d "${CIPHER[@]}" -in "$OUT" | tar -xf -
    echo "풀기 완료: ${FILES[*]}"
    ;;
  *)
    echo "사용법: bash scripts/secrets.sh lock|unlock"; exit 1 ;;
esac
