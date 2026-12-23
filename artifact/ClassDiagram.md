# 랑데부 Class Diagram

[목차와 검색이 있는 HTML 열람본](index.html#ClassDiagram)

- 대상: 백엔드 `backend/src/main/java/com/example/meetpoint` (Spring Boot)
- 핵심 메서드만 표시한다. 토큰 문자열과 `Actor`를 받는 같은 이름의 메서드는 하나로 묶었다.
- 색은 클래스의 소속 영역을 나타낸다. 한글 이름 아래에 실제 클래스명을, 오른쪽 위에 역할을 표시했다.
- 각 행은 구분, 한글 설명, 이름, 타입 순이다. `+`는 public, `~`는 패키지 접근을 뜻한다.
- 다른 그림에서 자세히 다루는 클래스는 `참조`로 표시하고 이름만 남겼다.

## 0. 전체 구조

![랑데부 전체 클래스 구조](diagrams/uml-all.svg)

[전체 구조 크게 열기](diagrams/uml-all.svg)

**관계선 읽기**

| 관계 | 표기 | 읽는 방법 |
|---|---|---|
| 연관 | 실선 화살표 | 화살표가 가리키는 객체를 참조한다. |
| 의존 | 점선 화살표 | 해당 클래스를 사용한다. |
| 상속, 구현 | 빈 삼각형 | 실선은 상위 클래스, 점선은 구현 대상 인터페이스를 가리킨다. |
| 합성 | 채운 마름모 | 마름모가 있는 클래스가 구성 요소를 포함한다. |

**영역별로 찾기**

| 색 | 영역 | 상세 도표 | 중심 클래스 |
|---|---|---|---|
| 파랑 | 회원, 친구 | 1-1 ~ 1-2 | `MemberService`, `FriendService` |
| 초록 | 모임, 일정, 출발 시각 | 2-1 ~ 2-4 | `MeetingService`, `ScheduleService` |
| 보라 | 추천, 교통, 장소 | 3-1 ~ 3-5 | `PrototypeRecommendationService` |
| 주황 | 생성형 AI | 4-1 ~ 4-3 | `PurposeInterpreter`, `ConditionAgent` |
| 회색 | 공통 | 5-1 ~ 5-2 | `SecurityConfig`, `GlobalExceptionHandler` |

### 0-1. 계층 구조

| 계층 | 책임 |
|---|---|
| Controller | 요청을 검증하고 인증 정보를 읽는다. |
| Service | 업무 규칙과 권한을 확인하고 트랜잭션을 관리한다. |
| Repository | JdbcTemplate으로 SQL을 실행하고 결과를 record로 변환한다. 명세서의 Mapper 역할을 맡는다. |

![UML 클래스 다이어그램 1](diagrams/uml-01.svg)

[원본 크기로 열기](diagrams/uml-01.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-01-links.svg)

![Controller · Service · Repository · ExternalClient](diagrams/class-01-1.svg)

![PostgreSQL](diagrams/class-01-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction LR
    class Controller {
        <<RestController>>
        REST 엔드포인트
        요청 검증 · 인증 정보 꺼내기
    }
    class Service {
        <<Service>>
        업무 규칙 · 권한 확인
        트랜잭션 · 요청 제한
    }
    class Repository {
        <<Repository>>
        JdbcTemplate + SQL
        결과를 record 로 매핑
    }
    class ExternalClient {
        <<interface>>
        카카오 경로 · 장소
        Spring AI ChatClient
    }
    class PostgreSQL {
        <<Database>>
        PostgreSQL 16 + PostGIS
    }
    Controller --> Service
    Service --> Repository
    Service --> ExternalClient
    Repository --> PostgreSQL
```

</details>

<details>
<summary>패키지별 전체 클래스 목록 보기</summary>

| 패키지 | Controller | Service | Repository / Client | 하는 일 |
|---|---|---|---|---|
| `member` | MemberController, AvatarController, DevLoginController | MemberService, SavedPlaceService, KakaoOAuth2UserService | MemberRepository, SavedPlaceRepository, AvatarRepository, KakaoUnlinkClient | 카카오 로그인, 내 정보, 탈퇴, 내 장소, 프로필 사진 |
| `friend` | FriendController | FriendService | FriendRepository | 친구 요청·수락, 그룹, 즐겨찾기, 모임 초대 |
| `meeting` | MeetingController, ConditionController | MeetingService, ConditionService | MeetingRepository | 모임·참여자 CRUD, 투표·확정, 자연어 조건 |
| `schedule` | ScheduleController | ScheduleService | ScheduleRepository | 날짜 투표, 시간 확정, 참석 여부 |
| `departure` | DepartureController | DepartureService | DepartureRepository | 귀가 마감, 사람별 출발 시각 |
| `recommendation` | PrototypeRecommendationController | PrototypeRecommendationService, RecommendationJobService | RecommendationHistoryRepository | 만남 장소 추천 (비동기 작업) |
| `location` | LocationController | LocationSearchService, NearbyPlaceService, PlacePhotoService | KakaoPlaceSearchClient | 출발지 검색, 주변 가게 |
| `transit` | – | – | SubwayGraph, BusNetwork, KakaoTransitRouteClient | 지하철 그래프, 버스 노선망, 대중교통 경로 |
| `area` | – | – | StationDataRepository | 역·상권 데이터 (메모리 캐시) |
| `purpose` · `ai` | AreaStoryController | PurposeInterpreter, ConditionAgent, AreaStoryWriter | SpringAiPurposeLlm | 생성형 AI 기능 |
| `common` | GlobalExceptionHandler | RateLimiter, KakaoQuota | KakaoHttp | 보안, 예외, 카카오 공통 |

</details>

## 1. 회원 · 친구

### 1-1. 계정과 저장 장소

![UML 클래스 다이어그램 2](diagrams/uml-02.svg)

[원본 크기로 열기](diagrams/uml-02.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-02-links.svg)

![MemberController · MemberService](diagrams/class-02-1.svg)

![SavedPlaceService · KakaoOAuth2UserService · MemberRepository](diagrams/class-02-2.svg)

![SavedPlaceRepository · KakaoUnlinkClient · Member](diagrams/class-02-3.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class MemberController {
        <<RestController>>
        +me() MeView
        +update(UpdateMeRequest) MeView
        +withdraw() void
        +places() List~SavedPlaceView~
        +addPlace(SavedPlaceRequest) SavedPlaceView
        +updatePlace(id, SavedPlaceRequest) SavedPlaceView
        +deletePlace(id) void
        +meetings() List~MyMeetingView~
    }
    class MemberService {
        <<Service>>
        +me(memberId) MeView
        +updateNickname(memberId, nickname) MeView
        +myMeetings(memberId) List~MyMeetingView~
        +withdraw(memberId) void
        +requireLogin(memberId) long
    }
    class SavedPlaceService {
        <<Service>>
        +list(memberId) List~SavedPlaceView~
        +add(memberId, req) SavedPlaceView
        +update(memberId, id, req) SavedPlaceView
        +delete(memberId, id) void
    }
    class KakaoOAuth2UserService {
        <<Service>>
        +loadUser(OAuth2UserRequest) OAuth2User
    }
    class MemberRepository {
        <<Repository>>
        +upsertByKakaoId(kakaoId, nickname) long
        +findById(id) Optional~Member~
        +updateNickname(id, nickname) void
        +myMeetings(memberId) List~MyMeeting~
        +delete(id) void
    }
    class SavedPlaceRepository {
        <<Repository>>
        +list(memberId)
        +find(memberId, id)
        +insertWithinLimit(...)
        +update(...)
        +delete(memberId, id)
    }
    class KakaoUnlinkClient {
        +configured() boolean
        +unlink(kakaoId) void
    }
    class Member {
        <<record>>
        long id
        String nickname
        Instant createdAt
    }
    MemberController --> MemberService
    MemberController --> SavedPlaceService
    MemberService --> MemberRepository
    MemberService --> KakaoUnlinkClient
    SavedPlaceService --> SavedPlaceRepository
    KakaoOAuth2UserService --> MemberRepository
    MemberRepository ..> Member
```

</details>

### 1-2. 프로필 사진과 친구

![UML 클래스 다이어그램 3](diagrams/uml-03.svg)

[원본 크기로 열기](diagrams/uml-03.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-03-links.svg)

![AvatarController · AvatarRepository](diagrams/class-03-1.svg)

![FriendController](diagrams/class-03-2.svg)

![FriendService](diagrams/class-03-3.svg)

![FriendRepository · MeetingService](diagrams/class-03-4.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class AvatarController {
        <<RestController>>
        +info() version
        +mine() byte[]
        +upload(byte[]) void
        +remove() void
        +friend(code) byte[]
        ~sniff(bytes) String
    }
    class AvatarRepository {
        <<Repository>>
        +find(memberId) Optional~Avatar~
        +version(memberId) Optional~Long~
        +save(memberId, contentType, data) void
        +delete(memberId) void
    }
    class FriendController {
        <<RestController>>
        +view() FriendsView
        +request(CodeRequest) RequestResult
        +accept(code) PersonView
        +unfriend(code) void
        +favorite(code, on) void
        +addGroup(GroupRequest) GroupView
        +setGroups(code, groupIds) void
        +invite(shareToken, codes) InviteResult
    }
    class FriendService {
        <<Service>>
        +view(memberId) FriendsView
        +request(memberId, code) RequestResult
        +accept(memberId, code) PersonView
        +unfriend(memberId, code) void
        +addGroup(memberId, name) GroupView
        +renameGroup(memberId, id, name) void
        +deleteGroup(memberId, id) void
        +setGroups(memberId, code, groupIds) void
        +favorite(memberId, code, on) void
        +invite(shareToken, actor, codes) InviteResult
    }
    class FriendRepository {
        <<Repository>>
        +byCode(code)
        +addRequest(from, to)
        +makeFriends(a, b)
        +friends(memberId)
        +groups(memberId)
        +setGroups(...)
        +invite(meetingId, memberIds, by)
    }
    class MeetingService {
        <<Service>>
    }
    AvatarController --> AvatarRepository
    AvatarController --> FriendRepository : 친구 사이 확인
    FriendController --> FriendService
    FriendService --> FriendRepository
    FriendService --> MeetingService : 초대 권한 확인
```

</details>

## 2. 모임 · 일정 · 출발 시각

### 2-1. 모임과 참여자

![UML 클래스 다이어그램 4](diagrams/uml-04.svg)

[원본 크기로 열기](diagrams/uml-04.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-04-links.svg)

![MeetingController](diagrams/class-04-1.svg)

![MeetingService](diagrams/class-04-2.svg)

![MeetingRepository · Meeting](diagrams/class-04-3.svg)

![Participant · LocationRetention · RecommendationJobService](diagrams/class-04-4.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class MeetingController {
        <<RestController>>
        +create(CreateMeetingRequest) CreateMeetingResponse
        +get(shareToken) MeetingView
        +update(shareToken, UpdateMeetingRequest) MeetingView
        +delete(shareToken) void
        +join(shareToken, JoinRequest) JoinResponse
        +addByHost(shareToken, JoinRequest) ParticipantView
        +updateParticipant(id, req) ParticipantView
        +deleteParticipant(id) void
        +vote(shareToken, PickRequest) MeetingView
        +confirm(shareToken, PickRequest) MeetingView
        +recommend(shareToken, method) JobView
        +recommendation(id) JobView
    }
    class MeetingService {
        <<Service>>
        +create(req, clientIp, ownerMemberId) CreateMeetingResponse
        +get(shareToken, Actor) MeetingView
        +update(shareToken, Actor, req) MeetingView
        +delete(shareToken, Actor) void
        +join(shareToken, req, clientIp, Actor) JoinResponse
        +claim(shareToken, participantToken, memberId) ParticipantView
        +updateParticipant(id, Actor, req) ParticipantView
        +deleteParticipant(id, Actor) void
        +recommend(shareToken, Actor, method, excludes) JobView
        +vote(shareToken, Actor, PickRequest) MeetingView
        +confirm(shareToken, Actor, PickRequest) MeetingView
        +requireHost(Meeting, Actor) void
        +requireSelf(participantId, Actor) Participant
    }
    class MeetingRepository {
        <<Repository>>
        +createMeeting(...) long
        +meetingByShareHash(hash) Optional~Meeting~
        +updateMeeting(...)
        +deleteMeeting(id)
        +participants(meetingId) List~Participant~
        +addParticipant(...) long
        +updateParticipant(...)
        +deleteParticipant(id)
        +locations(meetingId)
        +purgeExpiredLocations(now) int
        +upsertVote(...)
        +confirm(...)
    }
    class Meeting {
        <<record>>
        long id
        String title
        String subpurposeCode
        Instant expiresAt
    }
    class Participant {
        <<record>>
        long id
        long meetingId
        String nickname
        int maxTravelMinutes
    }
    class LocationRetention {
        <<Component>>
        +purge() void
        매시간 만료 좌표 삭제
    }
    class RecommendationJobService {
        <<Service>>
    }
    MeetingController --> MeetingService
    MeetingService --> MeetingRepository
    MeetingService --> ScheduleRepository
    MeetingService --> RecommendationJobService : 추천 시작
    MeetingRepository ..> Meeting
    MeetingRepository ..> Participant
    LocationRetention --> MeetingRepository
```

</details>

### 2-2. 참여 조건 해석

![UML 클래스 다이어그램 5](diagrams/uml-05.svg)

[원본 크기로 열기](diagrams/uml-05.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-05-links.svg)

![ConditionController · ConditionService · ConditionAgent](diagrams/class-05-1.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class ConditionController {
        <<RestController>>
        +preview(id, PreviewRequest) Preview
        +apply(id, Patch) ApplyResult
        +dismiss(shareToken, id) void
    }
    class ConditionService {
        <<Service>>
        +preview(participantId, Actor, text, clientIp) Preview
        +apply(participantId, Actor, Patch, clientIp) ApplyResult
    }
    class ConditionAgent {
        <<AI>>
    }
    ConditionController --> ConditionService
    ConditionService --> MeetingService
    ConditionService --> ConditionAgent : AI 해석
    ConditionService --> ScheduleService
    ConditionService --> DepartureService
```

</details>

### 2-3. 가능 시간과 일정 확정

![UML 클래스 다이어그램 6](diagrams/uml-06.svg)

[원본 크기로 열기](diagrams/uml-06.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-06-links.svg)

![ScheduleController · ScheduleService](diagrams/class-06-1.svg)

![ScheduleRepository · ScheduleCalculator](diagrams/class-06-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class ScheduleController {
        <<RestController>>
        +view(shareToken) ScheduleView
        +update(shareToken, req) ApplyResult
        +availability(id, req) ScheduleView
        +confirm(shareToken, req) ApplyResult
        +attendance(id, req) ScheduleView
    }
    class ScheduleService {
        <<Service>>
        +view(shareToken, Actor) ScheduleView
        +update(shareToken, Actor, req, ip) ApplyResult
        +saveAvailability(participantId, Actor, req, ip) ScheduleView
        +confirmTime(shareToken, Actor, req, ip) ApplyResult
        +saveAttendance(participantId, Actor, answer, ip) ScheduleView
    }
    class ScheduleRepository {
        <<Repository>>
        +state(meetingId)
        +save(...)
        +availability(participantId)
        +saveAvailability(...)
        +saveAttendance(...)
    }
    class ScheduleCalculator {
        +compute(...)
        날짜별 가능 인원 계산
    }
    ScheduleController --> ScheduleService
    ScheduleService --> MeetingService
    ScheduleService --> ScheduleRepository
    ScheduleService ..> ScheduleCalculator
```

</details>

### 2-4. 출발 시각 계산

![UML 클래스 다이어그램 7](diagrams/uml-07.svg)

[원본 크기로 열기](diagrams/uml-07.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-07-links.svg)

![DepartureController · DepartureService · DepartureRepository · TravelTimes](diagrams/class-07-1.svg)

![DepartureCalculator](diagrams/class-07-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class DepartureController {
        <<RestController>>
        +homeBy(id, HomeByRequest) HomeByView
        +departures(shareToken) DeparturesView
    }
    class DepartureService {
        <<Service>>
        +saveHomeBy(participantId, Actor, minutes, ip) HomeByView
        +departures(shareToken, Actor, ip) DeparturesView
    }
    class DepartureRepository {
        <<Repository>>
        +homeBys(meetingId)
        +saveHomeBy(...)
        +estimatedMinutes(...)
    }
    class TravelTimes {
        <<Component>>
        +lookup(...)
        사람별 이동시간 조회
    }
    class DepartureCalculator {
        +compute(...)
        늦어도 출발 시각 계산
    }
    DepartureController --> DepartureService
    DepartureService --> MeetingService
    DepartureService --> DepartureRepository
    DepartureService --> TravelTimes
    DepartureService ..> DepartureCalculator
```

</details>

## 3. 추천 · 교통 · 장소

### 3-1. 추천 요청과 진행 상태

| 처리 순서 | 담당 클래스 | 역할 |
|---|---|---|
| 1. 요청 | `MeetingService` | 방장 권한과 일정, 참여자별 출발지를 확인한다. |
| 2. 작업 관리 | `RecommendationJobService` | 비동기 작업을 시작하고 진행 상태를 관리한다. |
| 3. 시간 추정 | `Origins`, `SubwayGraph` | 접근 역을 찾고 탑승·환승 시간을 구한다. |
| 4. 후보 축소 | `PrototypeRecommendationService`, `RecommendationRules` | 상권 점수와 추정 시간을 적용해 경로를 조회할 후보를 고른다. |
| 5. 균형 평가 | `BalancedRanking` | 이동 제한을 통과한 후보의 목적 점수와 개인별 시간을 비교한다. |
| 한도 부족 시 | `GraphRoutes`, `TransitSearch` | 카카오 경로 대신 버스와 지하철 노선으로 예상 시간을 계산한다. |

[추천 엔진 설계서](RecommendationEngine.md)에 단계별 계산과 입력값이 있다.

![UML 클래스 다이어그램 8](diagrams/uml-08.svg)

[원본 크기로 열기](diagrams/uml-08.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-08-links.svg)

![PrototypeRecommendationController · RecommendationJobService · Method](diagrams/class-08-1.svg)

![RecommendationProgress · RecommendationHistoryRepository · PurposeInterpreter](diagrams/class-08-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class PrototypeRecommendationController {
        <<RestController>>
        +stations() List~StationOption~
        +purposes() List~PurposeOption~
        +interpret(InterpretRequest) InterpretView
        +startJob(request, method) JobView
        +job(jobId) JobView
        +recommend(request) RecommendationResult
        +midpoint(request) RecommendationResult
    }
    class RecommendationJobService {
        <<Service>>
        +start(request, Method, MeetingRef) JobView
        +get(jobId) JobView
    }
    class Method {
        <<enumeration>>
        PURPOSE_FIT
        MIDPOINT
    }
    class RecommendationProgress {
        <<interface>>
        +stage(Stage)
        +candidates(list)
        +routes(done, total)
    }
    class RecommendationHistoryRepository {
        <<Repository>>
        +create(id, method, subpurpose, snapshot, createdAt, meeting)
        +markRunning(id, startedAt)
        +updateStage(id, stage)
        +finish(id, status, ..., result, candidates)
        +find(id) Optional~StoredRecommendation~
    }
    class PurposeInterpreter {
        <<Service>>
    }
    PrototypeRecommendationController --> RecommendationJobService
    PrototypeRecommendationController --> PrototypeRecommendationService
    PrototypeRecommendationController --> PurposeInterpreter : 직접 입력 목적
    RecommendationJobService --> PrototypeRecommendationService
    RecommendationJobService --> RecommendationHistoryRepository
    RecommendationJobService ..> Method
    RecommendationJobService ..> RecommendationProgress : 진행 상황 기록
```

</details>

### 3-2. 후보 평가와 순위

![UML 클래스 다이어그램 9](diagrams/uml-09.svg)

[원본 크기로 열기](diagrams/uml-09.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-09-links.svg)

![PrototypeRecommendationService · RecommendationRules · BalancedRanking](diagrams/class-09-1.svg)

![GraphRoutes · TransitSearch · BenefitEvaluator · Subpurpose](diagrams/class-09-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class PrototypeRecommendationService {
        <<Service>>
        +stations() List~StationArea~
        +recommend(request, midpoint, progress) RecommendationResult
        +preflight(request) List~String~
    }
    class RecommendationRules {
        +meetsPurpose(StationArea, Subpurpose) boolean
        +activityScore(StationArea, Subpurpose) double
        +travelScore(minutes) double
        +shortlist(all, limits, size) List
        +fairRank(activity, spreadMinutes) double
        +rank(passed) List
    }
    class BalancedRanking {
        SLOT_MIN_FIT = 50
        SLOT_SCORE_MARGIN = 5
        MIN_TRAVEL_MINUTES = 5
        +select(passed, times, ...) List
        균형 추천 최대 5곳 (V21 balanced_rank)
    }
    class GraphRoutes {
        +route(data, from, to) Route
    }
    class TransitSearch {
        MAX_RIDES = 4
        ~from(data, lat, lng) TransitSearch
        ~to(destination, maxTransfers) Arrival
    }
    class BenefitEvaluator {
        +evaluate(...)
        이곳을 선택하면 이점
    }
    class Subpurpose {
        <<enumeration>>
        SOCIAL_GENERAL
        DINING_MEAL
        DRINKING_GENERAL
        ...
        +weights() List
        +benefits() List
    }
    PrototypeRecommendationService --> StationDataRepository
    PrototypeRecommendationService --> KakaoTransitRouteClient
    PrototypeRecommendationService --> PlaceSearchClient
    PrototypeRecommendationService --> KakaoQuota
    PrototypeRecommendationService ..> RecommendationRules
    PrototypeRecommendationService ..> BalancedRanking
    PrototypeRecommendationService ..> GraphRoutes : 한도 부족 시
    PrototypeRecommendationService ..> TransitSearch : 한도 부족 시
    GraphRoutes ..> TransitSearch
    TransitSearch --> BusNetwork
    PrototypeRecommendationService ..> BenefitEvaluator
    PrototypeRecommendationService ..> Subpurpose
```

</details>

### 3-3. 역과 상권 데이터

![UML 클래스 다이어그램 10](diagrams/uml-10.svg)

[원본 크기로 열기](diagrams/uml-10.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-10-links.svg)

![StationDataRepository · StationData · StationArea](diagrams/class-10-1.svg)

![SubwayGraph · BusNetwork](diagrams/class-10-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class StationDataRepository {
        <<Repository>>
        +get() StationData
        +displayName(raw) String
    }
    class StationData {
        <<record>>
        SubwayGraph graph
        BusNetwork bus
        Map areas
        +area(id) StationArea
        +profile(id) DistrictProfile
    }
    class StationArea {
        <<record>>
        String id
        String name
        double lat
        double lon
        +metric(code)
        +arrivalWalkMinutes()
    }
    class SubwayGraph {
        +version() String
        +reachFrom(originGroupId) Map
    }
    class BusNetwork {
        +stops() List
        +routes() List
        +callsAt(stop) List
        +near(lat, lon, maxMeters, distance) List
    }
    StationDataRepository ..> StationData
    StationData *-- SubwayGraph
    StationData *-- BusNetwork
    StationData *-- StationArea
```

</details>

### 3-4. 카카오 경로와 장소 API

![UML 클래스 다이어그램 11](diagrams/uml-11.svg)

[원본 크기로 열기](diagrams/uml-11.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-11-links.svg)

![TransitRouteClient · KakaoTransitRouteClient · PlaceSearchClient · KakaoPlaceSearchClient](diagrams/class-11-1.svg)

![KakaoHttp · KakaoQuota](diagrams/class-11-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class TransitRouteClient {
        <<interface>>
        +route(fromLat, fromLon, toLat, toLon) RouteResult
    }
    class KakaoTransitRouteClient {
        <<Component>>
        +route(...) RouteResult
        +routes(...) List~RouteResult~
    }
    class PlaceSearchClient {
        <<interface>>
        +search(kind, lat, lon, radius) List~Place~
    }
    class KakaoPlaceSearchClient {
        <<Component>>
        +search(...) List~Place~
        +searchKeyword(query, lat, lon, radius) List~Place~
    }
    class KakaoHttp {
        <<Component>>
        +configured() boolean
        +get(pathAndQuery) Response
    }
    class KakaoQuota {
        <<Component>>
        +tryAcquire(api) boolean
        +markExhausted(api)
        +usage() List~Usage~
    }
    TransitRouteClient <|.. KakaoTransitRouteClient
    PlaceSearchClient <|.. KakaoPlaceSearchClient
    KakaoTransitRouteClient --> KakaoHttp
    KakaoPlaceSearchClient --> KakaoHttp
    KakaoHttp --> KakaoQuota
```

</details>

### 3-5. 위치와 주변 가게 검색

![UML 클래스 다이어그램 12](diagrams/uml-12.svg)

[원본 크기로 열기](diagrams/uml-12.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-12-links.svg)

![LocationController · LocationSearchService · NearbyPlaceService](diagrams/class-12-1.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class LocationController {
        <<RestController>>
        +search(query) List~LocationOption~
        +nearby(areaId, query) NearbyPlaces
        +placePhoto(name) PlacePhoto
    }
    class LocationSearchService {
        <<Service>>
        +search(query) List~LocationOption~
    }
    class NearbyPlaceService {
        <<Service>>
        +search(areaId, ...) NearbyPlaces
    }
    LocationController --> LocationSearchService
    LocationController --> NearbyPlaceService
    LocationSearchService --> StationDataRepository
    NearbyPlaceService --> PlaceSearchClient
```

</details>

## 4. 생성형 AI (Spring AI)

목적 해석과 상권 소개는 현재 화면에서 사용한다. 자연어 조건 처리는 서버 API로만 제공한다. 모두 서버에서만 호출하고, 키가 없거나 실패하면 AI 없이 동작한다.

| 기능 | 클래스 | 입력 → 출력 |
|---|---|---|
| 직접 입력 목적 해석 | PurposeInterpreter → SpringAiPurposeLlm | "보드게임 카페" → 목적 테마·검색어 (사전에 없을 때만 LLM) |
| 자연어 조건 입력 | ConditionService → ConditionAgent (+ Tool) | "강남에서 40분 이내, 환승 1번" → 출발역·이동 조건·가능 시간 |
| 상권 소개글 | AreaStoryController → AreaStoryWriter | 우리 DB 의 상권 문장 → 친구에게 소개하듯 다시 쓴 글 + 태그 |

### 4-1. 모임 목적 해석

![UML 클래스 다이어그램 13](diagrams/uml-13.svg)

[원본 크기로 열기](diagrams/uml-13.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-13-links.svg)

![PurposeInterpreter · CustomPurposeDictionary · PurposeLlm · SpringAiPurposeLlm](diagrams/class-13-1.svg)

![PurposeCatalogTool](diagrams/class-13-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class PurposeInterpreter {
        <<Service>>
        +interpret(text, selected) Interpretation
    }
    class CustomPurposeDictionary {
        <<Component>>
        +match(text) Match
        +themes() List~Theme~
    }
    class PurposeLlm {
        <<interface>>
        +available() boolean
        +classify(text) Optional~Answer~
    }
    class SpringAiPurposeLlm {
        <<Component>>
        +available() boolean
        +classify(text) Optional~Answer~
    }
    class PurposeCatalogTool {
        <<AI Tool>>
        +listPurposes() Catalog
    }
    PurposeInterpreter --> CustomPurposeDictionary : 1차 사전
    PurposeInterpreter --> PurposeLlm : 2차 LLM
    PurposeLlm <|.. SpringAiPurposeLlm
    SpringAiPurposeLlm --> ChatClient
    SpringAiPurposeLlm --> PurposeCatalogTool
    PurposeCatalogTool --> CustomPurposeDictionary
    SpringAiPurposeLlm --> GmsProperties
```

</details>

### 4-2. 조건 분석과 도구 호출

![UML 클래스 다이어그램 14](diagrams/uml-14.svg)

[원본 크기로 열기](diagrams/uml-14.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-14-links.svg)

![ConditionAgent · ConditionTools · ChatClient · ToolRoundCounter](diagrams/class-14-1.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class ConditionAgent {
        <<Component>>
        +available() boolean
        +interpret(text, ConditionTools) Optional~Result~
    }
    class ConditionTools {
        <<AI Tool>>
        +context() String
        +day(date) String
        +searchStations(names) Map
    }
    class ChatClient {
        <<Spring AI>>
        prompt · call · entity
    }
    class ToolRoundCounter {
        <<Component>>
        Tool 왕복 횟수 기록
    }
    ConditionAgent --> ChatClient
    ConditionAgent --> PurposeCatalogTool
    ConditionAgent ..> ConditionTools : 요청마다 생성
    ToolRoundCounter ..> ChatClient : ToolCallingManager 감싸기
```

</details>

### 4-3. 상권 소개와 모델 설정

![UML 클래스 다이어그램 15](diagrams/uml-15.svg)

[원본 크기로 열기](diagrams/uml-15.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-15-links.svg)

![AreaStoryController · AreaStoryWriter · GmsProperties](diagrams/class-15-1.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class AreaStoryController {
        <<RestController>>
        +story(areaId, purpose) AreaStory
    }
    class AreaStoryWriter {
        <<Component>>
        +write(areaId, purposeCode) Optional~AreaStory~
    }
    class GmsProperties {
        <<ConfigurationProperties>>
        apiKey
        baseUrl
        model
        +configured() boolean
    }
    AreaStoryController --> AreaStoryWriter
    AreaStoryWriter --> ChatClient
    AreaStoryWriter --> GmsProperties
```

</details>

## 5. 공통 (보안 · 예외)

### 5-1. 인증과 요청 제한

![UML 클래스 다이어그램 16](diagrams/uml-16.svg)

[원본 크기로 열기](diagrams/uml-16.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-16-links.svg)

![SecurityConfig · CurrentMember · Actor · Tokens](diagrams/class-16-1.svg)

![RateLimiter · KakaoOAuth2UserService](diagrams/class-16-2.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class SecurityConfig {
        <<Configuration>>
        카카오 OAuth2 로그인 · 로그아웃
        CSRF 쿠키 · 로그인 요청 제한 필터
    }
    class CurrentMember {
        +id() Long
        +actor(bearer) Actor
    }
    class Actor {
        <<record>>
        String bearer
        Long memberId
        +isMember() boolean
    }
    class Tokens {
        +newToken() String
        +hash(token) String
        +bearer(authorization) String
    }
    class RateLimiter {
        <<Component>>
        +check(Action, clientIp) void
    }
    class KakaoOAuth2UserService {
        <<Service>>
    }
    SecurityConfig --> RateLimiter
    SecurityConfig ..> KakaoOAuth2UserService
    CurrentMember ..> Actor
    Actor ..> Tokens
```

</details>

### 5-2. 예외와 오류 응답

![UML 클래스 다이어그램 17](diagrams/uml-17.svg)

[원본 크기로 열기](diagrams/uml-17.svg)

<details>
<summary>분할 화면용 · 관계와 세부 정의 보기</summary>

![클래스 간 의존 관계](diagrams/class-17-links.svg)

![GlobalExceptionHandler · BusinessException · ErrorCode · ErrorResponse](diagrams/class-17-1.svg)

</details>

<details>
<summary>Mermaid 원본 보기</summary>

```text
classDiagram
    direction TB
    class GlobalExceptionHandler {
        <<RestControllerAdvice>>
        +handleBusiness(BusinessException) ErrorResponse
        +handleValidation(...) ErrorResponse
        +handleUnexpected(Exception) ErrorResponse
    }
    class BusinessException {
        +errorCode() ErrorCode
    }
    class ErrorCode {
        <<enumeration>>
        +status() HttpStatus
        +defaultMessage() String
    }
    class ErrorResponse {
        <<record>>
        String code
        String message
        int status
    }
    class RuntimeException
    RuntimeException <|-- BusinessException
    BusinessException --> ErrorCode
    GlobalExceptionHandler ..> BusinessException
    GlobalExceptionHandler ..> ErrorResponse
```

</details>

- 권한: 로그인 회원은 세션, 비회원 참여자·방장은 `Authorization: Bearer <토큰>`. 컨트롤러가 `CurrentMember.actor()` 로 둘을 합친 `Actor` 를 만들어 서비스에 넘기고, 서비스가 `requireHost` / `requireSelf` 로 확인한다. 토큰은 SHA-256 해시로만 저장한다 (`Tokens.hash`).
- 예외: 서비스는 `BusinessException(ErrorCode)` 를 던지고, `GlobalExceptionHandler` 가 공통 형식 `ErrorResponse` 로 바꾼다.
