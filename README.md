# 랑데부 (Rendezvous)

**우리 어디서 만날까?** 각자의 출발지와 이동 조건, 모임 목적을 함께 따져 모두에게 공평한 시간과 장소를 추천합니다.
링크 하나로 참여하고, 투표하고, 확정까지 끝냅니다.

- **서비스:** https://rdv-ssafy.duckdns.org (서울 · 경기 · 인천, 대중교통 기준)
- **팀:** SSAFY 16기 8조 · 박천익 · 신상윤

## 주요 기능

| 기능 | 소개 |
|---|---|
| **간편한 참여** | 방장은 카카오로 로그인하고, 친구는 초대 링크로 로그인 없이도 참여합니다. 자주 만나는 친구는 그룹으로 묶어 초대합니다. |
| **시간 맞추기** | 각자 가능한 시간을 칠하면 많이 겹치는 후보 시간 최대 3개를 보여 주고, 방장이 확정합니다. |
| **공평한 장소 추천** | 모두의 이동 조건을 지키는 곳 중에서 모임 목적, 평균 이동시간, 사람 사이 시간 차이를 함께 따져 최대 5곳을 고릅니다. |
| **한눈에 보는 지도** | 사람별 경로와 추천 장소를 보여 주고, 역에서 걸어서 5분 안의 가게를 묶어 보여 줍니다. |
| **AI 도움** | 직접 쓴 모임 목적을 해석해 알맞은 기준으로 추천하고, 추천한 상권의 소개글을 씁니다. |
| **투표와 출발 안내** | 마음에 드는 곳에 투표하고 방장이 확정하면, 사람마다 늦어도 몇 시에 출발할지 알려 줍니다. |

출발지는 다른 사람에게 "○○역 근처"로만 보이고, 카카오에서 받은 경로와 장소 결과는 저장하지 않습니다.

## 시스템 지도

이용 순서대로 기능이 어떻게 이어지고, 각 단계가 무엇을 쓰는지 보여 줍니다.

![랑데부 시스템 지도: 로그인부터 출발까지 여섯 단계](docs/images/system-map.png)

## 아키텍처

![랑데부 아키텍처: AWS EC2 위의 Vue 화면, Spring Boot 서버, PostgreSQL과 카카오, OpenAI 연결, 자동 배포 흐름](docs/images/architecture.png)

- **추천:** 지하철 그래프로 후보를 좁힌 뒤, 카카오 실제 경로로 확인하고 순위를 정합니다.
- **배포:** master에 병합하면 GitLab Runner가 테스트하고 서버에 자동으로 반영합니다.

자세한 구조와 설계 이유는 [아키텍처 문서](docs/ARCHITECTURE.md)와 [기술 명세](docs/tech-stack.md)에 있습니다.

## 제출 산출물

| 산출물 | 파일 |
|---|---|
| 통합 열람본 | [문서 검색과 도표](artifact/index.html) · [간트차트](artifact/WBS.html) (저장소를 내려받아 브라우저에서 열기) |
| 요구사항 정의서 | [artifact/Requirements.md](artifact/Requirements.md) |
| UseCase Diagram | [artifact/UseCase.md](artifact/UseCase.md) |
| WBS | [artifact/WBS.md](artifact/WBS.md) |
| ERD | [artifact/ERD.md](artifact/ERD.md) · [artifact/schema.sql](artifact/schema.sql) |
| API 설계서 | [artifact/API.md](artifact/API.md) |
| Class Diagram | [artifact/ClassDiagram.md](artifact/ClassDiagram.md) |
| 화면 정의서 | [artifact/Screens.md](artifact/Screens.md) (캡처: `artifact/screens/`) |
| 발표 자료 | `artifact/랑데부_08조_발표.pptx` |
| 시연영상 시나리오 | [artifact/시연영상_시나리오.md](artifact/시연영상_시나리오.md) |

## 실행

Docker, JDK 21, Node.js 22.18 이상(23 제외, 24는 24.12 이상), Python 3.9 이상이 필요합니다.

```bash
bash scripts/setup.sh                                                       # 처음 한 번
cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'     # http://localhost:8080
cd frontend && npm run dev                                                  # http://localhost:5173 (새 터미널)
```

키 발급, 환경 변수, 데이터 적재는 [개발 안내](docs/DEVELOPMENT.md), 서버 운영은 [배포 안내](docs/DEPLOY.md)를 봅니다.

## 데이터 출처

공공데이터(전국도시철도역사정보, 국토교통부 TAGO, 소상공인시장진흥공단 상가정보)와 © OpenStreetMap contributors([ODbL](https://opendatacommons.org/licenses/odbl/1-0/)). 파일별 출처는 [data/README.md](data/README.md)에 있습니다.
