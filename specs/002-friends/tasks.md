# Tasks: 친구 · 그룹 · 자주 만난 친구 (W-4)

`BE/` = `backend/src/main/java/com/example/meetpoint/`, `BT/` = `backend/src/test/java/com/example/meetpoint/`, `FE/` = `frontend/src/`

## Phase 1: Setup

- [x] T001 `backend/src/main/resources/db/migration/V18__friends.sql` (R1 ~ R3, R5)
- [x] T002 `BE/common/security/RateLimiter.java` `FRIEND_WRITE`(시간당 60)

## Phase 2: US1 친구 맺기 · US2 그룹 · US3 순위

- [x] T003 `BE/friend/FriendRepository.java` 코드 · 요청 · 관계 · 그룹 · 순위 질의
- [x] T004 `BE/friend/FriendService.java` 규칙(자기 코드 · 없는 코드 · 이미 친구 · 반대 요청 · 상한)
- [x] T005 `BE/friend/FriendController.java` · `FriendDtos.java`
- [x] T006 [P] `BT/friend/FriendFlowTest.java` 실제 HTTP: 요청 · 수락 · 거절 · 취소 · 반대 요청 · 끊기 · 그룹 · 남의 그룹 404 · 순위 · 로그인 필요 · 응답에 회원 번호 없음

## Phase 3: US4 초대 (P3)

- [x] T007 `POST /api/meetings/{share}/invites`, 내 모임에 초대 표시
- [x] T008 [P] 초대 테스트 (방장만, 친구만)

## Phase 4: 화면

- [x] T009 `FE/api/friendApi.js`, `FE/views/FriendsView.vue` (코드 · 요청 · 그룹 칩 · 순위 목록 · 그룹 정하기), 라우터 · 상단 메뉴

## Phase 5: Polish

- [x] T010 전체 테스트 `--rerun`, WBS · PROGRESS · WORKLOG
