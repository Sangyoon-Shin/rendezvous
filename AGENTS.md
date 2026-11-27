# 작업 안내 (Codex·Claude 등 AI 도구와 사람 공통)

## 시작할 때

1. **[docs/PROGRESS.md](docs/PROGRESS.md)를 먼저 읽는다.** 목표, 단계별 현황, 진행 중인 작업(미커밋 포함), 다음 할 일이 있다.
2. 진행 중인 작업이 있으면 그것부터 이어받는다. 자세한 경위는 [docs/WORKLOG.md](docs/WORKLOG.md) 맨 위 항목.
3. 설계 판단은 [명세서 v2.5](docs/MeetPoint_spec_v2.5.md), 이미 정한 것은 [stage1-decisions.md](docs/stage1-decisions.md)(D-번호)를 따른다.

## 작업하면서

- **작업 단위가 끝날 때마다 기록한다** (커밋 전에):
  - `docs/PROGRESS.md` — 4절 "진행 중인 작업", 3절 기능 요약, 5절 다음 할 일, "마지막 갱신" 날짜
  - `docs/WORKLOG.md` — 날짜 아래 새 항목(무엇을·왜·확인한 것·남은 것), 최신이 위
  - 새 규칙·가설 값을 정했으면 `docs/stage1-decisions.md` 에 D-번호로 추가
- 다른 PC에서 이어 할 수 있게, 끝내지 못한 작업도 PROGRESS 4절에 "어디까지 했고 무엇이 남았는지" 적는다.
- 사용자에게는 한국어로 답한다. 커밋 메시지는 영어, 코드 주석·문서는 한국어 (저장소 관례).

## 지켜야 할 것

- **API 키·비밀번호는 `backend/.env`, `frontend/.env.local` 에만.** `.env.example` 은 git 에 올라가는 양식이라 비워 둔다. 커밋 전 `python3 tools/git/check_secrets.py` (훅: `git config core.hooksPath .githooks`).
- 원본 출발 좌표는 응답·로그·스냅샷에 넣지 않는다 (명세서 15.2). 다른 참여자는 "○○역 근처"와 탑승 구간까지만 (D-59).
- 카카오 응답(경로·장소)은 저장하지 않는다 (명세서 17.4, 약관 확인 전).
- `station_group` 을 다른 테이블에서 외래 키로 참조하지 않는다 — `pipeline.db.load_stage1` 이 TRUNCATE 로 다시 채운다 (D-54).
- 테스트: [docs/PROGRESS.md 8절](docs/PROGRESS.md#8-테스트).
