# 랑데부 (Rendezvous)

### AI Agent 기반 모임 장소 추천 서비스

**우리 언제, 어디서 만날까?** 링크 하나만 보내면 고민이 끝납니다.
모두가 되는 시간을 찾고, 출발지와 모임 목적에 딱 맞는 장소를 추천해 드립니다.

- **바로 써 보기:** https://rdv-ssafy.duckdns.org (서울, 경기, 인천 대중교통 기준)
- **만든 사람들:** SSAFY 16기 8조 박천익, 신상윤

[기술 설명서](artifact/TechnicalOverview.md) · [데이터 관리](artifact/DataManagement.md) · [추천 엔진](artifact/RecommendationEngine.md) · [성능 검증](artifact/Performance.md) · [발표 자료](artifact/랑데부_08조_발표.pptx)

![랑데부 주요 화면: 초대, 시간 맞추기, 장소 추천, 비교와 투표, 약속 확정](docs/images/flow/highlight.jpg)

## 주요 기능

| 기능 | 소개 |
|---|---|
| **AI Agent** | 목록에 없는 모임도 직접 적으면 AI Agent가 뜻을 이해해 알맞은 추천 기준을 고르고, 추천한 동네도 소개해 줍니다. |
| **간편한 참여** | 친구는 초대 링크만 누르면 로그인 없이 참여할 수 있습니다. 자주 만나는 친구는 그룹으로 한 번에 초대합니다. |
| **시간 맞추기** | 각자 되는 시간을 칠하면, 가장 많이 겹치는 시간을 최대 3개까지 찾아 줍니다. |
| **맞춤 장소 추천** | 실제 대중교통 경로를 비교해, 다 같이 모이기 편하고 모임 목적에도 맞는 곳을 최대 5곳 추천합니다. |
| **한눈에 보는 지도** | 모두의 이동 경로와 역에서 걸어서 5분 안에 있는 가게를 지도에서 바로 볼 수 있습니다. |
| **투표와 출발 안내** | 투표로 장소를 정하고 나면, 늦어도 몇 시에 출발해야 하는지 사람마다 알려 줍니다. |

## 화면 흐름도

보라색 선은 방장, 분홍색 선은 참여자의 화면입니다. 그림을 누르면 크게 볼 수 있습니다.

### 웹

<details>
<summary><b>웹 전체 흐름도 보기</b></summary>
<br>

![랑데부 웹 화면 흐름도: 방장과 참여자가 시작부터 다음 약속까지 거치는 여덟 단계](docs/images/flow/web.png)

</details>

<details>
<summary><b>웹 화면 단계별로 크게 보기</b></summary>
<br>

<details>
<summary><b>1. 시작</b> - 모임을 만들거나, 만날 곳만 바로 찾기</summary>
<br>

![웹 1단계 시작 화면](docs/images/flow/web-1.jpg)

</details>

<details>
<summary><b>2. 모임 만들기</b> - 방장만 카카오로 로그인</summary>
<br>

![웹 2단계 모임 만들기 화면](docs/images/flow/web-2.jpg)

</details>

<details>
<summary><b>3. 참여하기</b> - 방장이 먼저 넣고 링크를 보내면, 친구는 로그인 없이 참여</summary>
<br>

![웹 3단계 참여하기 화면](docs/images/flow/web-3.jpg)

</details>

<details>
<summary><b>4. 시간 정하기</b> - 모두 되는 시간을 찾아 방장이 확정</summary>
<br>

![웹 4단계 시간 정하기 화면](docs/images/flow/web-4.jpg)

</details>

<details>
<summary><b>5. 장소 추천</b> - 다 같이 모이기 편한 곳을 최대 5곳 추천</summary>
<br>

![웹 5단계 장소 추천 화면](docs/images/flow/web-5.jpg)

</details>

<details>
<summary><b>6. 확정</b> - 방장이 표를 보고 정하면 모두에게 알림</summary>
<br>

![웹 6단계 확정 화면](docs/images/flow/web-6.jpg)

</details>

<details>
<summary><b>7. 약속 완성</b> - 랑이가 티켓을 쓰고 도장을 찍은 뒤, 지도와 출발 시각 안내</summary>
<br>

![웹 7단계 약속 완성 화면](docs/images/flow/web-7.jpg)

</details>

<details>
<summary><b>8. 다음 약속</b> - 기록이 쌓여 다음 약속이 쉬워짐</summary>
<br>

![웹 8단계 다음 약속 화면](docs/images/flow/web-8.jpg)

</details>

</details>

### 모바일

<details>
<summary><b>모바일 전체 흐름도 보기</b></summary>
<br>

![랑데부 모바일 화면 흐름도: 방장과 참여자가 시작부터 다음 약속까지 거치는 여덟 단계](docs/images/flow/mobile.png)

</details>

<details>
<summary><b>모바일 화면 단계별로 크게 보기</b></summary>
<br>

<details>
<summary><b>1. 시작</b> - 모임을 만들거나, 만날 곳만 바로 찾기</summary>
<br>

![모바일 1단계 시작 화면](docs/images/flow/mobile-1.jpg)

</details>

<details>
<summary><b>2. 모임 만들기</b> - 방장만 카카오로 로그인</summary>
<br>

![모바일 2단계 모임 만들기 화면](docs/images/flow/mobile-2.jpg)

</details>

<details>
<summary><b>3. 참여하기</b> - 방장이 먼저 넣고 링크를 보내면, 친구는 로그인 없이 참여</summary>
<br>

![모바일 3단계 참여하기 화면](docs/images/flow/mobile-3.jpg)

</details>

<details>
<summary><b>4. 시간 정하기</b> - 모두 되는 시간을 찾아 방장이 확정</summary>
<br>

![모바일 4단계 시간 정하기 화면](docs/images/flow/mobile-4.jpg)

</details>

<details>
<summary><b>5. 장소 추천</b> - 다 같이 모이기 편한 곳을 최대 5곳 추천</summary>
<br>

![모바일 5단계 장소 추천 화면](docs/images/flow/mobile-5.jpg)

</details>

<details>
<summary><b>6. 확정</b> - 방장이 표를 보고 정하면 모두에게 알림</summary>
<br>

![모바일 6단계 확정 화면](docs/images/flow/mobile-6.jpg)

</details>

<details>
<summary><b>7. 약속 완성</b> - 랑이가 티켓을 쓰고 도장을 찍은 뒤, 지도와 출발 시각 안내</summary>
<br>

![모바일 7단계 약속 완성 화면](docs/images/flow/mobile-7.jpg)

</details>

<details>
<summary><b>8. 다음 약속</b> - 기록이 쌓여 다음 약속이 쉬워짐</summary>
<br>

![모바일 8단계 다음 약속 화면](docs/images/flow/mobile-8.jpg)

</details>

</details>

## 시스템 지도

![랑데부 시스템 지도: 로그인부터 출발까지 여섯 단계](docs/images/system-map.png)

## 아키텍처

![랑데부 아키텍처: AWS EC2 위의 Vue 화면, Spring Boot 서버, PostgreSQL과 카카오, OpenAI 연결, 자동 배포 흐름](docs/images/architecture.png)

- **추천:** 지하철 노선으로 후보를 먼저 좁히고, 카카오 실제 경로로 이동 시간을 확인해 순위를 정합니다.
- **배포:** master에 병합하면 테스트를 거쳐 서버에 자동으로 반영됩니다.

더 자세한 내용은 [아키텍처 문서](docs/ARCHITECTURE.md)와 [기술 명세](docs/tech-stack.md)에서 볼 수 있습니다.

## 약속 장소를 고르는 기준

1. **상권 중심을 찾습니다.** 수도권 역 638곳 중 278곳은 업소가 밀집한 지점을 도착점으로 씁니다. 종로3가역에서는 역에서 상권까지 걷는 약 3.9분도 예상 시간에 포함합니다.
2. **경로 조회 대상을 줄입니다.** 자체 지하철 그래프에서 다익스트라 알고리즘으로 이동시간을 추정합니다. 4인 모임은 일반 역 후보 최대 10곳의 경로를 먼저 확인합니다.
3. **개인별 이동 제한을 확인합니다.** 균형 추천의 첫 두 곳은 목적 적합도 50%, 평균 이동시간 25%, 최장·최단 이동시간 차이 25%로 평가합니다.

## 제출 산출물

| 산출물 | 파일 |
|---|---|
| 통합 열람본 | [문서 검색과 도표](artifact/index.html) · [간트차트](artifact/WBS.html) (저장소를 내려받아 브라우저에서 열기) |
| 데이터 관리 | [원본 수집, 적재 검증, 갱신과 삭제](artifact/DataManagement.md) |
| 기술 설명서 | [공간 데이터, 추천 알고리즘, 비동기 처리와 실험 결과](artifact/TechnicalOverview.md) |
| 성능 검증 | [중간점 비교, 카카오 실측과 병렬 조회 실험](artifact/Performance.md) |
| 추천 엔진 | [공간 데이터 처리와 추천 점수 계산 사례](artifact/RecommendationEngine.md) |
| 요구사항 정의서 | [artifact/Requirements.md](artifact/Requirements.md) |
| UseCase Diagram | [artifact/UseCase.md](artifact/UseCase.md) |
| WBS | [artifact/WBS.md](artifact/WBS.md) |
| ERD | [artifact/ERD.md](artifact/ERD.md) · [artifact/schema.sql](artifact/schema.sql) |
| API 설계서 | [artifact/API.md](artifact/API.md) |
| Class Diagram | [artifact/ClassDiagram.md](artifact/ClassDiagram.md) |
| 화면 정의서 | [artifact/Screens.md](artifact/Screens.md) (캡처: `artifact/screens/`) |
| 발표 자료 | [25장 발표 자료와 발표자 노트](artifact/랑데부_08조_발표.pptx) |
| 시연영상 시나리오 | [artifact/시연영상_시나리오.md](artifact/시연영상_시나리오.md) |

## 실행

Docker, JDK 21, Node.js 22.18 이상(23 제외, 24는 24.12 이상), Python 3.9 이상이 필요합니다.

```bash
bash scripts/setup.sh                                                       # 처음 한 번
cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'     # http://localhost:8080
cd frontend && npm run dev                                                  # http://localhost:5173 (새 터미널)
```

키 발급과 환경 변수, 데이터 넣는 방법은 [개발 안내](docs/DEVELOPMENT.md)에, 서버 운영 방법은 [배포 안내](docs/DEPLOY.md)에 정리했습니다.

## 데이터 출처

공공데이터(전국도시철도역사정보, 국토교통부 TAGO, 소상공인시장진흥공단 상가정보)와 © OpenStreetMap contributors([ODbL](https://opendatacommons.org/licenses/odbl/1-0/)). 파일별 출처는 [data/README.md](data/README.md)에 있습니다.
