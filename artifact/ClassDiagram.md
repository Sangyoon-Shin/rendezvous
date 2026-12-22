# 랑데부 Class Diagram

[목차와 검색이 있는 HTML 열람본](index.html#ClassDiagram)

- 대상: 백엔드 `backend/src/main/java/com/example/meetpoint` (Spring Boot, 클래스 112개)
- 핵심 메서드만 표시하고, 토큰 문자열과 `Actor`를 받는 같은 이름의 메서드는 하나로 묶었다.
- 표기: `+` public, `<<interface>>` 인터페이스, `<|..` 구현, `-->` 의존(생성자 주입), `..>` 사용

## 0. 계층 구조

| 계층 | 책임 |
|---|---|
| Controller | 요청을 검증하고 인증 정보를 읽는다. |
| Service | 업무 규칙과 권한을 확인하고 트랜잭션을 관리한다. |
| Repository | JdbcTemplate으로 SQL을 실행하고 결과를 record로 변환한다. 명세서의 Mapper 역할을 맡는다. |

```mermaid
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

| 패키지 | Controller | Service | Repository / Client | 하는 일 |
|---|---|---|---|---|
| `member` | MemberController, AvatarController, DevLoginController | MemberService, SavedPlaceService, KakaoOAuth2UserService | MemberRepository, SavedPlaceRepository, AvatarRepository, KakaoUnlinkClient | 카카오 로그인, 내 정보, 탈퇴, 내 장소, 프로필 사진 |
| `friend` | FriendController | FriendService | FriendRepository | 친구 요청·수락, 그룹, 즐겨찾기, 모임 초대 |
| `meeting` | MeetingController, ConditionController | MeetingService, ConditionService | MeetingRepository | 모임·참여자 CRUD, 투표·확정, 자연어 조건 |
| `schedule` | ScheduleController | ScheduleService | ScheduleRepository | 날짜 투표, 시간 확정, 참석 여부 |
| `departure` | DepartureController | DepartureService | DepartureRepository | 귀가 마감, 사람별 출발 시각 |
| `recommendation` | PrototypeRecommendationController | PrototypeRecommendationService, RecommendationJobService | RecommendationHistoryRepository | 만남 장소 추천 (비동기 작업) |
| `location` | LocationController | LocationSearchService, NearbyPlaceService, PlacePhotoService | KakaoPlaceSearchClient | 출발지 검색, 주변 가게 |
| `transit` | – | – | SubwayGraph, KakaoTransitRouteClient | 지하철 그래프, 대중교통 경로 |
| `area` | – | – | StationDataRepository | 역·상권 데이터 (메모리 캐시) |
| `purpose` · `ai` | AreaStoryController | PurposeInterpreter, ConditionAgent, AreaStoryWriter | SpringAiPurposeLlm | 생성형 AI 기능 |
| `common` | GlobalExceptionHandler | RateLimiter, KakaoQuota | KakaoHttp | 보안, 예외, 카카오 공통 |

## 1. 회원 · 친구

```mermaid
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
    class Member {
        <<record>>
        long id
        String nickname
        Instant createdAt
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

    MemberController --> MemberService
    MemberController --> SavedPlaceService
    MemberService --> MemberRepository
    MemberService --> KakaoUnlinkClient
    SavedPlaceService --> SavedPlaceRepository
    KakaoOAuth2UserService --> MemberRepository
    MemberRepository ..> Member
    AvatarController --> AvatarRepository
    AvatarController --> FriendRepository : 친구 사이 확인
    FriendController --> FriendService
    FriendService --> FriendRepository
    FriendService --> MeetingService : 초대 권한 확인
    class MeetingService {
        <<Service>>
    }
```

## 2. 모임 · 일정 · 출발 시각

```mermaid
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

    MeetingController --> MeetingService
    MeetingService --> MeetingRepository
    MeetingService --> ScheduleRepository
    MeetingService --> RecommendationJobService : 추천 시작
    MeetingRepository ..> Meeting
    MeetingRepository ..> Participant
    LocationRetention --> MeetingRepository
    ConditionController --> ConditionService
    ConditionService --> MeetingService
    ConditionService --> ConditionAgent : AI 해석
    ConditionService --> ScheduleService
    ConditionService --> DepartureService
    ScheduleController --> ScheduleService
    ScheduleService --> MeetingService
    ScheduleService --> ScheduleRepository
    ScheduleService ..> ScheduleCalculator
    DepartureController --> DepartureService
    DepartureService --> MeetingService
    DepartureService --> DepartureRepository
    DepartureService --> TravelTimes
    DepartureService ..> DepartureCalculator
    class RecommendationJobService {
        <<Service>>
    }
    class ConditionAgent {
        <<AI>>
    }
```

## 3. 추천 · 교통 · 장소

```mermaid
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
    class PrototypeRecommendationService {
        <<Service>>
        +stations() List~StationArea~
        +recommend(request, midpoint, progress) RecommendationResult
        +preflight(request) List~String~
    }
    class RecommendationProgress {
        <<interface>>
        +stage(Stage)
        +candidates(list)
        +routes(done, total)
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
    class BenefitEvaluator {
        +evaluate(...)
        이곳을 선택하면 이점
    }
    class RecommendationHistoryRepository {
        <<Repository>>
        +create(id, method, subpurpose, snapshot, createdAt, meeting)
        +markRunning(id, startedAt)
        +updateStage(id, stage)
        +finish(id, status, ..., result, candidates)
        +find(id) Optional~StoredRecommendation~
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
    class StationDataRepository {
        <<Repository>>
        +get() StationData
        +displayName(raw) String
    }
    class StationData {
        <<record>>
        SubwayGraph graph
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

    PrototypeRecommendationController --> RecommendationJobService
    PrototypeRecommendationController --> PrototypeRecommendationService
    PrototypeRecommendationController --> PurposeInterpreter : 직접 입력 목적
    RecommendationJobService --> PrototypeRecommendationService
    RecommendationJobService --> RecommendationHistoryRepository
    RecommendationJobService ..> Method
    RecommendationJobService ..> RecommendationProgress : 진행 상황 기록
    PrototypeRecommendationService --> StationDataRepository
    PrototypeRecommendationService --> KakaoTransitRouteClient
    PrototypeRecommendationService --> PlaceSearchClient
    PrototypeRecommendationService --> KakaoQuota
    PrototypeRecommendationService ..> RecommendationRules
    PrototypeRecommendationService ..> BalancedRanking
    PrototypeRecommendationService ..> BenefitEvaluator
    PrototypeRecommendationService ..> Subpurpose
    StationDataRepository ..> StationData
    StationData *-- SubwayGraph
    StationData *-- StationArea
    TransitRouteClient <|.. KakaoTransitRouteClient
    PlaceSearchClient <|.. KakaoPlaceSearchClient
    KakaoTransitRouteClient --> KakaoHttp
    KakaoPlaceSearchClient --> KakaoHttp
    KakaoHttp --> KakaoQuota
    LocationController --> LocationSearchService
    LocationController --> NearbyPlaceService
    LocationSearchService --> StationDataRepository
    NearbyPlaceService --> PlaceSearchClient
    class PurposeInterpreter {
        <<Service>>
    }
```

## 4. 생성형 AI (Spring AI)

AI 는 세 곳에서 쓴다. 모두 서버에서만 호출하고, 키가 없거나 실패하면 AI 없이 동작한다.

| 기능 | 클래스 | 입력 → 출력 |
|---|---|---|
| 직접 입력 목적 해석 | PurposeInterpreter → SpringAiPurposeLlm | "보드게임 카페" → 목적 테마·검색어 (사전에 없을 때만 LLM) |
| 자연어 조건 입력 | ConditionService → ConditionAgent (+ Tool) | "강남에서 40분 이내, 환승 1번" → 출발역·이동 조건·가능 시간 |
| 상권 소개글 | AreaStoryController → AreaStoryWriter | 우리 DB 의 상권 문장 → 친구에게 소개하듯 다시 쓴 글 + 태그 |

```mermaid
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
    class AreaStoryController {
        <<RestController>>
        +story(areaId, purpose) AreaStory
    }
    class AreaStoryWriter {
        <<Component>>
        +write(areaId, purposeCode) Optional~AreaStory~
    }
    class ChatClient {
        <<Spring AI>>
        prompt · call · entity
    }
    class GmsProperties {
        <<ConfigurationProperties>>
        apiKey
        baseUrl
        model
        +configured() boolean
    }
    class ToolRoundCounter {
        <<Component>>
        Tool 왕복 횟수 기록
    }

    PurposeInterpreter --> CustomPurposeDictionary : 1차 사전
    PurposeInterpreter --> PurposeLlm : 2차 LLM
    PurposeLlm <|.. SpringAiPurposeLlm
    SpringAiPurposeLlm --> ChatClient
    SpringAiPurposeLlm --> PurposeCatalogTool
    PurposeCatalogTool --> CustomPurposeDictionary
    ConditionAgent --> ChatClient
    ConditionAgent --> PurposeCatalogTool
    ConditionAgent ..> ConditionTools : 요청마다 생성
    AreaStoryController --> AreaStoryWriter
    AreaStoryWriter --> ChatClient
    AreaStoryWriter --> GmsProperties
    SpringAiPurposeLlm --> GmsProperties
    ToolRoundCounter ..> ChatClient : ToolCallingManager 감싸기
```

## 5. 공통 (보안 · 예외)

```mermaid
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

    SecurityConfig --> RateLimiter
    SecurityConfig ..> KakaoOAuth2UserService
    CurrentMember ..> Actor
    Actor ..> Tokens
    RuntimeException <|-- BusinessException
    BusinessException --> ErrorCode
    GlobalExceptionHandler ..> BusinessException
    GlobalExceptionHandler ..> ErrorResponse
    class KakaoOAuth2UserService {
        <<Service>>
    }
```

- 권한: 로그인 회원은 세션, 비회원 참여자·방장은 `Authorization: Bearer <토큰>`. 컨트롤러가 `CurrentMember.actor()` 로 둘을 합친 `Actor` 를 만들어 서비스에 넘기고, 서비스가 `requireHost` / `requireSelf` 로 확인한다. 토큰은 SHA-256 해시로만 저장한다 (`Tokens.hash`).
- 예외: 서비스는 `BusinessException(ErrorCode)` 를 던지고, `GlobalExceptionHandler` 가 공통 형식 `ErrorResponse` 로 바꾼다.
