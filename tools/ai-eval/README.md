# AI 평가 세트 (W-6 목적 해석 · W-7 "더 하고 싶은 말")

프롬프트 · 모델 · Tool 구성을 바꿀 때 **정답률 · 응답 시간 · 모델 호출 수 · 중복 Tool 호출**을 같은 사례로 비교한다.
실제 GMS 를 부르므로 크레딧이 든다. 자동 테스트(`./gradlew test`)에는 넣지 않고 사람이 돌린다.

| 파일 | 내용 |
| --- | --- |
| `cases_conditions.json` | W-7 32사례 (이동시간 · 환승 · 도보 · 선호 · 여러 조건 · 제외 역 · 목적 · 관계없는 말 · 끼워 넣기 · 되돌리기) |
| `cases_purpose.json` | W-6 37사례 (사전에 없는 말, 기분만 적은 말, 확인용 문장) |
| `run_eval.py` | 실행 · 채점 · 요약 (`<label>.json`, `<label>.md`) |

## 돌리는 법

1. 백엔드를 평가용 설정으로 띄운다 (AI 요청 제한 · 하루 상한만 늘림, 로그를 파일로):

   ```bash
   cd backend
   DEV_LOGIN_ENABLED=true GMS_CONDITIONS_DAILY_CAP=2000 GMS_DAILY_CAP=2000 ./gradlew bootRun \
     --args='--spring.profiles.active=local --app.rate-limit.nl-conditions-per-hour=5000 --app.rate-limit.interpret-purpose-per-hour=5000' \
     > /tmp/backend-eval.log 2>&1
   ```

2. 다른 터미널에서:

   ```bash
   python3 tools/ai-eval/run_eval.py --label <이름> --runs 2 --log /tmp/backend-eval.log --out <결과 폴더>
   ```

   - `--suite conditions|purpose` 로 한쪽만, `--only T01 S02` 로 사례만.
   - 사례 × 반복마다 한 줄씩 찍고, 끝에 요약을 낸다.

## 재는 것

- **정답률**: W-7 은 미리보기 `patch` 의 칸(기대에 없는 칸은 비어 있어야 함) · 방장 제안 집합 · 반영 못한 말 유무, W-6 은 목적 코드.
- **응답 시간**: 클라이언트에서 잰 요청 전체 시간 (AI 를 쓴 실행만).
- **모델 호출 수**: 서버 로그 `ai run … calls=` — Tool 왕복 수 + 1. GMS 는 호출 단위로 크레딧이 들어 비용과 같다.
- **중복 Tool 호출**: 서버 로그 `dup=` — 한 문장 안에서 같은 Tool 을 같은 값으로 다시 부른 수.

LLM 답은 매번 조금씩 달라 `--runs 2` 이상으로 돌린다. 입력 원문은 서버 로그에 남지 않는다 (평가 문장은 이 폴더의 사례 파일에만 있음).
