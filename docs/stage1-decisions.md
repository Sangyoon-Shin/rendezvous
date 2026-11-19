# 1단계(프로젝트 골격) 결정 사항과 명세서 확인 필요 항목

이 문서는 명세서 v2.2(현재 `docs/archive/MeetPoint_spec_v2.2.md`, 최신 기준은 `docs/MeetPoint_spec_v2.5.md`)에 정해져 있지 않거나 명세서와 충돌할 수 있는 부분을 기록한다.
**"결정"은 골격을 실행하기 위해 임시로 정한 것**이며, 팀이 다르게 정하면 바꾼다. **"확인 필요"는 임의로 확정하지 않은 항목**이다.

## 확인 필요 (명세서와의 충돌·모호함)

| ID | 내용 | 현재 처리 |
|---|---|---|
| Q-01 | **단계 명칭 충돌.** 이번 작업 지시의 "1단계"는 *프로젝트 초기 구성*인데, 명세서 21.2의 1단계는 *동작하는 기본 추천(지하철 그래프 + 다익스트라, 외부 API 없음)*이다. | 이번 작업은 명세서 단계와 구분해 **"골격 단계(Stage 0 / Bootstrap)"**로 기록했다. 추천 로직은 구현하지 않았다. 명세서 1단계는 아직 시작 전이다. |
| Q-02 | **Phase 0(기술 검증) 미완료.** 명세서는 Phase 0(교통 API 실제 호출, 상가정보 적재, 지하철 그래프 데이터 확보)을 1단계보다 먼저 두었다. | 골격은 Phase 0 결과와 무관하게 만들 수 있는 부분만 구현했다. 다음 작업 순서는 README의 "다음 단계"에 Phase 0 → 명세서 1단계로 적었다. |
| Q-03 | **라우팅 라이브러리.** 명세서 기술 스택(Vue 3, Vite, Pinia, Axios)에 라우터가 없다. 작업 지시는 프론트엔드 라우팅을 요구한다. | Vue 공식 라우터 `vue-router`를 사용했다(create-vue 공식 템플릿 구성). 다른 방식을 원하면 교체 필요. |
| Q-04 | **성공 응답 형식.** 작업 지시는 "공통 응답 형식"을 요구하지만, 명세서 14장·18장 예시는 성공 응답을 감싸지 않은 DTO로 보여준다(`{ "recommendationId": 123, "status": "PENDING" }`). | 명세서 예시를 따라 **성공 응답은 DTO 그대로**, **오류 응답만 공통 형식 `ErrorResponse`**로 통일했다. 성공 응답도 감싸기로 정하면 명세서 예시를 함께 고쳐야 한다. |
| Q-05 | **Health Check 의 DB 장애 시 HTTP 상태.** 명세서에 규정 없음. | DB DOWN이면 `503`, nodb 모드의 NOT_CONFIGURED는 `200 + status: DEGRADED`로 했다. |

## 결정 (명세서에 규정이 없어 골격 실행을 위해 정한 것)

| ID | 항목 | 결정 | 이유 |
|---|---|---|---|
| D-01 | 백엔드 빌드 도구 | Gradle (Groovy DSL, Wrapper 포함) | 명세서에 빌드 도구 지정 없음. 이 PC에 Maven·Gradle이 설치돼 있지 않아 Wrapper로 실행 가능해야 함 |
| D-02 | Spring Boot 버전 | 4.1.2 (작업일 기준 Spring Initializr 기본 안정 버전) | 명세서는 "Spring Boot"만 지정 |
| D-03 | 프론트엔드 언어 | JavaScript (TypeScript 미사용) | 명세서에 지정 없음. 필요하면 초기에 전환하는 편이 비용이 적음 |
| D-04 | 응답 형식 | Q-04 참고 | — |
| D-05 | DB 마이그레이션 | Flyway (`V1__enable_postgis.sql`만 포함) | 명세서 17.5가 Flyway 스크립트 기준으로 마이그레이션을 설명함. 도메인 테이블은 각 기능 단계에서 추가 |
| D-06 | Hibernate Spatial | **아직 추가하지 않음** | 명세서 17.3에 있으나 공간 엔티티가 생기는 단계(명세서 1·3단계)에서 추가. 지금 넣으면 쓰지 않는 의존성 |
| D-07 | 환경 변수 로딩 | 백엔드: OS 환경 변수 + `backend/.env`(Spring `spring.config.import=optional:file:.env[.properties]`). 프론트: Vite 기본 `.env.local`. Docker Compose: 루트 `.env` | 별도 라이브러리 없이 각 도구의 기본 기능만 사용 |
| D-08 | 실행 프로필 | `local`(PostGIS 연결, 기본값) / `nodb`(DB 없이 실행, Health에 NOT_CONFIGURED 표시) | "미연결 상태를 명확히 구분"하라는 지시. nodb는 DB 오류를 숨기는 모드가 아니라 DB를 연결하지 않음을 명시하는 모드 |
| D-09 | 로그 | 요청마다 `X-Request-Id`, 메서드·경로·상태·소요 시간만 기록. **쿼리 문자열·본문은 기록하지 않음** | 명세서 15.2 "로그에 좌표를 남기지 않는다" |
| D-10 | CORS | `/api/**`에만 적용, 허용 Origin은 `CORS_ALLOWED_ORIGINS` 환경 변수 | 하드코딩 금지 |
| D-11 | PostGIS 이미지 | `postgis/postgis:16-3.4` | 명세서에 버전 지정 없음 |
| D-12 | vite-plugin-vue-devtools | 제거 | create-vue 기본 포함이지만 명세서 스택 밖의 개발 도구 |
| D-13 | Kakao Maps SDK | 키 변수만 준비(`VITE_KAKAO_MAP_APP_KEY`), 화면에 "미연결" 표시 | 키가 없고, 지도는 명세서 4단계 기능 |

## 알려진 문제

| ID | 내용 | 영향 | 조치 |
|---|---|---|---|
| K-01 | `npm audit` high 8건. 모두 `picomatch@4.0.7`(ReDoS, glob 패턴 처리)에서 비롯된 전이 의존성(`vite`, `vue-router`의 빌드 도구 계열) | 빌드·개발 서버에서 신뢰할 수 없는 glob 패턴을 처리할 때의 문제. 브라우저 런타임 코드와는 무관한 것으로 판단 | `npm audit fix`(비파괴)로는 해결 불가. 자동 제안은 vite 6·vue-router 4로의 **다운그레이드**라 적용하지 않음. picomatch 패치 릴리스가 나오면 갱신 |
