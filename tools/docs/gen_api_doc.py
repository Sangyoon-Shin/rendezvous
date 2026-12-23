"""OpenAPI(JSON)와 아래 표로 artifact/API.md 를 만든다.

사용: 백엔드를 띄운 뒤
    curl -s localhost:8080/v3/api-docs -o /tmp/openapi.json
    python3 tools/docs/gen_api_doc.py /tmp/openapi.json artifact/API.md
필드 이름, 타입, 필수 여부, 범위는 OpenAPI 에서 읽고 설명과 예시는 여기서 관리한다.
API 번호는 다른 산출물에서 참조하므로 바꾸지 않는다. 새 API 는 다음 번호를 쓴다.
끝에 빠진 API, 설명 없는 필드, 스키마와 다른 예시를 출력한다.
"""
import json
import re
import sys

spec = json.load(open(sys.argv[1]))
S = spec['components']['schemas']
# 개발 로그인이 꺼진 서버의 OpenAPI에는 MemberDtos.DevLoginRequest가 없다.
S.setdefault('DevLoginRequest', {
    'type': 'object', 'required': ['nickname'],
    'properties': {'nickname': {'type': 'string', 'minLength': 1, 'maxLength': 20}},
})
paths = spec['paths']


def obj(**props):
    return {'type': 'object', 'properties': props}


STR, INT, LONG, BOOL = ({'type': 'string'}, {'type': 'integer'}, {'type': 'integer', 'format': 'int64'}, {'type': 'boolean'})


def ref(n):
    return {'$ref': '#/components/schemas/' + n}


def arr(x):
    return {'type': 'array', 'items': x}


# springdoc 은 이름이 같은 record 를 하나로 합친다. 합쳐져 틀린 응답만 Java 코드 기준으로 바로잡는다.
S['FriendPerson'] = obj(code=STR, nickname=STR)
S['FriendsView']['properties']['received'] = arr(ref('FriendPerson'))
S['FriendsView']['properties']['sent'] = arr(ref('FriendPerson'))
S['RequestResult']['properties']['person'] = ref('FriendPerson')
S['ConditionApplyResult'] = obj(participant=ref('ParticipantView'), suggestionsAdded=INT, availabilityDays=INT, homeByChanged=BOOL)
S['ApiUsage'] = obj(api=STR, date=STR, calls=INT, limit=INT, quotaHit=BOOL)
S['MeetingPurpose'] = obj(themeCode=STR, themeLabel=STR, keyword=STR, source=STR, message=STR)
S['MeetingView']['properties']['customPurpose'] = ref('MeetingPurpose')
S['AvatarInfo'] = obj(version=LONG)
RESPONSE = {14: 'FriendsView', 16: 'FriendPerson', 48: 'ConditionApplyResult', 58: 'ApiUsage[]', 63: 'AvatarInfo', 4: 'MeView'}

STATUS = {'200': 'OK', '201': 'Created', '202': 'Accepted', '204': 'No Content', '302': 'Found', '503': 'Service Unavailable'}
HTTP = {'INVALID_INPUT': 400, 'MALFORMED_REQUEST': 400, 'UNAUTHORIZED': 401, 'LOGIN_REQUIRED': 401, 'FORBIDDEN': 403,
        'RESOURCE_NOT_FOUND': 404, 'METHOD_NOT_ALLOWED': 405, 'CONFLICT': 409, 'HOSTING_ACTIVE_MEETINGS': 409,
        'SAVED_PLACE_LIMIT': 409, 'ALREADY_JOINED_AS_MEMBER': 409, 'TOO_MANY_REQUESTS': 429, 'QUOTA_EXCEEDED': 429,
        'INTERNAL_ERROR': 500, 'SERVICE_UNAVAILABLE': 503}
BAD, NF, CF, FB, UA, QX, SU = ('INVALID_INPUT', 'RESOURCE_NOT_FOUND', 'CONFLICT', 'FORBIDDEN', 'UNAUTHORIZED', 'QUOTA_EXCEEDED',
                               'SERVICE_UNAVAILABLE')
SELF = '본인, 추가한 방장'
FULL = (CF, '참여자가 이미 8명')
NAME = (CF, '모임에 같은 닉네임이 있음')
ORIGIN = (BAD, '출발지가 없거나 추천 범위 밖')
NOPART = (NF, '참여자가 없음')
QUOTA = (QX, '오늘 쓸 수 있는 장소 검색 한도가 부족함 (경로 한도가 부족하면 버스와 지하철 노선으로 계산한 예상 시간으로 추천)')
BUSY = (SU, '대기 중인 추천이 많음')

# 영역: (이름, 설명, [(번호, 메서드, 경로, 기능, 설명, 권한, 성공, 시간당 제한, 요구사항, [(오류 코드, 상황)])])
AREAS = [
 ('인증', '카카오 로그인, 로그아웃', [
  (1, 'GET', '/oauth2/authorization/kakao', '카카오 로그인 시작', '카카오 로그인 화면으로 이동한다. 처음 로그인하면 회원으로 가입된다.', '공개', '302', 30, 'F1305, F1309', []),
  (2, 'GET', '/login/oauth2/code/kakao', '카카오 로그인 콜백', '카카오가 호출하는 주소다. 세션을 만들고 로그인 전에 보던 화면으로 이동한다. 취소하면 `/?login=cancelled`, 실패하면 `/?login=failed`로 이동한다.', '공개', '302', None, 'F1305, F1309', []),
  (3, 'POST', '/api/auth/logout', '로그아웃', '세션을 끝낸다.', '로그인', '204', None, 'F1309', []),
  (4, 'POST', '/api/auth/dev-login', '개발용 로그인', '카카오 없이 시험할 때 쓴다. `DEV_LOGIN_ENABLED=true`일 때만 열리며 배포 환경에서는 끈다.', '공개', '200', None, '-', []),
 ]),
 ('회원', '내 정보, 내 모임, 내 장소', [
  (5, 'GET', '/api/me', '내 정보 조회', '로그인한 회원의 정보를 조회한다.', '로그인', '200', None, 'F1306', []),
  (6, 'PATCH', '/api/me', '내 정보 수정', '닉네임을 바꾼다.', '로그인', '200', 120, 'F1307', []),
  (7, 'DELETE', '/api/me', '회원 탈퇴', '카카오 연결을 끊고 회원 정보를 삭제한 뒤 세션을 끝낸다.', '로그인', '204', 120, 'F1308', [('HOSTING_ACTIVE_MEETINGS', '확정하지 않은 모임을 주최 중')]),
  (8, 'GET', '/api/me/meetings', '내 모임 목록', '만들었거나 참여했거나 초대받은 모임을 조회한다.', '로그인', '200', None, 'F1302', []),
  (9, 'GET', '/api/me/places', '내 장소 목록', '저장한 출발지를 조회한다.', '로그인', '200', None, 'F1321', []),
  (10, 'POST', '/api/me/places', '내 장소 추가', '집, 회사처럼 자주 쓰는 출발지를 저장한다. 최대 10개.', '로그인', '201', 120, 'F1321', [('SAVED_PLACE_LIMIT', '이미 10개를 저장함')]),
  (11, 'PATCH', '/api/me/places/{id}', '내 장소 수정', '저장한 출발지를 바꾼다. 모든 필드를 보낸다.', '로그인', '200', 120, 'F1321', [(NF, '내 장소가 아니거나 없음')]),
  (12, 'DELETE', '/api/me/places/{id}', '내 장소 삭제', '저장한 출발지를 삭제한다.', '로그인', '204', 120, 'F1321', [(NF, '내 장소가 아니거나 없음')]),
  (13, 'POST', '/api/me/participations/claim', '비회원 참여 연결', '로그인 전에 참여한 기록을 내 계정에 연결한다.', '로그인', '200', None, 'F1322', [(NF, '모임이 없음'), (FB, '참여자 토큰이 틀리거나 다른 회원의 참여'), ('ALREADY_JOINED_AS_MEMBER', '이미 이 모임에 참여함')]),
 ]),
 ('프로필 사진', '내 사진, 친구 사진', [
  (63, 'GET', '/api/me/avatar/info', '내 사진 버전 조회', '사진이 바뀌었는지 확인할 때 쓴다.', '로그인', '200', None, 'F1326', []),
  (64, 'GET', '/api/me/avatar', '내 사진 조회', '이미지 파일을 돌려준다. 사진이 없으면 본문 없이 404.', '로그인', '200', None, 'F1326', []),
  (65, 'PUT', '/api/me/avatar', '내 사진 등록', '본문에 이미지 파일을 그대로 보낸다. PNG, JPEG, WebP만 가능하며 최대 300KB.', '로그인', '204', 120, 'F1326', [(BAD, '300KB를 넘거나 지원하지 않는 형식')]),
  (66, 'DELETE', '/api/me/avatar', '내 사진 삭제', '사진을 지우고 기본 캐릭터로 돌아간다.', '로그인', '204', 120, 'F1326', []),
  (67, 'GET', '/api/me/friends/{code}/avatar', '친구 사진 조회', '친구의 이미지 파일을 돌려준다.', '로그인', '200', None, 'F1326', [(NF, '친구가 아니거나 사진이 없음')]),
 ]),
 ('친구', '친구 요청, 즐겨찾기, 그룹, 초대', [
  (14, 'GET', '/api/me/friends', '친구 화면 조회', '내 친구 코드, 친구, 받은 요청, 보낸 요청, 그룹을 한 번에 조회한다.', '로그인', '200', None, 'F1323', []),
  (68, 'GET', '/api/me/friends/{code}/meetings', '친구와 함께한 모임', '친구와 함께한 확정 모임을 조회한다. 다가오는 약속도 포함한다.', '로그인', '200', None, 'F1324', [(NF, '친구가 아니거나 없는 코드')]),
  (15, 'POST', '/api/me/friends/requests', '친구 요청', '친구 코드로 요청한다. 상대가 먼저 요청했다면 바로 친구가 된다.', '로그인', '200', 60, 'F1323', [(BAD, '내 친구 코드를 입력함'), (NF, '없는 친구 코드'), (CF, '이미 친구이거나, 친구 200명 또는 상대가 받은 요청 50개를 채움')]),
  (16, 'POST', '/api/me/friends/requests/{code}/accept', '친구 요청 수락', '받은 요청을 수락한다.', '로그인', '200', 60, 'F1323', [(NF, '받은 요청이 없음'), (CF, '나 또는 상대의 친구가 200명')]),
  (17, 'DELETE', '/api/me/friends/requests/{code}', '친구 요청 취소, 거절', '보낸 요청을 취소하거나 받은 요청을 거절한다.', '로그인', '204', 60, 'F1323', [(NF, '요청이 없음')]),
  (18, 'DELETE', '/api/me/friends/{code}', '친구 끊기', '친구 관계를 끊는다.', '로그인', '204', 60, 'F1323', [(NF, '친구가 아니거나 없는 코드')]),
  (19, 'PUT', '/api/me/friends/{code}/favorite', '즐겨찾기 설정', '즐겨찾기를 켜거나 끈다. 나에게만 보인다.', '로그인', '204', 60, 'F1324', [(NF, '친구가 아니거나 없는 코드')]),
  (20, 'PUT', '/api/me/friends/{code}/groups', '친구의 그룹 지정', '친구가 속할 그룹을 보낸 목록으로 바꾼다.', '로그인', '204', 60, 'F1324', [(NF, '친구가 아니거나 그룹이 없음')]),
  (21, 'POST', '/api/me/friends/groups', '그룹 만들기', '친구 그룹을 만든다. 최대 20개.', '로그인', '201', 60, 'F1324', [(CF, '같은 이름이 있거나 이미 20개')]),
  (22, 'PATCH', '/api/me/friends/groups/{id}', '그룹 이름 변경', '그룹 이름을 바꾼다.', '로그인', '204', 60, 'F1324', [(NF, '그룹이 없음'), (CF, '같은 이름이 있음')]),
  (69, 'PUT', '/api/me/friends/groups/{id}/members', '그룹의 친구 지정', '그룹에 속한 친구를 보낸 목록으로 바꾼다. 친구가 아닌 코드가 있으면 아무것도 바꾸지 않는다.', '로그인', '204', 60, 'F1324', [(NF, '그룹이 없거나 친구가 아닌 코드가 있음')]),
  (23, 'DELETE', '/api/me/friends/groups/{id}', '그룹 삭제', '그룹만 삭제하며 친구 관계는 유지한다.', '로그인', '204', 60, 'F1324', [(NF, '그룹이 없음')]),
  (24, 'POST', '/api/meetings/{shareToken}/invites', '친구를 모임에 초대', '초대받은 친구의 내 모임에 표시된다.', '방장', '200', 60, 'F1325', [(NF, '친구가 아닌 코드가 있음')]),
 ]),
 ('모임', '만들기, 조회, 수정, 삭제', [
  (25, 'POST', '/api/meetings', '모임 만들기', '모임을 만들고 참여 링크에 쓸 `shareToken`을 받는다.', '로그인', '201', 20, 'F1301', []),
  (26, 'GET', '/api/meetings/{shareToken}', '모임 조회', '참여자, 투표, 확정 장소, 일정 요약을 조회한다. 본인 확인 정보를 함께 보내면 내 참여와 투표도 표시된다.', '링크', '200', None, 'F1302', []),
  (27, 'PATCH', '/api/meetings/{shareToken}', '모임 수정', '보낸 항목만 바꾼다.', '방장', '200', None, 'F1303', []),
  (28, 'DELETE', '/api/meetings/{shareToken}', '모임 삭제', '참여자, 추천, 투표를 함께 삭제한다.', '방장', '204', None, 'F1304', []),
 ]),
 ('참여자', '참여, 조건 수정, 빼기', [
  (29, 'POST', '/api/meetings/{shareToken}/participants', '모임 참여', '닉네임, 출발지, 이동 조건을 등록한다. 비회원도 참여할 수 있다. 출발지는 `origin`과 `originStationId` 중 하나를 보낸다.', '링크', '201', 60, 'F1311', [ORIGIN, FULL, NAME, ('ALREADY_JOINED_AS_MEMBER', '이미 이 모임에 참여한 회원')]),
  (30, 'POST', '/api/meetings/{shareToken}/participants/by-host', '방장이 참여자 추가', '방장이 다른 사람을 대신 등록한다. 등록한 참여자의 조건은 방장이 고친다.', '방장', '201', 60, 'F1313', [ORIGIN, FULL, NAME]),
  (31, 'PATCH', '/api/participants/{id}', '참여자 조건 수정', '보낸 항목만 바꾼다. 환승, 도보 제한을 없애려면 `clear`로 시작하는 필드를 `true`로 보낸다.', SELF, '200', None, 'F1312', [NOPART, ORIGIN, NAME]),
  (32, 'DELETE', '/api/participants/{id}', '참여자 빼기', '참여자와 출발지 정보를 삭제한다.', '본인, 방장', '204', None, 'F1312', [NOPART]),
 ]),
 ('추천', '모임 장소 추천', [
  (33, 'POST', '/api/meetings/{shareToken}/recommendations', '모임 추천 시작', '추천 작업을 만들고 바로 응답한다. 결과는 API-34로 조회한다. 진행 중인 작업이 있으면 그 작업을 돌려준다. 본문은 생략할 수 있다.', '방장', '202', 8, 'F1331, F1333', [(CF, '참여자가 2명 미만이거나, 시간이 정해지지 않았거나, 출발지가 없는 참여자가 있음'), QUOTA, BUSY]),
  (34, 'GET', '/api/recommendations/{id}', '모임 추천 조회', '진행 단계와 추천 결과를 조회한다. 끝날 때까지 1초 간격으로 호출한다. 다른 참여자의 출발지 근처 도보 구간은 경로를 공개한 경우에만 보이고, 숨기면 탑승 구간만 보인다.', '링크', '200', None, 'F1331, F1332, F1333', [(UA, '`X-Share-Token`이 없음'), (NF, '추천이 없거나 다른 모임의 추천')]),
 ]),
 ('투표, 확정', '장소 투표, 장소 확정', [
  (35, 'POST', '/api/meetings/{shareToken}/vote', '장소 투표', '가장 최근 추천 결과 중 한 곳에 투표한다. 다시 보내면 표가 바뀐다.', '참여자', '200', None, 'F1315', [(BAD, '추천 결과에 없는 장소'), (CF, '추천 결과가 없거나, 끝나지 않았거나, 새 추천이 나옴')]),
  (36, 'DELETE', '/api/meetings/{shareToken}/vote', '투표 취소', '내 표를 취소한다.', '참여자', '200', None, 'F1315', []),
  (37, 'POST', '/api/meetings/{shareToken}/confirmation', '장소 확정', '가장 최근 추천 결과 중 한 곳을 확정한다. 다시 보내면 바뀐다.', '방장', '200', None, 'F1316', [(BAD, '추천 결과에 없는 장소'), (CF, '추천 결과가 없거나, 끝나지 않았거나, 새 추천이 나옴')]),
  (38, 'DELETE', '/api/meetings/{shareToken}/confirmation', '장소 확정 취소', '확정한 장소를 취소한다.', '방장', '200', None, 'F1316', []),
 ]),
 ('일정', '가능 시간, 시간 확정, 참석 여부', [
  (39, 'GET', '/api/meetings/{shareToken}/schedule', '일정 조회', '후보 날짜, 30분 단위 가능 시간, 참석 여부를 조회한다.', '링크', '200', None, 'F1317, F1318', []),
  (40, 'PUT', '/api/meetings/{shareToken}/schedule', '일정 방식 변경', '시간을 함께 정할지(`POLL`), 방장이 정할지(`HOST`) 고른다. 이미 받은 응답이 지워지는 변경이면 저장하지 않고 `applied: false`를 돌려준다. `confirm: true`로 다시 보내면 저장한다.', '방장', '200', 120, 'F1317', [(BAD, '오늘부터 60일을 벗어난 날짜이거나 후보 날짜가 14개 초과'), (CF, '이미 시간을 확정함')]),
  (41, 'PUT', '/api/participants/{id}/availability', '가능 시간 입력', '날짜별 가능 시간을 저장한다.', SELF, '200', 120, 'F1318', [NOPART, (BAD, '30분 단위가 아니거나 떨어진 시간이 하루 6개 초과'), (CF, '방장이 정하는 모임이거나, 시간이 확정됐거나, 후보 날짜가 지남')]),
  (42, 'POST', '/api/meetings/{shareToken}/schedule/confirmation', '시간 확정', '후보 날짜 중에서 약속 시간을 확정한다. 안 되는 참여자가 있으면 저장하지 않고 `applied: false`를 돌려준다. `confirm: true`로 다시 보내면 확정한다.', '방장', '200', 120, 'F1317', [(BAD, '후보에 없는 날짜이거나 잘못된 시간'), (CF, '방장이 정하는 모임이거나 이미 확정함')]),
  (43, 'DELETE', '/api/meetings/{shareToken}/schedule/confirmation', '시간 확정 취소', '확정을 취소하고 가능 시간 입력을 다시 연다.', '방장', '200', 120, 'F1317', [(CF, '방장이 정하는 모임')]),
  (44, 'PUT', '/api/participants/{id}/attendance', '참석 여부 입력', '방장이 시간을 정한 모임에서 참석 여부를 표시한다.', SELF, '200', 120, 'F1319', [NOPART, (CF, '함께 시간을 정하는 모임')]),
 ]),
 ('출발, 경로', '귀가 마감, 출발 시각, 확정 장소 경로', [
  (45, 'PUT', '/api/participants/{id}/home-by', '귀가 마감 입력', '집에 도착해야 하는 시각을 저장한다. `null`을 보내면 지운다.', SELF, '200', 60, 'F1320', [NOPART, (BAD, '30분 단위가 아님')]),
  (46, 'GET', '/api/meetings/{shareToken}/departures', '출발 시각 조회', '확정한 장소와 시간을 기준으로 사람별 출발 시각과 귀가 예상 시각을 조회한다. 장소나 시간이 정해지지 않았으면 `ready: false`.', '참여자, 방장', '200', None, 'F1338', []),
  (70, 'GET', '/api/meetings/{shareToken}/confirmed-route', '확정 장소 경로 조회', '확정한 장소까지 참여자별 경로를 조회한다. 장소를 확정하지 않았으면 `ready: false`.', '참여자, 방장', '200', None, 'F1336', []),
 ]),
 ('AI', '목적 해석, 자연어 조건, 상권 소개글', [
  (47, 'POST', '/api/participants/{id}/conditions/preview', '자연어 조건 미리보기', '문장을 이동 조건, 가능 시간, 귀가 마감으로 바꿔 보여 준다. 저장하지 않는다.', '본인', '200', 30, 'F1310, F1342', [NOPART]),
  (48, 'POST', '/api/participants/{id}/conditions/apply', '자연어 조건 저장', '미리보기에서 받은 `patch`를 그대로 보내 저장한다.', '본인', '200', None, 'F1310, F1342', [NOPART, (BAD, '저장할 수 없는 값이 있음')]),
  (49, 'DELETE', '/api/meetings/{shareToken}/suggestions/{id}', '참여자 제안 삭제', '자연어 조건에서 나온 목적, 제외 역 제안을 지운다.', '방장', '204', None, 'F1342', [(NF, '제안이 없음')]),
  (50, 'POST', '/api/prototype/purposes/interpret', '직접 입력 목적 해석', '직접 입력한 목적을 추천에 쓸 목적과 검색어로 바꾼다. 사전에서 먼저 찾고 없으면 LLM을 쓴다.', '공개', '200', 60, 'F1310, F1341', []),
  (51, 'GET', '/api/areas/{areaId}/story', '상권 소개글 조회', '상권 데이터로 만든 소개글과 태그를 조회한다. 소개할 상권 데이터가 없으면 본문 없이 204.', '공개', '200 / 204', 120, 'F1343', []),
 ]),
 ('빠른 추천', '모임 없이 바로 추천', [
  (52, 'GET', '/api/prototype/stations', '역 목록', '출발역으로 고를 수 있는 수도권 역을 조회한다.', '공개', '200', None, 'F1337', []),
  (53, 'GET', '/api/prototype/purposes', '모임 목적 목록', '고를 수 있는 모임 목적을 조회한다.', '공개', '200', None, 'F1301, F1337', []),
  (54, 'POST', '/api/prototype/recommendation-jobs', '빠른 추천 시작', '추천 작업을 만들고 바로 응답한다. 결과는 API-55로 조회한다.', '공개', '202', 8, 'F1333, F1337', [ORIGIN, QUOTA, BUSY]),
  (55, 'GET', '/api/prototype/recommendation-jobs/{jobId}', '빠른 추천 조회', '진행 단계와 추천 결과를 조회한다.', '공개', '200', None, 'F1333, F1337', [(NF, '추천 작업이 없음')]),
  (56, 'POST', '/api/prototype/recommendations', '추천 (동기)', '결과가 나올 때까지 기다린다. 시험과 평가에 쓴다.', '공개', '200', 8, 'F1337', [ORIGIN, QUOTA]),
  (57, 'POST', '/api/prototype/recommendations/midpoint', '중간 지점 추천 (동기)', '목적을 빼고 지도상 중간 역을 고른다. 추천 결과 비교에 쓴다.', '공개', '200', 8, 'F1337', [ORIGIN, QUOTA]),
  (58, 'GET', '/api/prototype/quota', '외부 API 사용량 조회', '오늘 카카오 API를 호출한 수와 한도를 조회한다.', '공개', '200', None, 'F1337', []),
 ]),
 ('장소', '출발지 검색, 주변 가게', [
  (59, 'GET', '/api/locations/search', '출발지 검색', '역, 장소, 주소를 검색한다.', '공개', '200', 300, 'F1334', []),
  (60, 'GET', '/api/locations/nearby', '주변 가게 검색', '추천된 역에서 500m 안의 가게를 검색한다.', '공개', '200', 120, 'F1335', [(NF, '역이 없음')]),
  (61, 'GET', '/api/locations/place-photo', '가게 사진 조회', '카카오 이미지 검색으로 사진 한 장을 찾는다. 없으면 `url`이 `null`.', '공개', '200', 600, 'F1335', []),
 ]),
 ('운영', '서버 상태', [
  (62, 'GET', '/api/health', '서버 상태 확인', '서버와 DB 연결 상태를 조회한다. DB 연결에 실패하면 같은 형식으로 503을 돌려준다.', '공개', '200 / 503', None, '-', []),
 ]),
]

PARAMS = {'shareToken': '모임 참여 링크의 토큰', 'code': '상대의 친구 코드', 'areaId': '역 id', 'purpose': '모임 목적 코드', 'name': '가게 이름',
          'address': '가게 주소', 'X-Share-Token': '모임 참여 링크의 토큰', 'jobId': '추천 작업 id', 'query': '검색어', 'page': '페이지 번호, 기본 1',
          'method': '추천 방식, 기본 `PURPOSE_FIT`'}
PARAM_AT = {(11, 'id'): '내 장소 id', (12, 'id'): '내 장소 id', (22, 'id'): '그룹 id', (69, 'id'): '그룹 id', (23, 'id'): '그룹 id',
            (34, 'id'): '추천 id', (49, 'id'): '제안 id'}
# 서버가 직접 검사해 OpenAPI 에는 선택으로 나오는 값
REQUIRED_PARAM = {(34, 'X-Share-Token')}

# 필드 설명: '타입.필드' 가 먼저, 없으면 '필드'
D = {}
for line in '''
nickname|닉네임
code|친구 코드
createdAt|생성 시각
shareToken|모임 참여 링크의 토큰
participantToken|참여자 토큰
title|모임 이름
purposeLabel|모임 목적 이름
subpurposeCode|모임 목적 코드
label|이름
lat|위도
lng|경도
date|날짜
start|시작 시각
end|종료 시각
id|id
origin|출발지 좌표. API-59 결과를 쓴다
originStationId|출발역 id
maxTravelMinutes|최대 이동 시간(분), 기본 45
maxTransfers|최대 환승 횟수. 없으면 제한 없음
maxWalkingMinutes|최대 도보 시간(분). 없으면 제한 없음
clearMaxTransfers|`true`면 환승 제한 해제
clearMaxWalkingMinutes|`true`면 도보 제한 해제
preference|교통수단 선호, 기본 `OPTIMAL`
shareRoute|내 상세 경로를 다른 참여자에게 공개, 기본 `false`. 참여 화면(API-29)은 `true`로 보낸다
excludeStationIds|추천에서 뺄 역 id
customPurpose|직접 입력한 목적. API-50 결과를 쓴다
themeCode|업종 테마 코드
themeLabel|업종 테마 이름
keyword|가게 검색어
storeBasis|테마 가게 수를 순위에 반영했는지
message|안내 문장
confirm|`true`면 확인이 필요한 변경도 저장
MeView.id|회원 id
MeView.createdAt|가입 시각
SavedPlaceRequest.label|장소 별칭
SavedPlaceRequest.displayName|장소 이름 또는 주소
SavedPlaceView.id|내 장소 id
SavedPlaceView.label|장소 별칭
SavedPlaceView.displayName|장소 이름 또는 주소
MyMeetingView.role|`HOST` 방장, `PARTICIPANT` 참여자
MyMeetingView.status|`OPEN` 진행 중, `CONFIRMED` 확정
MyMeetingView.confirmedStationName|확정한 역 이름
MyMeetingView.timeDate|약속 날짜. 확정 전에는 `null`
MyMeetingView.timeStart|약속 시작 시각
MyMeetingView.timeEnd|약속 종료 시각
AvatarInfo.version|사진 버전. 사진이 없으면 `null`
FriendsView.code|내 친구 코드
FriendsView.friends|친구 목록
FriendsView.received|받은 요청
FriendsView.sent|보낸 요청
FriendsView.groups|내 그룹
FriendView.groups|속한 그룹 id
FriendView.met|올해 함께 확정한 모임 수
FriendView.favorite|즐겨찾기 여부
FriendView.lastMet|마지막으로 함께한 날짜. 없으면 `null`
GroupView.id|그룹 id
GroupView.name|그룹 이름
GroupView.count|친구 수
SharedMeeting.start|시작 시각. 정하지 않았으면 `null`
SharedMeeting.place|만난 장소
SharedMeeting.with|함께한 다른 참여자
SharedMeeting.shareToken|내가 가진 모임 링크의 토큰. 없으면 `null`
Companion.code|내 친구일 때만 표시. 아니면 `null`
CodeRequest.code|상대의 친구 코드
RequestResult.status|`REQUESTED` 요청함, `FRIENDS` 바로 친구가 됨
RequestResult.person|상대 정보
FavoriteRequest.favorite|`true` 켜기, `false` 끄기
GroupsRequest.groupIds|그룹 id 목록. 빈 배열이면 모든 그룹에서 제외
GroupRequest.name|그룹 이름
MembersRequest.codes|친구 코드 목록
InviteRequest.codes|초대할 친구 코드 목록
InviteResult.invited|초대한 친구 수
CreateMeetingRequest.schedule|일정 방식
CreateMeetingRequest.title|모임 이름
CreateMeetingResponse.hostToken|이전 방식의 방장 토큰. 항상 `null`
CreateMeetingResponse.meeting|만든 모임
CustomPurpose.source|해석 방법. [코드 값](#1-6-코드-값)
CustomPurposeView.source|해석 방법. [코드 값](#1-6-코드-값)
MeetingPurpose.source|해석 방법. [코드 값](#1-6-코드-값)
ScheduleInput.mode|`POLL` 함께 정하기, `HOST` 방장이 정하기
ScheduleInput.candidateDates|후보 날짜. `POLL`일 때 최대 14개
ScheduleInput.time|약속 시간. `HOST`일 때
MeetingView.locationsDeleteAt|출발지 좌표를 자동 삭제하는 시각
MeetingView.participants|참여자 목록
MeetingView.latestRecommendationId|가장 최근 추천 id. 없으면 `null`
MeetingView.host|내가 방장인지
MeetingView.myParticipantId|내 참여자 id. 참여 전에는 `null`
MeetingView.customPurpose|직접 입력한 목적. 없으면 `null`
MeetingView.decision|투표와 장소 확정
MeetingView.hostIsMember|방장이 회원인 모임인지
MeetingView.memberParticipant|내 참여가 회원 계정에 연결됐는지
MeetingView.suggestions|참여자 제안. 방장에게만 표시
MeetingView.schedule|일정 요약
Decision.recommendationId|투표 대상인 추천 id
Decision.tallies|장소별 득표
Decision.myVote|내가 투표한 역 id
Decision.confirmed|확정한 장소. 없으면 `null`
Tally.stationGroupId|역 id
Tally.count|득표 수
Tally.voters|투표한 참여자 닉네임
ConfirmedView.stationGroupId|역 id
ConfirmedView.stationName|역 이름
ConfirmedView.confirmedAt|확정 시각
ConfirmedView.fromLatestRecommendation|가장 최근 추천에서 고른 곳인지
ConfirmedView.arrivalPoint|만날 위치
ConfirmedView.changedSince|확정 이후 바뀐 참여자. 없으면 `null`
ChangedSince.joined|새로 참여한 사람
ChangedSince.changed|조건을 바꾼 사람
ChangedSince.left|나간 사람 수
SuggestionView.id|제안 id
SuggestionView.nickname|제안한 참여자
SuggestionView.kind|`EXCLUDE_STATION` 역 제외, `PURPOSE` 목적
SuggestionView.value|제안 값
SuggestionView.label|화면에 표시할 문장
ScheduleSummary.mode|일정 방식. 정하지 않았으면 `null`
ScheduleSummary.confirmedTime|확정한 시간. 없으면 `null`
TimeView.confirmedAt|확정 시각
JoinResponse.participantToken|참여자 토큰. 이 응답에서만 받을 수 있다
JoinResponse.participant|등록한 참여자
ParticipantView.id|참여자 id
ParticipantView.displayLocation|공유용 출발지. 예: 강남역 근처
ParticipantView.hasLocation|출발지가 남아 있는지
ParticipantView.maxTravelMinutes|최대 이동 시간(분)
ParticipantView.maxTransfers|최대 환승 횟수. 제한이 없으면 `null`
ParticipantView.maxWalkingMinutes|최대 도보 시간(분). 제한이 없으면 `null`
ParticipantView.preference|교통수단 선호
ParticipantView.me|나인지
ParticipantView.shareRoute|상세 경로를 공개했는지
ParticipantView.addedByHost|방장이 추가했는지
UpdateParticipantRequest.maxTravelMinutes|최대 이동 시간(분)
UpdateParticipantRequest.maxTransfers|최대 환승 횟수
UpdateParticipantRequest.maxWalkingMinutes|최대 도보 시간(분)
UpdateParticipantRequest.preference|교통수단 선호
UpdateParticipantRequest.shareRoute|내 상세 경로를 다른 참여자에게 공개
UpdateMeetingRequest.customPurpose|직접 입력한 목적. 목적 코드와 함께 보낸다
Origin.label|장소 이름
PickRequest.recommendationId|가장 최근 추천 id
PickRequest.stationGroupId|고른 역 id. 결과 카드의 `candidateAreaId`
UpdateScheduleRequest.mode|`POLL` 함께 정하기, `HOST` 방장이 정하기
UpdateScheduleRequest.candidateDates|후보 날짜. `POLL`일 때 최대 14개
UpdateScheduleRequest.time|약속 시간. `HOST`일 때
AvailabilityRequest.days|날짜별 가능 시간. 키는 후보 날짜
DayInput.type|`RANGES` 시간 지정, `ALL_DAY` 종일 가능, `NONE` 불가
DayInput.ranges|가능한 시간. `RANGES`일 때
AttendanceRequest.answer|`YES` 참석, `NO` 불참
ScheduleView.mode|일정 방식. 정하지 않았으면 `null`
ScheduleView.candidateDates|후보 날짜
ScheduleView.confirmedTime|확정한 시간. 없으면 `null`
ScheduleView.editable|지금 가능 시간을 바꿀 수 있는지
ScheduleView.participants|참여자별 응답 여부
ScheduleView.myParticipantId|내 참여자 id
ScheduleView.myAvailability|내가 입력한 가능 시간. 키는 날짜
ScheduleView.grid|시간표
ScheduleView.allAvailable|모두 가능한 시간
ScheduleView.best|가장 많이 가능한 시간. 최대 3개
ScheduleView.attendance|참석 여부
PersonView.id|참여자 id
PersonView.responded|응답했는지
DayView.type|`RANGES`, `ALL_DAY`, `NONE`
DayView.ranges|가능한 시간
GridView.start|표의 시작 시각
GridView.end|표의 종료 시각
GridView.slotMinutes|칸 간격(분)
GridView.days|날짜별 칸
GridDay.slots|시간 칸
SlotView.available|가능한 참여자 id
SlotView.unavailable|불가능한 참여자 id
SlotView.noResponse|응답하지 않은 참여자 id
BlockView.availableCount|가능한 사람 수
BlockView.available|가능한 참여자 id
AttendanceView.yes|참석
AttendanceView.no|불참
AttendanceView.noResponse|미응답
AttendanceView.mine|내 응답. `YES`, `NO`, `null`
Named.id|참여자 id
ApplyResult.applied|저장했는지
ApplyResult.schedule|저장한 일정. `applied`가 `false`면 `null`
ApplyResult.confirmation|확인이 필요한 내용. 저장했으면 `null`
Confirmation.kind|`DROP_RESPONSES` 응답이 지워짐, `UNAVAILABLE` 안 되는 사람이 있음
Confirmation.droppedResponses|지워지는 응답 수
Confirmation.unavailableNicknames|안 되는 참여자
HomeByRequest.homeBy|귀가 마감 시각. `null`이면 삭제
HomeByView.participantId|참여자 id
HomeByView.homeBy|귀가 마감 시각
DeparturesView.ready|출발 시각을 계산할 수 있는지
DeparturesView.reason|계산할 수 없는 이유. `NO_TIME` 시간 미정, `NO_PLACE` 장소 미정
DeparturesView.homeBys|참여자별 귀가 마감. 키는 참여자 id
DeparturesView.placeName|확정한 역 이름
DeparturesView.source|이동 시간 출처. `RECOMMENDATION`, `ROUTE`, `ESTIMATE`
DeparturesView.rows|참여자별 결과
DepartureRow.participantId|참여자 id
DepartureRow.me|나인지
DepartureRow.status|`OK`, `NO_ORIGIN` 출발지 없음, `ROUTE_FAILED` 경로 조회 실패
DepartureRow.travelMinutes|이동 시간(분)
DepartureRow.estimated|추정한 시간인지
DepartureRow.deadlineBeforeEnd|귀가 마감이 모임 종료보다 빠른지
DepartureRow.attendance|참석 여부
leaveBy|늦어도 출발할 시각
homeArrival|귀가 예상 시각
homeBy|귀가 마감 시각
homeStatus|`NONE` 마감 없음, `OK` 지킬 수 있음, `LATE` 늦음
lateMinutes|늦는 시간(분)
leaveVenueBy|마감을 지키려면 모임에서 나설 시각
ClockTime.time|시각
ClockTime.dayOffset|약속 날짜 기준. -1 전날, 0 당일, 1 다음 날
ConfirmedRouteView.ready|경로를 보여 줄 수 있는지
ConfirmedRouteView.card|추천 결과 카드와 같은 형식
PreviewRequest.text|조건 문장
Preview.source|`AI` 해석함, `UNAVAILABLE` AI를 쓸 수 없음
Preview.changes|바뀌는 내 조건
Preview.suggestions|방장에게 전달할 제안
Preview.notApplied|반영하지 못한 내용
Preview.patch|저장할 값. API-48에 그대로 보낸다
Preview.tools|해석에 쓴 Tool 이름
Change.field|바뀌는 항목
Change.label|항목 이름
Change.before|이전 값
Change.after|바뀐 값
Suggestion.kind|`EXCLUDE_STATION` 역 제외, `PURPOSE` 목적
Suggestion.value|제안 값
Suggestion.label|화면에 표시할 문장
Patch.maxTravelMinutes|최대 이동 시간(분)
Patch.maxTransfers|최대 환승 횟수
Patch.maxWalkingMinutes|최대 도보 시간(분)
Patch.preference|교통수단 선호
Patch.excludeStationIds|방장에게 제안할 제외 역 id
Patch.purposeHint|방장에게 제안할 목적
Patch.availability|날짜별 가능 시간
Patch.homeBy|귀가 마감 시각
Patch.clearHomeBy|`true`면 귀가 마감 삭제
DayPatch.type|`RANGES`, `ALL_DAY`, `NONE`
DayPatch.ranges|가능한 시간
ConditionApplyResult.participant|바뀐 참여자. 이동 조건이 그대로면 `null`
ConditionApplyResult.suggestionsAdded|방장에게 전달한 제안 수
ConditionApplyResult.availabilityDays|가능 시간을 바꾼 날짜 수
ConditionApplyResult.homeByChanged|귀가 마감을 바꿨는지
InterpretRequest.text|직접 입력한 목적
InterpretRequest.selected|해석하지 못했을 때 쓸 목적 코드
InterpretView.purpose|해석한 모임 목적 코드
InterpretView.source|해석 방법. [코드 값](#1-6-코드-값)
AreaStory.name|상권 이름
AreaStory.story|소개글
AreaStory.tags|태그
AreaStory.source|`LLM` AI가 작성, `RULE` 원문 사용
StationOption.id|역 id
StationOption.name|역 이름
StationOption.lines|노선
PurposeOption.code|목적 코드
PurposeOption.label|목적 이름
PrototypeRecommendationRequest.participants|참여자 2 ~ 8명
ApiUsage.api|`ROUTE` 경로, `LOCAL` 장소
ApiUsage.date|기준 날짜
ApiUsage.calls|오늘 호출한 수
ApiUsage.limit|하루 한도
ApiUsage.quotaHit|카카오에서 한도 초과 응답을 받았는지
LocationOption.kind|`STATION` 역, `PLACE` 장소, `ADDRESS` 주소
LocationOption.label|장소 이름
LocationOption.detail|노선 또는 주소
LocationOption.stationId|역 id. 역이 아니면 `null`
LocationOption.nearStation|가장 가까운 역
NearbyPlaces.areaId|역 id
NearbyPlaces.areaName|역 이름
NearbyPlaces.status|`OK` 찾음, `NONE` 없음, `UNAVAILABLE` 검색 불가
NearbyPlaces.radiusMeters|검색 반경(m)
NearbyPlaces.places|가게 목록
NearbyPlaces.page|현재 페이지
NearbyPlaces.hasMore|다음 페이지가 있는지
placeId|카카오 장소 id
NearbyPlace.name|가게 이름
category|업종
address|주소
walkMinutes|역에서 도보 시간(분)
placeUrl|카카오맵 주소
phone|전화번호
PlacePhoto.url|이미지 주소. 없으면 `null`
PlacePhoto.source|이미지가 실린 글 주소
HealthResponse.status|`UP` 정상, `DEGRADED` 일부 미연결, `DOWN` 연결 실패
HealthResponse.service|서비스 이름
HealthResponse.version|서비스 버전
HealthResponse.activeProfiles|실행 프로필
HealthResponse.components|구성 요소별 상태. 키는 이름
HealthResponse.timestamp|응답 시각
ComponentStatus.status|`UP`, `DOWN`, `NOT_CONFIGURED`
ComponentStatus.detail|설명
RecommendRequest.excludeStationIds|추천에서 뺄 역 id
JobView.jobId|추천 id
JobView.status|작업 상태. [코드 값](#1-6-코드-값)
JobView.method|`PURPOSE_FIT` 목적 맞춤, `MIDPOINT` 중간 지점
JobView.progress|진행 단계
JobView.result|추천 결과. 끝나기 전에는 `null`
JobView.error|실패 정보. 실패가 아니면 `null`
JobView.finishedAt|끝난 시각
JobView.history|DB에 저장된 요약. 전체 결과가 메모리에서 지워졌을 때만 표시
JobView.notice|요약만 표시하는 이유
JobView.stale|추천 이후 참여자 조건이 바뀌었는지
Progress.stage|현재 단계. [코드 값](#1-6-코드-값)
Progress.routesDone|조회한 경로 수
Progress.routesTotal|조회할 경로 수
JobError.code|오류 코드
JobError.message|오류 안내
RecommendationResult.status|`DONE`, `PARTIAL`, `FAILED`
RecommendationResult.versions|계산 기준 버전
RecommendationResult.recommendations|목적에 잘 맞는 곳. 최대 3개
RecommendationResult.nearbyRecommendations|가까운 곳. 최대 3개
RecommendationResult.balancedRecommendations|이동 시간이 고른 곳
RecommendationResult.commonSummary|전체 요약 문장
RecommendationResult.noCandidateWithinLimits|조건에 맞는 곳이 없을 때 안내
RecommendationResult.warnings|주의 사항
RecommendationResult.usage|외부 API 호출 수
RecommendationResult.midpoint|중간 역. `MIDPOINT` 방식일 때
Versions.policyVersion|추천 정책 버전
Versions.scoringVersion|점수 계산 버전
Versions.graphVersion|노선 데이터 버전
Versions.analysisVersion|상권 분석 버전
Versions.dataAsOf|데이터 기준일
NoCandidate.blockingParticipants|조건을 넘는 참여자
NoCandidate.nearestMaxMinutes|가장 가까운 곳의 최대 이동 시간(분)
Warning.code|주의 코드
Warning.candidateAreaId|관련된 역 id
Usage.transitProvider|경로 제공자
Usage.routeCalls|경로 조회 수
Usage.routeBudget|경로 조회 한도
Usage.placeSearchCalls|장소 검색 수
Midpoint.stationId|역 id
Midpoint.stationName|역 이름
Midpoint.distanceMeters|출발지들의 중심에서 역까지 거리(m)
Card.candidateAreaId|역 id. 투표와 확정에 쓴다
Card.displayName|장소 이름
Card.lines|노선
Card.arrivalPoint|만날 위치
Card.rank|순위
Card.selectionBenefits|추천 이유
Card.travel|이동 요약
Card.visitCandidates|주변 가게
Card.finalScore|최종 점수
Card.scores|세부 점수
Card.metrics|점수에 쓴 지표
Card.participants|참여자별 이동
Card.district|상권 특징
Card.purposeFit|목적 적합도
Card.homeLateCount|귀가 마감을 못 지키는 사람 수
ArrivalPoint.kind|`STATION` 역, `AREA` 상권 중심
ArrivalPoint.estimated|추정한 위치인지
ArrivalPoint.walkFromStationMinutes|역에서 도보 시간(분)
ArrivalPoint.walkCourse|산책 코스. 해당하는 장소만
WalkCourse.name|코스 이름
WalkCourse.meetingPoint|만나는 곳
WalkCourse.distanceMeters|코스 길이(m)
WalkCourse.minutes|걷는 시간(분)
WalkCourse.shape|코스 형태. 예: `LOOP` 순환
WalkCourse.connectedPath|이어진 길인지
WalkCourse.guideUrl|안내 페이지 주소
Benefit.code|이유 코드
Benefit.text|추천 이유
Benefit.detail|근거 문장
Benefit.basis|근거 수치
Benefit.evidencePlaceIds|근거가 된 장소 id
Basis.metric|지표
Basis.value|값
Basis.unit|단위
Basis.comparedTo|비교한 다른 후보의 값
Basis.quality|`VERIFIED` 확인, `ESTIMATED` 추정
Travel.maxMinutes|가장 오래 걸리는 사람의 시간(분)
Travel.spreadMinutes|가장 긴 시간과 짧은 시간의 차이(분)
Travel.spreadNote|시간 차이 안내
Travel.allWithinLimits|모두 조건 안에 드는지
Travel.blockedBy|조건을 넘는 참여자
Travel.estimated|추정한 시간인지
VisitCandidate.name|가게 이름
VisitCandidate.walkEstimated|도보 시간이 추정인지
VisitCandidate.unverified|확인하지 못한 항목
VisitCandidate.detailCategory|세부 업종
Scores.activity|목적 점수
Metric.code|지표 코드
Metric.label|지표 이름
Metric.group|지표 묶음
Metric.rawValue|원래 값
Metric.unit|단위
Metric.score|점수
Metric.status|값 상태
Metric.quality|값의 신뢰 구분
District.name|상권 이름
District.description|상권 설명
District.purposes|잘 맞는 목적. 최대 2개
PurposeFitView.level|`GOOD` 잘 맞음, `OK` 보통, `WEAK` 약함
PurposeFitView.headline|한 줄 평가
PurposeFitView.reasons|근거. 최대 3개
PurposeFitView.topPercent|추천 범위 역 중 상위 몇 %인지
PurposeFitView.activityTopPercent|상권 활성도가 수도권 역 중 상위 몇 %인지. 모르면 생략
ParticipantTravel.durationMinutes|이동 시간(분)
ParticipantTravel.transferCount|환승 횟수
ParticipantTravel.walkingMinutes|도보 시간(분). 모르면 `null`
ParticipantTravel.limitMinutes|최대 이동 시간(분)
ParticipantTravel.withinLimit|조건 안에 드는지
ParticipantTravel.legs|구간별 경로
ParticipantTravel.walkingEstimated|도보 시간에 추정이 들어갔는지
ParticipantTravel.walkNote|도보 제한 안내
ParticipantTravel.originNear|공유용 출발지. 예: 강남역 근처
ParticipantTravel.preference|교통수단 선호
ParticipantTravel.preferenceScore|선호 충족도 0 ~ 100
ParticipantTravel.nearPoint|지도에 표시할 출발지 근처 역 좌표
ParticipantTravel.routeScope|`FULL` 전체 경로, `TRANSIT_ONLY` 처음과 마지막 도보 제외
ParticipantTravel.timing|출발, 귀가 시각. 약속 시간을 확정했을 때
RouteLeg.mode|`SUBWAY`, `BUS`, `WALKING`, `BUS_AND_SUBWAY`, `UNKNOWN`
RouteLeg.durationSeconds|구간 시간(초)
RouteLeg.points|지도에 그릴 좌표
RouteLeg.lineNames|노선 이름
RouteLeg.boardingStop|타는 곳
RouteLeg.alightingStop|내리는 곳
StoredRecommendation.id|추천 id
StoredRecommendation.method|추천 방식
StoredRecommendation.status|작업 상태
StoredRecommendation.stage|마지막 단계
StoredRecommendation.errorCode|오류 코드
StoredRecommendation.errorMessage|오류 안내
StoredRecommendation.inputSnapshot|추천할 때의 조건
StoredRecommendation.policyVersion|추천 정책 버전
StoredRecommendation.scoringVersion|점수 계산 버전
StoredRecommendation.graphVersion|노선 데이터 버전
StoredRecommendation.routeCalls|경로 조회 수
StoredRecommendation.placeCalls|장소 검색 수
StoredRecommendation.finishedAt|끝난 시각
StoredRecommendation.candidates|저장된 후보
StoredCandidate.stationGroupId|역 id
StoredCandidate.name|역 이름
StoredCandidate.rank|목적 맞춤 순위
StoredCandidate.scoreA|목적 점수
StoredCandidate.benefitCodes|추천 이유 코드
StoredCandidate.excludedReason|제외한 이유
StoredCandidate.balancedRank|고른 이동 순위
StoredCandidate.nearbyRank|가까운 순위
'''.strip().splitlines():
    k, v = line.split('|', 1)
    D[k] = v

# 여러 API 가 함께 쓰거나 큰 객체는 4절에 한 번만 적는다.
SHARED = [('MeetingView', '모임'), ('ParticipantView', '참여자'), ('ArrivalPoint', '만날 위치'), ('ScheduleView', '일정'),
          ('ApplyResult', '일정 저장 결과'), ('JobView', '추천 작업'), ('RecommendationResult', '추천 결과'), ('Card', '추천 결과 카드'),
          ('ParticipantTravel', '참여자별 이동'), ('StoredRecommendation', '저장된 추천 요약')]
SHARED_NAMES = {n for n, _ in SHARED}

# 자동 예시에 쓸 값
V = {'nickname': '민지', 'code': 'K7M2QX9A', 'createdAt': '2026-12-21T09:30:00Z', 'title': '금요일 저녁 모임', 'purposeLabel': '식사',
     'subpurposeCode': 'DINING_MEAL', 'date': '2026-12-26', 'start': '18:00', 'end': '21:00', 'shareToken': 'Qm9xT2k...',
     'participantToken': 'pT4nLw8...', 'lat': 37.4977, 'lng': 127.0279, 'originStationId': 'G0017', 'maxTravelMinutes': 45,
     'maxTransfers': 1, 'maxWalkingMinutes': 15, 'preference': 'OPTIMAL', 'shareRoute': True, 'homeBy': '23:00',
     'SavedPlaceRequest.label': '회사', 'SavedPlaceView.label': '회사', 'displayName': '강남역 2호선', 'Origin.label': '강남역',
     'groupIds': [1, 3], 'GroupRequest.name': '대학 친구', 'GroupView.name': '대학 친구', 'GroupView.count': 4, 'codes': ['K7M2QX9A', 'P3WZ8RTC'],
     'invited': 2, 'favorite': True, 'recommendationId': 'a1b2c3d4', 'stationGroupId': 'G0017', 'excludeStationIds': ['G0019'],
     'answer': 'YES', 'participantId': 12, 'RequestResult.status': 'REQUESTED', 'version': 3}
MEETING = {'title': '금요일 저녁 모임', 'subpurposeCode': 'DINING_MEAL', 'purposeLabel': '식사', 'createdAt': '2026-12-21T09:30:00Z',
           'participants': [{'id': 12, 'nickname': '민지', 'displayLocation': '강남역 근처', 'hasLocation': True, 'preference': 'OPTIMAL',
                             'maxTravelMinutes': 45, 'maxTransfers': 1, 'maxWalkingMinutes': None, 'me': True, 'shareRoute': True, 'addedByHost': False}],
           'latestRecommendationId': 'a1b2c3d4', 'host': False, 'myParticipantId': 12,
           'decision': {'recommendationId': 'a1b2c3d4', 'tallies': [{'stationGroupId': 'G0017', 'count': 1, 'voters': ['민지']}],
                        'myVote': 'G0017', 'confirmed': None},
           'schedule': {'mode': 'POLL', 'confirmedTime': None}}
SCHEDULE = {'mode': 'POLL', 'candidateDates': ['2026-12-26', '2026-12-27'], 'confirmedTime': None, 'editable': True,
            'participants': [{'id': 12, 'nickname': '민지', 'responded': True}, {'id': 13, 'nickname': '준호', 'responded': True}], 'myParticipantId': 12,
            'myAvailability': {'2026-12-26': {'type': 'RANGES', 'ranges': [{'start': '18:00', 'end': '21:00'}]}},
            'allAvailable': [{'date': '2026-12-26', 'start': '18:00', 'end': '21:00', 'availableCount': 2, 'available': [12, 13]}]}
RUNNING = {'jobId': 'a1b2c3d4', 'status': 'RUNNING', 'method': 'PURPOSE_FIT', 'progress': {'stage': 'ROUTING', 'routesDone': 3, 'routesTotal': 16},
           'result': None, 'error': None, 'createdAt': '2026-12-21T09:30:00Z', 'finishedAt': None}
CARD = {'candidateAreaId': 'G0017', 'displayName': '강남', 'rank': 1,
        'travel': {'maxMinutes': 32, 'spreadMinutes': 8, 'allWithinLimits': True, 'estimated': False},
        'purposeFit': {'level': 'GOOD', 'headline': '식사 모임에 잘 맞아요'},
        'participants': [{'nickname': '민지', 'durationMinutes': 32, 'transferCount': 1, 'limitMinutes': 45, 'withinLimit': True}]}
RESULT = {'status': 'DONE', 'subpurposeCode': 'DINING_MEAL', 'recommendations': [CARD], 'nearbyRecommendations': [], 'warnings': []}
DONE = {'jobId': 'a1b2c3d4', 'status': 'DONE', 'method': 'PURPOSE_FIT', 'progress': {'stage': 'DONE', 'routesDone': 16, 'routesTotal': 16},
        'result': RESULT, 'error': None, 'createdAt': '2026-12-21T09:30:00Z', 'finishedAt': '2026-12-21T09:30:12Z', 'stale': False}
RESP_EX = {
 'ParticipantView': MEETING['participants'][0], 'JoinResponse': {'participantToken': 'pT4nLw8...', 'participant': MEETING['participants'][0]},
 'MeetingView': MEETING, 'ScheduleView': SCHEDULE, 'RecommendationResult': RESULT,
 'CreateMeetingResponse': {'shareToken': 'Qm9xT2k...', 'hostToken': None, 'meeting': {'title': '금요일 저녁 모임', 'subpurposeCode': 'DINING_MEAL', 'purposeLabel': '식사', 'participants': [], 'host': True}},
 'FriendsView': {'code': 'H4NB6YTE', 'friends': [{'code': 'K7M2QX9A', 'nickname': '민지', 'groups': [1], 'met': 5, 'favorite': True, 'lastMet': '2026-12-19'}],
                 'received': [{'code': 'P3WZ8RTC', 'nickname': '준호'}], 'sent': [], 'groups': [{'id': 1, 'name': '대학 친구', 'count': 4}]},
 'MyMeetingView[]': [{'shareToken': 'Qm9xT2k...', 'title': '금요일 저녁 모임', 'purposeLabel': '식사', 'role': 'HOST', 'status': 'CONFIRMED', 'confirmedStationName': '강남',
                      'createdAt': '2026-12-21T09:30:00Z', 'timeDate': '2026-12-26', 'timeStart': '18:00', 'timeEnd': '21:00'}],
 'SharedMeeting[]': [{'title': '금요일 저녁 모임', 'purposeLabel': '식사', 'date': '2026-12-26', 'start': '18:00', 'place': '강남',
                      'with': [{'nickname': '준호', 'code': None}], 'shareToken': 'Qm9xT2k...'}],
 'DeparturesView': {'ready': True, 'homeBys': {'12': '23:00'}, 'date': '2026-12-26', 'start': '18:00', 'end': '21:00', 'placeName': '강남', 'source': 'RECOMMENDATION',
                    'rows': [{'participantId': 12, 'nickname': '민지', 'me': True, 'status': 'OK', 'travelMinutes': 32, 'leaveBy': {'time': '17:25', 'dayOffset': 0},
                              'homeArrival': {'time': '21:35', 'dayOffset': 0}, 'homeBy': '23:00', 'homeStatus': 'OK'}]},
 'ConfirmedRouteView': {'ready': True, 'card': {'candidateAreaId': 'G0017', 'displayName': '강남', 'participants': [
     {'nickname': '민지', 'durationMinutes': 32, 'transferCount': 1, 'legs': [{'mode': 'SUBWAY', 'durationSeconds': 1500, 'lineNames': ['2호선'], 'boardingStop': '홍대입구', 'alightingStop': '강남'}]}]}},
 'Preview': {'source': 'AI', 'changes': [{'field': 'maxTransfers', 'label': '환승', 'before': '상관없음', 'after': '1회까지'}], 'suggestions': [], 'notApplied': [],
             'patch': {'maxTransfers': 1}, 'tools': []},
 'ConditionApplyResult': {'participant': None, 'suggestionsAdded': 0, 'availabilityDays': 1, 'homeByChanged': False},
 'InterpretView': {'purpose': 'CAFE_TALK', 'purposeLabel': '카페, 대화', 'themeCode': 'activity', 'themeLabel': '방탈출, 보드게임, 공방', 'keyword': '보드게임', 'source': 'DICTIONARY', 'storeBasis': False,
                   'message': '방탈출, 보드게임, 공방 카페, 대화 기준으로 찾을게요.'},
 'AreaStory': {'name': '강남역 일대', 'story': '식당과 카페가 가까이 모여 있어 저녁 약속을 잡기 좋아요.', 'tags': ['맛집', '카페'], 'source': 'LLM'},
 'StationOption[]': [{'id': 'G0017', 'name': '강남', 'lines': ['2호선', '신분당선'], 'lat': 37.4977, 'lng': 127.0279}],
 'PurposeOption[]': [{'code': 'SOCIAL_GENERAL', 'label': '친목'}, {'code': 'DINING_MEAL', 'label': '식사'}],
 'ApiUsage[]': [{'api': 'ROUTE', 'date': '2026-12-22', 'calls': 120, 'limit': 1000, 'quotaHit': False}],
 'LocationOption[]': [{'kind': 'STATION', 'label': '강남', 'detail': '2호선, 신분당선', 'lat': 37.4977, 'lng': 127.0279, 'stationId': 'G0017', 'nearStation': '강남'}],
 'NearbyPlaces': {'areaId': 'G0017', 'areaName': '강남', 'status': 'OK', 'radiusMeters': 500, 'places': [{'placeId': '12345678', 'name': '예시 식당', 'category': '한식', 'address': '서울 강남구 ...',
                  'walkMinutes': 4, 'placeUrl': 'https://place.map.kakao.com/12345678', 'phone': '02-000-0000', 'lat': 37.498, 'lng': 127.028}], 'page': 1, 'hasMore': True},
 'PlacePhoto': {'url': 'https://.../thumb.jpg', 'source': 'https://...'},
 'HealthResponse': {'status': 'UP', 'service': 'meetpoint', 'version': '0.0.1-SNAPSHOT', 'activeProfiles': ['local'], 'components': {'database': {'status': 'UP', 'detail': 'PostGIS 3.4.3'}}, 'timestamp': '2026-12-22T17:19:50+09:00'},
}
RESP_AT = {33: RUNNING, 54: RUNNING, 34: DONE, 55: DONE,
           40: {'applied': False, 'schedule': None, 'confirmation': {'kind': 'DROP_RESPONSES', 'droppedResponses': 2, 'unavailableNicknames': []}},
           42: {'applied': False, 'schedule': None, 'confirmation': {'kind': 'UNAVAILABLE', 'droppedResponses': 0, 'unavailableNicknames': ['준호']}}}
RESP_AT[30] = {**MEETING['participants'][0], 'id': 13, 'nickname': '준호', 'me': False, 'shareRoute': False, 'addedByHost': True}
RESP_AT[31] = {**MEETING['participants'][0], 'maxTravelMinutes': 60, 'maxTransfers': None}
RESP_AT[37] = {**MEETING, 'host': True, 'decision': {**MEETING['decision'], 'confirmed': {'stationGroupId': 'G0017', 'stationName': '강남', 'confirmedAt': '2026-12-22T09:00:00Z', 'fromLatestRecommendation': True}}}
RESP_AT[36] = {**MEETING, 'decision': {'recommendationId': 'a1b2c3d4', 'tallies': [], 'myVote': None, 'confirmed': None}}
JOIN = {'nickname': '민지', 'origin': {'label': '강남역', 'lat': 37.4977, 'lng': 127.0279}, 'maxTravelMinutes': 45, 'maxTransfers': 1, 'preference': 'OPTIMAL', 'shareRoute': True}
REQ_AT = {
    4: {'nickname': '민지'},
 25: {'subpurposeCode': 'DINING_MEAL', 'title': '금요일 저녁 모임', 'schedule': {'mode': 'POLL', 'candidateDates': ['2026-12-26', '2026-12-27']}},
 27: {'title': '토요일 점심 모임'}, 29: JOIN, 30: {'nickname': '준호', 'originStationId': 'G0017', 'maxTravelMinutes': 45, 'maxTransfers': 1}, 31: {'maxTravelMinutes': 60, 'clearMaxTransfers': True},
 40: {'mode': 'HOST', 'time': {'date': '2026-12-26', 'start': '18:00', 'end': '21:00'}, 'confirm': False},
 41: {'days': {'2026-12-26': {'type': 'RANGES', 'ranges': [{'start': '18:00', 'end': '21:00'}]}, '2026-12-27': {'type': 'NONE'}}},
 42: {'date': '2026-12-26', 'start': '18:00', 'end': '21:00', 'confirm': False},
 47: {'text': '환승은 한 번까지만 하고 싶어요'}, 48: {'maxTransfers': 1},
 50: {'text': '보드게임 카페', 'selected': 'SOCIAL_GENERAL'},
}
for n in (54, 56, 57):
    REQ_AT[n] = {'subpurposeCode': 'DINING_MEAL', 'participants': [{'nickname': '민지', 'originStationId': 'G0017', 'maxTravelMinutes': 45}, {'nickname': '준호', 'originStationId': 'G0019'}]}

missing_desc, bad_examples = set(), []


def tname(v):
    if '$ref' in v:
        return v['$ref'].split('/')[-1]
    ty = v.get('type', 'object')
    if ty == 'array':
        return tname(v.get('items', {})) + '[]'
    if ty == 'integer':
        return 'long' if v.get('format') == 'int64' else 'int'
    return {'number': 'double'}.get(ty, ty)


def shown(v):
    """표에 보일 타입. 객체 이름 대신 object 로 쓴다."""
    t = tname(v)
    return ('object' + ('[]' if t.endswith('[]') else '')) if t.removesuffix('[]') in S else t


def rule(v, required=False):
    r = []
    if 'enum' in v:
        if len(v['enum']) > 4 or 'OPTIMAL' in v['enum']:
            r.append('[코드 값](#1-6-코드-값)')
    if v.get('type') == 'string' and 'maxLength' in v:
        low = v.get('minLength') or (1 if required else 0)
        r.append(f"{low} ~ {v['maxLength']}자" if low else f"최대 {v['maxLength']}자")
    if 'minimum' in v and 'maximum' in v:
        r.append(f"{v['minimum']:g} ~ {v['maximum']:g}")
    if v.get('type') == 'array' and 'maxItems' in v:
        r.append(f"최대 {v['maxItems']}개")
    return ', '.join(r)


def describe(owner, field, v, with_rule, required=False):
    d = D.get(f'{owner}.{field}') or D.get(field)
    if d is None:
        missing_desc.add(f'{owner}.{field}')
        d = ''
    r = rule(v, required) if with_rule else ''
    if r and '최대' in d and '최대' in r and '개' in r:
        r = ''  # 설명에 더 엄격한 한도가 이미 있다
    return f'{d} ({r})' if r and '[' not in r else f'{d}. {r}' if r else d


def link(name):
    return f'[{name}](#{name.lower()})'


def rows(name, prefix='', request=False, trail=()):
    s, out = S[name], []
    req = set(s.get('required', []))
    props = list(s.get('properties', {}).items())
    if request:
        props.sort(key=lambda kv: kv[0] not in req)
    for k, v in props:
        t = tname(v)
        base = t.removesuffix('[]')
        extra = v.get('additionalProperties')
        d = describe(name, k, v, request, k in req)
        inner = None
        if base in SHARED_NAMES and not request:
            d += f'. {link(base)}'
        elif base in S:
            inner = (base, f"{prefix}{k}{'[]' if t.endswith('[]') else ''}.")
        elif isinstance(extra, dict) and tname(extra) in S:
            inner = (tname(extra), f'{prefix}{k}.{{key}}.')
        cells = [f'`{prefix}{k}`', shown(v)] + ([('필수' if k in req else '선택')] if request else []) + [d]
        out.append('| ' + ' | '.join(cells) + ' |')
        if inner and inner[0] not in trail:
            out += rows(inner[0], inner[1], request, trail + (name,))
    return out


def table(name, request=False, prefix=''):
    head = ['| 필드 | 타입 | 필수 | 설명 |', '|---|---|---|---|'] if request else ['| 필드 | 타입 | 설명 |', '|---|---|---|']
    return '\n'.join(head + rows(name, prefix, request))


def sample(name):
    out = {}
    for k, v in S[name].get('properties', {}).items():
        t = tname(v)
        base = t.removesuffix('[]')
        val = V.get(f'{name}.{k}', V.get(k))
        if val is None:
            if base in S:
                val = sample(base)
                val = [val] if t.endswith('[]') else val
            else:
                val = 1 if t in ('int', 'long') else True if t == 'boolean' else None
                if val is None:
                    bad_examples.append(f'예시 값 없음: {name}.{k}')
        out[k] = val
    return out


def check(value, name, where):
    """손으로 쓴 예시가 스키마에 있는 필드만 쓰고 필수 필드를 빠뜨리지 않는지 본다."""
    if isinstance(value, list):
        for x in value:
            check(x, name.removesuffix('[]'), where)
        return
    if not isinstance(value, dict) or name not in S:
        return
    props = S[name].get('properties', {})
    for k in set(S[name].get('required', [])) - set(value):
        bad_examples.append(f'{where}: 필수 {name}.{k} 없음')
    for k, x in value.items():
        if k not in props:
            bad_examples.append(f'{where}: {name}.{k} 는 없는 필드')
            continue
        t, extra = tname(props[k]), props[k].get('additionalProperties')
        want = {'int': int, 'long': int, 'double': (int, float), 'string': str, 'boolean': bool}.get(t, list if t.endswith('[]') else dict)
        if x is not None and (not isinstance(x, want) or (want is int and isinstance(x, bool))):
            bad_examples.append(f'{where}: {name}.{k} 타입이 {t} 아님')
        if isinstance(extra, dict) and isinstance(x, dict):
            for y in x.values():
                check(y, tname(extra), where)
        else:
            check(x, t.removesuffix('[]'), where)


def dump(v, level=0):
    """한 줄에 들어가는 객체는 한 줄로 써서 예시를 짧게 유지한다."""
    flat = json.dumps(v, ensure_ascii=False)
    if not isinstance(v, (dict, list)) or not v or (level > 0 and len(flat) + level * 2 <= 88):
        return flat
    pad = '  ' * (level + 1)
    if isinstance(v, dict):
        body = [f'{pad}{json.dumps(k, ensure_ascii=False)}: {dump(x, level + 1)}' for k, x in v.items()]
        return '{\n' + ',\n'.join(body) + '\n' + '  ' * level + '}'
    return '[\n' + ',\n'.join(pad + dump(x, level + 1) for x in v) + '\n' + '  ' * level + ']'


def anchor(text):
    text = re.sub(r'[^\w\- ]', '', text.lower())
    return re.sub(r'-+', '-', text.replace(' ', '-'))


lines = []
P = lines.append
A = [(area, e) for area, _, es in AREAS for e in es]
P(f'''# 랑데부 API 명세서

| 항목 | 내용 |
|---|---|
| Base URL | `http://localhost:8080` |
| 형식 | REST, JSON (UTF-8) |
| API 수 | {len(A)}개 |
| 인증 | 카카오 로그인 세션 또는 참여자 토큰 |
| Swagger UI | `http://localhost:8080/swagger-ui/index.html` |
| 기준 | 2026-12-24, 컨트롤러 코드와 로컬 OpenAPI |

메서드와 경로를 한 쌍으로 센다. 로컬 OpenAPI의 52개 경로에 66개 작업이 있다. 여기에 Spring Security가 처리하는 카카오 로그인 시작·콜백·로그아웃과 설정으로 켜는 개발용 로그인(API-01~04)을 포함했다.

[공통 규칙](#1-공통-규칙) | [API 목록](#2-api-목록) | [API 상세](#3-api-상세) | [공통 객체](#4-공통-객체)

## 1. 공통 규칙

### 1-1. 권한

| 권한 | 확인 방법 | 확인되지 않으면 |
|---|---|---|
| 공개 | 없음 | - |
| 로그인 | 카카오 로그인 세션 | 401 `LOGIN_REQUIRED` |
| 링크 | 모임 참여 링크의 `shareToken` | 404 `RESOURCE_NOT_FOUND` |
| 참여자 | 회원 세션 또는 참여자 토큰 | 401 `UNAUTHORIZED`, 403 `FORBIDDEN` |
| 본인 | 해당 참여자의 회원 세션 또는 참여자 토큰 | 401 `UNAUTHORIZED`, 403 `FORBIDDEN` |
| 추가한 방장 | 방장이 직접 추가한 참여자일 때 그 모임의 방장 | 401 `UNAUTHORIZED`, 403 `FORBIDDEN` |
| 방장 | 모임을 만든 회원의 세션 | 401 `LOGIN_REQUIRED`, 403 `FORBIDDEN` |

### 1-2. 요청 헤더

| 헤더 | 언제 | 값 |
|---|---|---|
| `Authorization` | 비회원 참여자가 본인을 확인할 때 | `Bearer {{participantToken}}` |
| `X-XSRF-TOKEN` | 세션이 있는 상태에서 POST, PUT, PATCH, DELETE를 보낼 때 | `XSRF-TOKEN` 쿠키 값 |
| `Content-Type` | 본문을 보낼 때 | `application/json` |

위 헤더는 각 API의 파라미터 표에서 생략한다. `participantToken`은 모임에 참여할 때 한 번만 받는다.

본문 표에서 `schedule.mode`는 `schedule` 객체 안의 `mode` 필드다. 하위 필드의 필수는 그 객체를 보낼 때 적용된다.

### 1-3. 날짜와 시간

| 종류 | 형식 | 예시 |
|---|---|---|
| 일시 | ISO 8601 | `2026-12-21T09:30:00Z` |
| 날짜 | `YYYY-MM-DD` | `2026-12-26` |
| 시각 | `HH:mm`, 30분 단위로 입력 | `18:30` |

### 1-4. 상태 코드

| 코드 | 의미 |
|---|---|
| 200 OK | 조회, 수정 성공 |
| 201 Created | 생성 성공 |
| 202 Accepted | 추천 작업 접수 |
| 204 No Content | 성공, 본문 없음 |
| 302 Found | 로그인 화면 이동 |
| 4xx | 요청 오류 |
| 5xx | 서버 오류 |

### 1-5. 오류

모든 오류는 같은 형식으로 응답한다.

```json
{{
  "code": "INVALID_INPUT",
  "message": "요청 값이 올바르지 않습니다.",
  "status": 400,
  "path": "/api/meetings",
  "requestId": "3f2a...",
  "timestamp": "2026-12-21T12:00:00+09:00",
  "fieldErrors": [{{ "field": "nickname", "reason": "크기가 0에서 20 사이여야 합니다" }}]
}}
```

| 코드 | HTTP | 상황 |
|---|---|---|
| `INVALID_INPUT` | 400 | 입력값이 규칙에 맞지 않음. `fieldErrors`에 필드별 이유 표시 |
| `MALFORMED_REQUEST` | 400 | JSON 형식 오류 |
| `UNAUTHORIZED` | 401 | 본인 확인 정보가 없음 |
| `LOGIN_REQUIRED` | 401 | 로그인 필요 |
| `FORBIDDEN` | 403 | 권한 없음 |
| `RESOURCE_NOT_FOUND` | 404 | 대상이 없음 |
| `METHOD_NOT_ALLOWED` | 405 | 지원하지 않는 메서드 |
| `CONFLICT` | 409 | 현재 상태에서 할 수 없음 |
| `HOSTING_ACTIVE_MEETINGS` | 409 | 주최 중인 모임이 있어 탈퇴 불가 |
| `SAVED_PLACE_LIMIT` | 409 | 내 장소 개수 초과 |
| `ALREADY_JOINED_AS_MEMBER` | 409 | 이미 참여한 모임 |
| `TOO_MANY_REQUESTS` | 429 | 시간당 요청 제한 초과 |
| `QUOTA_EXCEEDED` | 429 | 장소 검색 한도 부족. 추천 중 경로 한도가 부족하면 예상 시간으로 전환 |
| `INTERNAL_ERROR` | 500 | 서버 오류 |
| `SERVICE_UNAVAILABLE` | 503 | DB 또는 외부 서비스 연결 불가 |

입력값 검증, 권한, 요청 제한 오류는 모든 API에 똑같이 적용된다. API 상세에는 그 API에서만 확인할 오류를 적는다.

### 1-6. 코드 값

| 구분 | 코드 |
|---|---|
| 모임 목적 | `SOCIAL_GENERAL` 친목<br>`DINING_MEAL` 식사<br>`DRINKING_GENERAL` 술자리<br>`CAFE_TALK` 카페, 대화<br>`HOBBY_KARAOKE` 노래방, 놀거리<br>`STUDY_GROUP` 스터디, 회의<br>`SPORTS_INDOOR` 실내 스포츠<br>`HOBBY_BOARDGAME` 보드게임, 방탈출 |
| 교통수단 선호 | `OPTIMAL` 최적<br>`SUBWAY_FIRST` 지하철 우선<br>`BUS_FIRST` 버스 우선<br>`MIN_TRANSFER` 최소 환승 |
| 추천 작업 상태 | `QUEUED` 대기<br>`RUNNING` 진행<br>`DONE` 완료<br>`PARTIAL` 일부 완료<br>`FAILED` 실패 |
| 추천 진행 단계 | `QUEUED` 대기<br>`ESTIMATING` 후보 계산<br>`ROUTING` 경로 조회<br>`PLACES` 가게 검색<br>`DONE` 완료 |
| 목적 해석 방법 | `DICTIONARY` 사전<br>`LLM` AI<br>`FALLBACK` 기본 목적 사용 |

## 2. API 목록

| 영역 | 기능 | API 수 |
|---|---|---|''')
for i, (area, desc, es) in enumerate(AREAS, 1):
    P(f'| [{area}](#{anchor(f"2-{i} {area}")}) | {desc} | {len(es)} |')
P('\n기능 이름을 누르면 상세로 이동한다. 번호는 API를 추가한 순서다.\n\nAPI-30, 45, 47 ~ 49, 58은 서버에만 있고 화면에서는 호출하지 않는다.\n')
for i, (area, _, es) in enumerate(AREAS, 1):
    P(f'### 2-{i}. {area}\n')
    P('| 번호 | 메서드 | 경로 | 기능 | 권한 |\n|---|---|---|---|---|')
    for n, m, p, name, _, auth, *_ in es:
        P(f'| API-{n:02d} | **{m}** | `{p}` | [{name}](#{anchor(f"API-{n:02d} {name}")}) | {auth} |')
    P('')
P('## 3. API 상세\n')
for i, (area, _, es) in enumerate(AREAS, 1):
    P(f'### 3-{i}. {area}\n')
    P('[API 목록으로](#2-api-목록)\n')
    for n, m, p, name, desc, auth, ok, limit, req, errors in es:
        P(f'#### API-{n:02d} {name}\n')
        if n == 33:
            P('**출발지 검색부터 결과까지**\u3000API-59에서 고른 좌표를 API-29로 등록한다. 방장이 API-33을 호출하면 서버가 참여자의 좌표와 이동 조건을 읽는다. 클라이언트는 API-34로 작업 상태와 결과를 확인한다. 투표는 API-35, 확정은 API-37이다.\n\n일반 추천은 보정한 상권 중심을 도착점으로 쓰고, 보정하지 않은 곳은 역 좌표를 쓴다. [추천 엔진 설계서](RecommendationEngine.md) 7~9절에 경로 추정과 최종 검증 기준이 있다.\n')
        P(f'```http\n{m} {p}\n```\n')
        P(desc + '\n')
        status = ' / '.join(f'{c} {STATUS[c]}' for c in ok.split(' / '))
        P('| 권한 | 성공 | 요청 제한 | 요구사항 |\n|---|---|---|---|')
        P(f"| {auth} | {status} | {f'시간당 {limit}회' if limit else '-'} | {req} |\n")
        op = paths.get(p, {}).get(m.lower())
        if op is None and n > 4:
            raise ValueError(f'OpenAPI 에 없는 API: {m} {p}')
        op = op or {}
        ps = [x for x in op.get('parameters', []) if x['name'] not in ('Authorization', 'X-Host-Token')]
        if n == 1:
            P('**파라미터**\n\n| 이름 | 위치 | 타입 | 필수 | 설명 |\n|---|---|---|---|---|')
            P('| `redirect` | query | string | 선택 | 로그인 뒤 이동할 화면 경로 |\n')
        if ps:
            P('**파라미터**\n\n| 이름 | 위치 | 타입 | 필수 | 설명 |\n|---|---|---|---|---|')
            for x in ps:
                v = x.get('schema', {})
                d = PARAM_AT.get((n, x['name'])) or PARAMS.get(x['name']) or ('참여자 id' if x['name'] == 'id' else '')
                if not d:
                    missing_desc.add(f'API-{n}:{x["name"]}')
                if 'enum' in v:
                    d += '. 다른 값: ' + ', '.join(f'`{e}`' for e in v['enum'] if e != 'PURPOSE_FIT')
                r = rule({k: y for k, y in v.items() if k != 'enum'}, x.get('required'))
                need = x.get('required') or (n, x['name']) in REQUIRED_PARAM
                P(f"| `{x['name']}` | {x['in']} | {tname(v)} | {'필수' if need else '선택'} | {d}{f' ({r})' if r else ''} |")
            P('')
        rb = op.get('requestBody')
        body = 'DevLoginRequest' if n == 4 else tname(list(rb['content'].values())[0]['schema']) if rb else None
        if body in S:
            P(f'**요청 본문**\n\n{table(body, request=True)}\n')
            ex = REQ_AT.get(n) or sample(body)
            check(ex, body, f'API-{n:02d} 요청')
            P(f'```json\n{dump(ex)}\n```\n')
        elif body:
            P('**요청 본문**\n\n이미지 파일 (`image/png`, `image/jpeg`, `image/webp`)\n')
        content = op.get('responses', {}).get('200', {}).get('content')
        rt = RESPONSE.get(n) or (tname(list(content.values())[0]['schema']) if content else None)
        if ok in ('204', '302'):
            P('**응답** 본문 없음\n')
        elif rt and rt.removesuffix('[]') in S:
            base = rt.removesuffix('[]')
            ex = RESP_AT.get(n) or RESP_EX.get(rt)
            if ex is None:
                ex = [sample(base)] if rt.endswith('[]') else sample(base)
            check(ex, base, f'API-{n:02d} 응답')
            P('**응답**\n')
            P(f'```json\n{dump(ex)}\n```\n')
            if base in SHARED_NAMES:
                P(f'필드 설명: {link(base)}\n')
            else:
                P(table(base, prefix='[].' if rt.endswith('[]') else '') + '\n')
        else:
            P('**응답** 이미지 파일\n')
        if errors:
            P('**오류**\n\n| HTTP | 코드 | 상황 |\n|---|---|---|')
            for c, when in errors:
                P(f'| {HTTP[c]} | `{c}` | {when} |')
            P('')

P('## 4. 공통 객체\n')
P('여러 API가 함께 쓰는 응답 객체다. 추천 관련 객체에서 값이 없는 필드는 응답에서 빠질 수 있다. 3절의 응답 예시는 일부 필드를 생략했다.\n')
P('| 객체 | 내용 |\n|---|---|')
for n, d in SHARED:
    P(f'| {link(n)} | {d} |')
P('')
for n, d in SHARED:
    P(f'### {n}\n\n{d}\n\n{table(n)}\n')

open(sys.argv[2], 'w').write('\n'.join(lines).rstrip() + '\n')

listed = {(m, p) for _, (n, m, p, *_) in A}
print('문서에 없는 API:', [(m.upper(), p) for p, ops in paths.items() for m in ops if (m.upper(), p) not in listed])
print('번호:', len(A), '연속' if sorted(e[0] for _, e in A) == list(range(1, len(A) + 1)) else '오류')
print('설명 없는 필드:', sorted(missing_desc))
print('예시 문제:', sorted(set(bad_examples)))
