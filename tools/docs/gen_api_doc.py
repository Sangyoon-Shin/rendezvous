"""OpenAPI(JSON) + 아래 수동 메타데이터(A: 분류 · 설명 · 권한 · 성공 코드 · 요구사항)로 artifact/API.md 를 만든다.

사용: 백엔드를 띄운 뒤
    curl -s localhost:8080/v3/api-docs -o /tmp/openapi.json
    python3 tools/docs/gen_api_doc.py /tmp/openapi.json artifact/API.md
엔드포인트를 추가 · 변경하면 A 목록도 고친다. 끝에 목록과 OpenAPI 의 차이를 출력한다.
"""
import json, sys

spec = json.load(open(sys.argv[1]))
S = spec['components']['schemas']
out_path = sys.argv[2]

# (분류, 메서드, 경로, 이름, 설명, 권한, 성공코드, 요구사항)
A = [
 ("인증", "GET", "/oauth2/authorization/kakao", "카카오 로그인 시작", "카카오 로그인 화면으로 보낸다. 처음 로그인하면 회원으로 가입된다.", "공개", "302", "F1305, F1309"),
 ("인증", "GET", "/login/oauth2/code/kakao", "카카오 로그인 콜백", "카카오가 돌려보내는 주소. 회원을 만들거나 찾은 뒤 세션을 만들고 원래 화면으로 보낸다.", "공개", "302", "F1305, F1309"),
 ("인증", "POST", "/api/auth/logout", "로그아웃", "세션을 끊는다.", "로그인", "204", "F1309"),
 ("인증", "POST", "/api/auth/dev-login", "개발용 로그인", "카카오 키 없이 시험할 때만 켠다 (`DEV_LOGIN_ENABLED=true`). 배포에서는 꺼진다.", "공개(개발)", "200", "-"),
 ("회원", "GET", "/api/me", "내 정보 조회", "로그인한 회원의 기본 정보.", "로그인", "200", "F1306"),
 ("회원", "PATCH", "/api/me", "내 정보 수정", "닉네임만 바꿀 수 있다 (카카오 회원번호·가입일은 수정 불가).", "로그인", "200", "F1307"),
 ("회원", "DELETE", "/api/me", "회원 탈퇴", "카카오 연결을 끊고 회원을 지운다. 주최 중인 모임이 남아 있으면 409.", "로그인", "204", "F1308"),
 ("회원", "GET", "/api/me/meetings", "내 모임 목록", "내가 만들었거나 참여·초대받은 모임.", "로그인", "200", "F1302"),
 ("회원", "GET", "/api/me/places", "내 장소 목록", "자주 쓰는 출발지(집, 회사 등).", "로그인", "200", "F1321"),
 ("회원", "POST", "/api/me/places", "내 장소 추가", "개수 상한을 넘으면 409.", "로그인", "201", "F1321"),
 ("회원", "PATCH", "/api/me/places/{id}", "내 장소 수정", "", "로그인", "200", "F1321"),
 ("회원", "DELETE", "/api/me/places/{id}", "내 장소 삭제", "", "로그인", "204", "F1321"),
 ("회원", "POST", "/api/me/participations/claim", "비회원 참여를 내 계정에 연결", "로그인 전에 참여자 토큰으로 참여한 기록을 회원에 붙인다.", "로그인", "200", "F1322"),
 ("친구", "GET", "/api/me/friends", "친구 화면 조회", "내 친구 코드, 친구, 받은·보낸 요청, 그룹.", "로그인", "200", "F1323"),
 ("친구", "POST", "/api/me/friends/requests", "친구 요청", "상대 친구 코드로 요청한다. 상대도 나에게 요청했으면 바로 친구가 된다.", "로그인", "200", "F1323"),
 ("친구", "POST", "/api/me/friends/requests/{code}/accept", "친구 요청 수락", "", "로그인", "200", "F1323"),
 ("친구", "DELETE", "/api/me/friends/requests/{code}", "친구 요청 취소·거절", "", "로그인", "204", "F1323"),
 ("친구", "DELETE", "/api/me/friends/{code}", "친구 끊기", "", "로그인", "204", "F1323"),
 ("친구", "PUT", "/api/me/friends/{code}/favorite", "즐겨찾기 설정", "", "로그인", "204", "F1324"),
 ("친구", "PUT", "/api/me/friends/{code}/groups", "친구의 그룹 지정", "보낸 그룹 목록으로 통째로 바꾼다.", "로그인", "204", "F1324"),
 ("친구", "POST", "/api/me/friends/groups", "그룹 만들기", "", "로그인", "201", "F1324"),
 ("친구", "PATCH", "/api/me/friends/groups/{id}", "그룹 이름 바꾸기", "", "로그인", "204", "F1324"),
 ("친구", "DELETE", "/api/me/friends/groups/{id}", "그룹 삭제", "", "로그인", "204", "F1324"),
 ("친구", "POST", "/api/meetings/{shareToken}/invites", "친구를 모임에 초대", "초대받은 친구의 \"내 모임\"에 표시된다.", "방장", "200", "F1325"),
 ("모임", "POST", "/api/meetings", "모임 만들기", "목적·제목·일정 방식을 정해 만든다. 응답의 `shareToken` 이 참여 링크가 된다.", "로그인", "201", "F1301"),
 ("모임", "GET", "/api/meetings/{shareToken}", "모임 조회", "참여자, 최근 추천, 투표·확정, 일정 요약. 참여자 토큰을 보내면 `me` 표시.", "링크 소유자", "200", "F1302"),
 ("모임", "PATCH", "/api/meetings/{shareToken}", "모임 수정", "목적·제목·직접 입력 목적.", "방장", "200", "F1303"),
 ("모임", "DELETE", "/api/meetings/{shareToken}", "모임 삭제", "참여자·추천·투표까지 함께 지운다.", "방장", "204", "F1304"),
 ("참여자", "POST", "/api/meetings/{shareToken}/participants", "모임 참여", "닉네임·출발지·이동 조건을 넣는다. 비회원도 가능하며, 응답의 `participantToken` 으로 이후 본인을 확인한다.", "링크 소유자", "201", "F1311"),
 ("참여자", "POST", "/api/meetings/{shareToken}/participants/by-host", "방장이 참여자 대신 추가", "", "방장", "201", "F1313"),
 ("참여자", "PATCH", "/api/participants/{id}", "참여자 조건 수정", "보낸 항목만 바꾼다. `clear…` 로 제한 해제.", "본인 또는 대리 등록한 방장", "200", "F1312"),
 ("참여자", "DELETE", "/api/participants/{id}", "참여자 빼기", "", "본인·방장", "204", "F1312"),
 ("추천", "POST", "/api/meetings/{shareToken}/recommendations", "모임 추천 시작", "비동기 작업을 만들고 바로 돌려준다. 진행 상황은 추천 조회로 확인.", "방장", "202", "F1331, F1333"),
 ("추천", "GET", "/api/recommendations/{id}", "모임 추천 조회", "진행 단계·결과 카드. `X-Share-Token` 필수.", "링크 소유자", "200", "F1331, F1332, F1333"),
 ("투표·확정", "POST", "/api/meetings/{shareToken}/vote", "장소 투표", "가장 최근 추천의 후보 중 하나에 한 표. 다시 보내면 바뀐다.", "참여자", "200", "F1315"),
 ("투표·확정", "DELETE", "/api/meetings/{shareToken}/vote", "투표 취소", "", "참여자", "200", "F1315"),
 ("투표·확정", "POST", "/api/meetings/{shareToken}/confirmation", "장소 확정", "", "방장", "200", "F1316"),
 ("투표·확정", "DELETE", "/api/meetings/{shareToken}/confirmation", "장소 확정 취소", "", "방장", "200", "F1316"),
 ("일정", "GET", "/api/meetings/{shareToken}/schedule", "일정 조회", "후보 날짜, 30분 단위 가능 시간 표, 모두 되는 시간, 참석 여부.", "링크 소유자", "200", "F1317, F1318"),
 ("일정", "PUT", "/api/meetings/{shareToken}/schedule", "일정 방식 변경", "날짜 투표(POLL) 또는 방장 지정(HOST).", "방장", "200", "F1317"),
 ("일정", "PUT", "/api/participants/{id}/availability", "가능 시간 입력", "날짜별로 시간대·종일·불가를 넣는다.", "본인 또는 대리 등록한 방장", "200", "F1318"),
 ("일정", "POST", "/api/meetings/{shareToken}/schedule/confirmation", "시간 확정", "", "방장", "200", "F1317"),
 ("일정", "DELETE", "/api/meetings/{shareToken}/schedule/confirmation", "시간 확정 취소", "", "방장", "200", "F1317"),
 ("일정", "PUT", "/api/participants/{id}/attendance", "참석 여부", "방장이 처음부터 시간을 지정한 모임(HOST)에서 참석 여부를 기록한다.", "본인 또는 대리 등록한 방장", "200", "F1319"),
 ("출발 시각", "PUT", "/api/participants/{id}/home-by", "귀가 마감 입력", "", "본인 또는 대리 등록한 방장", "200", "F1320"),
 ("출발 시각", "GET", "/api/meetings/{shareToken}/departures", "사람별 출발 시각", "확정 장소·시간 기준으로 늦어도 출발할 시각과 귀가 예상 시각.", "참여자·방장", "200", "F1338"),
 ("AI", "POST", "/api/participants/{id}/conditions/preview", "자연어 조건 미리보기", "한 문장을 AI(Spring AI + Tool)가 출발역·이동 조건·가능 시간으로 바꿔 보여 준다. 저장은 하지 않는다.", "본인", "200", "F1310, F1342"),
 ("AI", "POST", "/api/participants/{id}/conditions/apply", "자연어 조건 적용", "미리보기에서 사용자가 확인한 `patch` 를 저장한다.", "본인", "200", "F1310, F1342"),
 ("AI", "DELETE", "/api/meetings/{shareToken}/suggestions/{id}", "참여자 제안 지우기", "AI 해석 중 생긴 목적·장소 제안을 방장이 지운다.", "방장", "204", "F1342"),
 ("AI", "POST", "/api/prototype/purposes/interpret", "직접 입력 목적 해석", "\"보드게임 카페\" 같은 말을 사전 → 없으면 LLM 순서로 테마·검색어로 바꾼다.", "공개", "200", "F1310, F1341"),
 ("AI", "GET", "/api/areas/{areaId}/story", "상권 소개글", "우리 DB 의 상권 설명을 LLM 이 친구에게 소개하듯 다시 쓰고 태그를 붙인다. AI 를 못 쓰면 204.", "공개", "200 / 204", "F1343"),
 ("빠른 추천", "GET", "/api/prototype/stations", "역 목록", "출발역 선택용 (수도권 638곳).", "공개", "200", "F1337"),
 ("빠른 추천", "GET", "/api/prototype/purposes", "모임 목적 목록", "", "공개", "200", "F1301, F1337"),
 ("빠른 추천", "POST", "/api/prototype/recommendation-jobs", "빠른 추천 시작", "모임 없이 출발지만으로 추천. 비동기.", "공개", "202", "F1333, F1337"),
 ("빠른 추천", "GET", "/api/prototype/recommendation-jobs/{jobId}", "빠른 추천 조회", "", "공개", "200", "F1333, F1337"),
 ("빠른 추천", "POST", "/api/prototype/recommendations", "추천 (동기)", "결과가 나올 때까지 기다린다. 시험·평가용.", "공개", "200", "F1337"),
 ("빠른 추천", "POST", "/api/prototype/recommendations/midpoint", "중간 지점 추천 (동기)", "목적 없이 이동시간만 보는 비교용.", "공개", "200", "F1337"),
 ("빠른 추천", "GET", "/api/prototype/quota", "외부 API 사용량", "카카오 API 오늘 호출 수·한도.", "공개", "200", "F1337"),
 ("장소", "GET", "/api/locations/search", "출발지 검색", "역 이름 → 우리 역 데이터, 그 밖의 장소·주소 → 카카오 검색.", "공개", "200", "F1334"),
 ("장소", "GET", "/api/locations/nearby", "주변 가게 검색", "추천된 역 근처에서 검색어로 가게를 찾는다 (카카오 장소 API).", "공개", "200", "F1335"),
 ("장소", "GET", "/api/locations/place-photo", "가게 사진", "카카오 이미지 검색 결과 한 장 (저장하지 않음).", "공개", "200", "F1335"),
 ("운영", "GET", "/api/health", "상태 확인", "서비스·DB 연결 상태.", "공개", "200 / 503", "-"),
 # 12-21 프로필 사진(V20). 앞 번호가 다른 산출물에서 쓰이므로 끝에 붙인다.
 ("프로필 사진", "GET", "/api/me/avatar/info", "내 사진 버전", "사진이 없으면 `version` 이 null. 화면이 이미지 주소 뒤에 붙여 바뀐 사진을 다시 받는다.", "로그인", "200", "F1326"),
 ("프로필 사진", "GET", "/api/me/avatar", "내 사진 보기", "이미지 바이트를 그대로 돌려준다. 사진이 없으면 404.", "로그인", "200", "F1326"),
 ("프로필 사진", "PUT", "/api/me/avatar", "내 사진 올리기", "본문 = 이미지 바이트 (화면이 256px 정사각형으로 줄여 보냄). 300KB 이하, 파일 앞부분으로 PNG · JPEG · WebP 만 받는다 (SVG 등은 400).", "로그인", "204", "F1326"),
 ("프로필 사진", "DELETE", "/api/me/avatar", "내 사진 지우기", "기본 캐릭터로 돌아간다.", "로그인", "204", "F1326"),
 ("프로필 사진", "GET", "/api/me/friends/{code}/avatar", "친구 사진 보기", "친구 사이일 때만. 친구가 아니거나 없는 코드면 404.", "로그인", "200", "F1326"),
]

paths = spec['paths']

def tname(v):
    if '$ref' in v: return v['$ref'].split('/')[-1]
    ty = v.get('type', 'object')
    if ty == 'array': return tname(v.get('items', {})) + '[]'
    if ty == 'integer': return 'long' if v.get('format') == 'int64' else 'int'
    if ty == 'number': return 'double'
    return ty

def rule(v):
    r = []
    if 'enum' in v: r.append(' \\| '.join(map(str, v['enum'])))
    if 'minLength' in v and v['minLength'] > 0: r.append(f"최소 {v['minLength']}자")
    if 'maxLength' in v: r.append(f"최대 {v['maxLength']}자")
    if 'minimum' in v or 'maximum' in v: r.append(f"{v.get('minimum', '')} ~ {v.get('maximum', '')}")
    if 'pattern' in v: r.append('형식 `' + v['pattern'].replace('|', '\\|') + '`')
    it = v.get('items', {})
    if 'maxLength' in it: r.append(f"항목당 최대 {it['maxLength']}자")
    return ', '.join(r)

used = set()

def fields_table(schema_name):
    s = S[schema_name]
    req = set(s.get('required', []))
    rows = ["| 필드 | 타입 | 필수 | 규칙 |", "|---|---|---|---|"]
    for k, v in s.get('properties', {}).items():
        t = tname(v)
        base = t.rstrip('[]')
        if base in S: used.add(base)
        rows.append(f"| `{k}` | {t} | {'O' if k in req else ''} | {rule(v)} |")
    return '\n'.join(rows)

def collect(name, seen):
    if name in seen or name not in S: return
    seen.add(name)
    for v in S[name].get('properties', {}).values():
        b = tname(v).rstrip('[]')
        if b in S: collect(b, seen)

lines = []
P = lines.append
P("# 랑데부 API 설계서\n")
P("[목차와 검색이 있는 HTML 열람본](index.html#API)\n")
P("- 대상: 랑데부 백엔드 REST API (Spring Boot). 엔드포인트 **%d개**" % len(A))
P("- 기준: 기본 실행 시 OpenAPI 63개, Spring Security 인증 경로 3개, 개발용 로그인 1개. 실제 컨트롤러 코드와 springdoc 이 만든 OpenAPI 문서 (`/v3/api-docs`). 요청·응답 필드 표는 OpenAPI 에서 자동으로 뽑았다.")
P("- Swagger UI: 백엔드 실행 뒤 `http://localhost:8080/swagger-ui/index.html`\n")
P("""## 1. 공통 규칙

### 1-1. 기본

| 항목 | 내용 |
|---|---|
| Base URL | `http://localhost:8080` (프론트는 Vite 프록시로 같은 출처에서 호출) |
| 형식 | 요청·응답 모두 `application/json; charset=UTF-8` |
| 날짜·시간 | 일시 `2026-12-21T09:30:00Z`(ISO-8601), 날짜 `2026-12-24`, 시각 `19:30` (30분 단위) |
| 캐시 | 토큰·개인정보가 들어간 응답은 `Cache-Control: no-store` |

### 1-2. 인증과 권한

랑데부는 **계정 없이도 모임에 참여**할 수 있게 두 가지 방식을 함께 쓴다.

| 권한 표기 | 확인 방법 |
|---|---|
| 공개 | 인증 없음 (요청 수 제한만 적용) |
| 로그인 | 카카오 로그인 세션 쿠키. `/api/me/**` 는 Spring Security 가 막는다. 세션 쿠키로 상태를 바꾸는 요청(POST·PUT·PATCH·DELETE)은 CSRF 토큰(`XSRF-TOKEN` 쿠키 → `X-XSRF-TOKEN` 헤더) 필요 |
| 링크 소유자 | 경로의 `shareToken`(참여 링크)을 아는 사람 |
| 참여자 / 본인 | `Authorization: Bearer <participantToken>` 또는 그 참여자에 연결된 회원 세션. 본인은 자기 참여자 id 만 |
| 방장 | 모임을 만든 회원의 로그인 세션 |

토큰은 서버에 SHA-256 해시로만 저장한다. 참여자 토큰은 모임 참여 응답에서 한 번만 받는다.

### 1-3. 상태 코드

| 코드 | 의미 |
|---|---|
| 200 OK | 조회·수정 성공 |
| 201 Created | 생성 성공 (모임, 참여, 내 장소, 그룹) |
| 202 Accepted | 비동기 추천 작업 접수. 결과는 조회 API 로 받는다 |
| 204 No Content | 삭제 성공, 본문 없음 |
| 400 / 401 / 403 / 404 / 409 / 429 / 500 / 503 | 1-4 오류 코드 참고 |

### 1-4. 오류 응답

모든 오류는 같은 형식이다 (`GlobalExceptionHandler` → `ErrorResponse`).

```json
{
  "code": "INVALID_INPUT",
  "message": "요청 값이 올바르지 않습니다.",
  "status": 400,
  "path": "/api/meetings",
  "requestId": "3f2a…",
  "timestamp": "2026-12-21T12:00:00+09:00",
  "fieldErrors": [ { "field": "nickname", "reason": "크기가 0에서 20 사이여야 합니다" } ]
}
```

| code | HTTP | 언제 |
|---|---|---|
| `INVALID_INPUT` | 400 | 검증 실패 (`fieldErrors` 에 필드별 사유) |
| `MALFORMED_REQUEST` | 400 | JSON 을 해석할 수 없음 |
| `UNAUTHORIZED` | 401 | 토큰이 없거나 틀림 |
| `LOGIN_REQUIRED` | 401 | 로그인이 필요한 기능 |
| `FORBIDDEN` | 403 | 권한 없음 (방장 전용 등) |
| `RESOURCE_NOT_FOUND` | 404 | 모임·참여자·추천이 없음 |
| `METHOD_NOT_ALLOWED` | 405 | 지원하지 않는 메서드 |
| `CONFLICT` | 409 | 상태 충돌 (같은 닉네임, 진행 중인 추천 등) |
| `HOSTING_ACTIVE_MEETINGS` | 409 | 주최 중인 모임이 있어 탈퇴 불가 |
| `SAVED_PLACE_LIMIT` | 409 | 내 장소 개수 초과 |
| `ALREADY_JOINED_AS_MEMBER` | 409 | 이미 이 모임에 참여한 회원 |
| `TOO_MANY_REQUESTS` | 429 | IP 당 요청 제한 |
| `QUOTA_EXCEEDED` | 429 | 카카오 API 일일 한도 도달 |
| `INTERNAL_ERROR` | 500 | 서버 오류 |
| `SERVICE_UNAVAILABLE` | 503 | DB·외부 API 연결 불가 |
""")

P("## 2. API 목록\n")
P("""| 기능 영역 | API 번호 | 기능 영역 | API 번호 |
|---|---|---|---|
| 인증 | API-01 ~ 04 | 일정 | API-39 ~ 44 |
| 회원 | API-05 ~ 13 | 출발 시각 | API-45 ~ 46 |
| 친구 | API-14 ~ 24 | AI | API-47 ~ 51 |
| 모임 | API-25 ~ 28 | 빠른 추천 | API-52 ~ 58 |
| 참여자 | API-29 ~ 32 | 장소 | API-59 ~ 61 |
| 추천 | API-33 ~ 34 | 운영 | API-62 |
| 투표 · 확정 | API-35 ~ 38 | 프로필 사진 | API-63 ~ 67 |\n""")
P("요구사항 열은 요구사항 정의서의 기능 번호다. API-30, 45, 47~49는 현재 화면에서 직접 호출하지 않는 서버 기능이다.\n")
P("| No | 분류 | 메서드 | URI | 기능 | 권한 | 성공 | 요구사항 |")
P("|---|---|---|---|---|---|---|---|")
for i, (cat, m, p, name, desc, auth, ok, req) in enumerate(A, 1):
    P(f"| API-{i:02d} | {cat} | `{m}` | `{p}` | {name} | {auth} | {ok} | {req} |")

P("\n## 3. API 상세\n")
cur = None
for i, (cat, m, p, name, desc, auth, ok, req) in enumerate(A, 1):
    if cat != cur:
        P(f"### {cat}\n"); cur = cat
    P(f"#### API-{i:02d} {name}\n")
    P(f"`{m} {p}` · 권한: {auth} · 성공: {ok}" + (f" · 요구사항: {req}" if req not in ('-',) else ""))
    P("")
    if desc: P(desc + "\n")
    op = paths.get(p, {}).get(m.lower())
    if op is None and p == '/api/auth/dev-login':
        # 기본 프로필에는 없는 개발용 컨트롤러의 요청·응답을 유지한다.
        P("**Request Body** `DevLoginRequest`\n")
        P("| 필드 | 타입 | 필수 | 규칙 |\n|---|---|---|---|\n| `nickname` | string | O | 최대 20자 |\n")
        P("**Response** `MeView` — 필드는 4절\n")
        continue
    if op is None and i > 3:
        raise ValueError(f"OpenAPI에 없는 컨트롤러: {m} {p}")
    if op is None:
        P("Spring Security 가 처리하는 주소라 OpenAPI 문서에는 없다.\n")
        continue
    ps = op.get('parameters', [])
    if ps:
        P("| 파라미터 | 위치 | 타입 | 필수 | 설명 |")
        P("|---|---|---|---|---|")
        for x in ps:
            loc = {'path': 'Path', 'query': 'Query', 'header': 'Header'}[x['in']]
            d = {'Authorization': '`Bearer <participantToken>` (회원은 세션으로 대신)',
                 'X-Share-Token': '모임 참여 링크 토큰', 'shareToken': '모임 참여 링크 토큰', 'id': '대상 id (참여자 · 장소 · 그룹 · 추천)', 'code': '상대의 친구 코드', 'jobId': '추천 작업 id', 'areaId': '역 묶음 id', 'purpose': '모임 목적 코드', 'query': '검색어', 'name': '가게 이름', 'address': '가게 주소 (같은 이름 구분용)', 'X-Host-Token': '(옛 비회원 방장용)',
                 'method': '`PURPOSE_FIT`(기본, 목적 맞춤) \\| `MIDPOINT`(중간 지점)'}.get(x['name'], rule(x.get('schema', {})))
            P(f"| `{x['name']}` | {loc} | {tname(x.get('schema', {}))} | {'O' if x.get('required') else ''} | {d} |")
        P("")
    rb = op.get('requestBody')
    if rb:
        sch = list(rb['content'].values())[0]['schema']
        n = tname(sch)
        P(f"**Request Body** `{n}`\n")
        if n in S:
            P(fields_table(n)); P("")
    resp = op.get('responses', {}).get('200', {}).get('content')
    if resp and not ok.startswith('204'):
        sch = list(resp.values())[0]['schema']
        n = tname(sch)
        base = n.rstrip('[]')
        P(f"**Response** `{n}`" + (" — 필드는 4절" if base in S else "") + "\n")
        if base in S: used.add(base)
    elif ok.startswith('204') or ok == '302':
        P("**Response** 본문 없음\n")

# 4. 스키마
seen = set()
for n in list(used): collect(n, seen)
skip = set()
P("## 4. 데이터 모델 (요청·응답 스키마)\n")
P("3절에서 이름으로 가리킨 객체와 그 안에 들어가는 객체. 알파벳 순.\n")
for n in sorted(seen):
    P(f"#### {n}\n")
    P(fields_table(n)); P("")

open(out_path, 'w').write('\n'.join(lines) + '\n')
# 검증: OpenAPI 에 있는데 목록에 없는 것
listed = {(m, p) for _, m, p, *_ in A}
missing = [(m.upper(), p) for p, ops in paths.items() for m in ops if (m.upper(), p) not in listed]
print('목록에 없는 OpenAPI 경로:', missing)
print('OpenAPI 에 없는 목록 경로:', [(m, p) for _, m, p, *_ in A if p not in paths or m.lower() not in paths[p]])
print('스키마', len(seen))
