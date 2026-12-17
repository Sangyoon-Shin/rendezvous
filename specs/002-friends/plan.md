# Implementation Plan: 친구 · 그룹 · 자주 만난 친구 (W-4)

**Branch**: `002-friends` | **Date**: 2026-12-17 | **Spec**: [spec.md](spec.md)

## Summary

`friend` 패키지를 새로 만든다. 친구 관계 · 요청 · 그룹 · 초대는 새 테이블(Flyway V18), 순위는 기존 `meeting.confirmed_at` · `participant.member_id` · `meeting.owner_member_id` 를 세는 질의 하나로 계산한다(저장하지 않음). 화면은 지금 구조(`components/base`)로 친구 화면 하나를 만들고, 모바일 디자인(W-9.6)이 합의되면 그 모양으로 옮긴다.

## Technical Context

- 추가 의존성 없음. JdbcTemplate (001-member 저장소와 같은 방식).
- 권한: `/api/me/**` 는 이미 로그인 필요(SecurityConfig). 모임 초대는 `MeetingService.requireHost`.
- 테스트: 실제 HTTP(개발용 로그인 회원 둘) — 요청 · 수락 · 그룹 · 순위 · 초대 · 권한.

## Constitution Check

| 원칙 | 판정 | 근거 |
| --- | --- | --- |
| III. 개인정보 | ✅ | 친구에게는 닉네임 · 코드만. 회원 번호 · 출발지 · 내 장소 없음. 그룹 · 순위는 본인만 |
| V. LLM | — | 쓰지 않음 |
| VII. 단순하게 | ✅ | 순위는 저장하지 않고 질의로 계산 |

## 설계

- **R1 친구 코드**: `member.friend_code` (UNIQUE, NULL 허용). 처음 조회 때 `SecureRandom` 으로 8자(`ABCDEFGHJKLMNPQRSTUVWXYZ23456789`)를 만들고 충돌하면 다시. 코드 공간 32^8 ≈ 1조라 요청 제한과 함께 무작위 대입이 어렵다.
- **R2 관계**: `friendship(member_low, member_high)` CHECK low < high. 요청은 `friend_request(from_member, to_member)` — 반대 방향 요청이 있으면 요청 대신 바로 친구.
- **R3 그룹**: `friend_group(id, owner_member, name)` UNIQUE(owner, name), `friend_group_member(group_id, friend_member)`. 친구를 끊으면 양쪽 그룹에서 지운다.
- **R4 순위**: 올해 확정 모임에서 "나"와 "친구"가 둘 다 (참여자 회원 또는 방장)인 모임 수. 친구 목록 질의 안에서 함께 센다.
- **R5 초대 (P3)**: `meeting_invite(meeting_id, member_id, invited_by)`. 방장이 친구 코드로 초대 → 그 회원의 `member_meeting_link` 에 공유 토큰을 넣고(내 모임에서 열 수 있게) 초대 행을 남긴다. 내 모임 목록 조건에 "초대받음"을 더한다.

## API

| 메서드 · 경로 | 설명 |
| --- | --- |
| `GET /api/me/friends` | `{code, friends[{code, nickname, groups[ids], metCount}], received[{code, nickname}], sent[...], groups[{id, name, count}]}` |
| `POST /api/me/friends/requests` `{code}` | 요청 (반대 요청이 있으면 바로 친구) → `{status: REQUESTED|FRIENDS}` |
| `POST /api/me/friends/requests/{code}/accept` | 받은 요청 수락 |
| `DELETE /api/me/friends/requests/{code}` | 받은 요청 거절 또는 보낸 요청 취소 |
| `DELETE /api/me/friends/{code}` | 친구 끊기 |
| `POST /api/me/friends/groups` `{name}` · `PATCH …/groups/{id}` · `DELETE …/groups/{id}` | 그룹 |
| `PUT /api/me/friends/{code}/groups` `{groupIds}` | 친구의 그룹 정하기 |
| `POST /api/meetings/{share}/invites` `{codes}` | 방장이 친구 초대 (P3) |

## Project Structure

```text
backend/src/main/java/com/example/meetpoint/friend/
├── FriendController.java   FriendService.java   FriendRepository.java   FriendDtos.java
backend/src/main/resources/db/migration/V18__friends.sql
frontend/src/views/FriendsView.vue, src/api/friendApi.js, router
```
