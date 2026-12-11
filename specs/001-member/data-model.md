# Data Model: 001-member

Flyway `V13__member_and_saved_place.sql` 한 파일로 추가한다. 기존 마이그레이션(V1~V12)은 고치지 않는다(헌법 개발 규칙).

## 새 테이블

### member

| 컬럼 | 타입 | 제약 | 설명 |
| --- | --- | --- | --- |
| `id` | BIGSERIAL | PK | |
| `kakao_id` | VARCHAR(32) | NOT NULL, UNIQUE | 카카오 회원번호. 개발용 로그인은 `dev-` 접두어 |
| `nickname` | VARCHAR(20) | NOT NULL | 랑데부 닉네임 (1~20자, FR-007) |
| `created_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() | 가입일 |
| `last_login_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() | 마지막 로그인 |

- 탈퇴 = 행 삭제. 카카오 정보(이메일 · 사진 · 토큰)는 저장하지 않는다(FR-003, FR-021).
- 동시 첫 로그인: `INSERT ... ON CONFLICT (kakao_id) DO UPDATE SET last_login_at = now() RETURNING id`로 회원 하나만 생긴다.

### saved_place

| 컬럼 | 타입 | 제약 | 설명 |
| --- | --- | --- | --- |
| `id` | BIGSERIAL | PK | |
| `member_id` | BIGINT | NOT NULL, FK → member ON DELETE CASCADE | |
| `label` | VARCHAR(20) | NOT NULL | 이름 (집 · 회사 · 직접 입력) |
| `display_name` | VARCHAR(100) | NOT NULL | 장소 검색 결과 이름 (예: "○○역 2호선") |
| `point` | geometry(Point, 4326) | NOT NULL | 좌표 (본인 응답에만, 로그 · 기록 금지, FR-026) |
| `created_at` / `updated_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() | |

- 회원당 10개 상한은 서비스에서 확인(`app.member.saved-place-limit`, 기본 10).
- 인덱스: `saved_place_member_idx (member_id)`.

### member_meeting_link (V14, research R11)

| 컬럼 | 타입 | 제약 | 설명 |
| --- | --- | --- | --- |
| `member_id` | BIGINT | PK, FK → member ON DELETE CASCADE | |
| `meeting_id` | BIGINT | PK, FK → meeting ON DELETE CASCADE | |
| `share_token` | VARCHAR(64) | NOT NULL | 그 회원이 이미 가진 공유 토큰 (본인 내 모임 목록에서만) |
| `linked_at` | TIMESTAMPTZ | NOT NULL DEFAULT now() | |

- 기록 시점: 회원이 모임을 만들 때, 회원으로 참여할 때, 비회원 참여를 연결(claim)할 때.

## 기존 테이블 변경

### meeting

| 추가 컬럼 | 타입 | 설명 |
| --- | --- | --- |
| `owner_member_id` | BIGINT NULL, FK → member ON DELETE SET NULL | 방장 회원. V13 이후 새 모임은 서비스에서 필수. 예전 모임은 NULL(주최자 토큰으로 관리) |

- 인덱스: `meeting_owner_idx (owner_member_id)`.
- 탈퇴는 "확정 전 주최 모임 없음"을 먼저 확인하므로, SET NULL은 확정된 모임에만 일어난다.

### participant

| 추가 컬럼 | 타입 | 설명 |
| --- | --- | --- |
| `member_id` | BIGINT NULL, FK → member ON DELETE SET NULL | 회원 참여면 회원. 비회원 참여는 NULL |

- 한 회원은 한 모임에 참여자 하나: `CREATE UNIQUE INDEX participant_member_once ON participant (meeting_id, member_id) WHERE member_id IS NOT NULL`.
- 탈퇴 시 SET NULL → 참여자 이름은 모임에 남는다(US6-3).

## 권한 판단 (R5)

```
Actor = (bearer 토큰 | null, 로그인 회원 id | null)

isHost(meeting, actor) =
    meeting.owner_member_id != null ? meeting.owner_member_id == actor.memberId
                                    : hash(actor.bearer) == meeting.host_token_hash   -- 예전 모임만

isSelf(participant, actor) =
    (participant.member_id != null && participant.member_id == actor.memberId)
    || hash(actor.bearer) == participant.token_hash
```

## 상태 변화

- 회원: 없음 → (첫 카카오 로그인) 가입 → (로그인 · 로그아웃 반복) → (탈퇴) 삭제
- 탈퇴 가능 조건: `owner_member_id = 나`이면서 `confirmed_at IS NULL`인 모임이 0개
- 비회원 참여 → 회원 연결: 같은 브라우저의 참여자 토큰 + 로그인 세션으로 `participant.member_id`를 채운다(그 모임에 내가 이미 회원 참여자가 있으면 거부).

## 내 모임 목록 질의

```
주최: meeting WHERE owner_member_id = :me
참여: meeting JOIN participant ON participant.meeting_id = meeting.id WHERE participant.member_id = :me
→ UNION, 역할(HOST/PARTICIPANT) 표시, created_at DESC
```
상태: `confirmed_at` 있으면 확정됨(+ `confirmed_station_name`), 없으면 진행 중.
