# 배포 (W-9.1)

AWS EC2 한 대에 Docker Compose 로 DB · 백엔드 · 웹(Caddy)을 띄우고, GitLab master 에 병합되면 자동으로 반영한다.

```
사용자 ─https─▶ Caddy(웹, 443) ──/api · /oauth2 · /login/oauth2──▶ Spring Boot(8080) ──▶ PostGIS
                  └─ 그 밖: 화면(dist)              HTTPS 인증서: Let's Encrypt 자동 발급 · 갱신
GitLab master 병합 ─▶ Runner(EC2) ─▶ 테스트 ─▶ scripts/deploy.sh (받기 → 빌드 → 재시작 → 확인)
```

| 파일 | 하는 일 |
| --- | --- |
| `docker-compose.prod.yml` | 운영 컨테이너 3개 (db · backend · web). 개발용 값(개발용 로그인 · Swagger 등)을 운영 값으로 덮어씀 |
| `backend/Dockerfile` | Spring Boot jar 빌드 → JRE 이미지 |
| `frontend/Dockerfile` · `frontend/deploy/Caddyfile` | 화면 빌드 → Caddy 이미지 (HTTPS · 화면 · 백엔드 연결) |
| `scripts/server-setup.sh` | EC2 처음 한 번: Docker · 스왑 · 키 복원 · 도메인 · 첫 배포 (`--runner` / `--auto-pull`) |
| `scripts/deploy.sh` | 배포 한 번: master 받기 → 빌드 → 재시작 → 역 데이터(바뀌었을 때) → https 확인 |
| `.gitlab-ci.yml` | MR · 브랜치는 테스트, master 는 테스트 뒤 배포 |
| `scripts/auto-deploy.sh` · `deploy/*.timer` | Runner 를 못 쓸 때: 2분마다 master 확인 → 바뀌면 배포 |

## 1. AWS 콘솔 (직접)

1. **EC2 → 인스턴스 시작**: Ubuntu Server 24.04 LTS, **t3.medium**(무료 플랜이면 t3.small + 스왑 2GB), 스토리지 **30GB gp3**, 키 페어 새로 만들기(.pem 보관).
   - 리전은 서울(ap-northeast-2)이 좋지만, 무료 플랜 프로젝트는 할당된 리전만 쓸 수 있다 (12-21 실제: 시드니 ap-southeast-2, t3.small).
2. **보안 그룹**: 22(SSH), 80 · 443 모든 곳(0.0.0.0/0, IPv4). 5432 · 8080 은 열지 않는다.
   - 핫스팟에서 "내 IP"를 고르면 IPv6 규칙이 생겨 IPv4 SSH 가 막힌다 — 그 규칙을 지우고 IPv4 로 새로 추가.
3. **Elastic IP** 할당 → 인스턴스에 연결 (껐다 켜도 IP 유지).
4. **Billing → Budgets**: 월 20달러 경고 알림.

## 2. 도메인 · 카카오 (직접)

1. https://www.duckdns.org 에서 주소 만들기 (예: `rendezvous` → `rendezvous.duckdns.org`), current ip 에 Elastic IP 입력.
2. 카카오 개발자 콘솔 → 내 애플리케이션 → 랑데부:
   - 앱 → 플랫폼 → Web 사이트 도메인에 `https://rendezvous.duckdns.org` 추가 (지도 JS 키)
   - 카카오 로그인 → Redirect URI 에 `https://rendezvous.duckdns.org/login/oauth2/code/kakao` 추가
   - 로컬 개발용 `http://localhost:5173` 항목은 그대로 둔다

## 3. 서버 설정 (EC2 에 접속해서)

```bash
ssh -i 키.pem ubuntu@<Elastic IP>
git clone https://lab.ssafy.com/s16/a11/project/finalproject/8team/rendezvous.git
cd rendezvous
bash scripts/server-setup.sh --runner     # Runner 를 못 쓰면 --auto-pull
```

- 팀 암호(secrets.enc) · DuckDNS 주소 · Runner 토큰을 차례로 묻는다. 암호 · 토큰은 직접 입력.
- clone 할 때 GitLab 계정을 물으면 **Deploy Token**(Settings → Repository → Deploy tokens, `read_repository`)을 쓰는 것이 안전하다.
- 끝나면 `https://도메인` 으로 접속된다.

## 4. GitLab Runner (자동 배포)

1. GitLab 프로젝트 → Settings → CI/CD → Runners → **New project runner**, 태그 `rendezvous`, "Run untagged jobs" 끔 → 나온 `glrt-...` 토큰을 `server-setup.sh --runner` 에 붙여 넣는다.
2. master 에 병합하면 테스트 → 배포가 자동으로 돈다 (CI/CD → Pipelines 에서 진행 확인).
3. 손으로 다시 배포: CI/CD → Run pipeline → master, 또는 서버에서 `bash scripts/deploy.sh`.

Runner 메뉴가 없으면(권한 부족) `--auto-pull` 로 설치한다 — 테스트 단계 없이 2분마다 master 를 확인해 반영한다.

## 5. 운영 확인 · 문제 해결

```bash
docker compose -f docker-compose.prod.yml ps            # 세 컨테이너 상태
docker compose -f docker-compose.prod.yml logs -f backend
docker compose -f docker-compose.prod.yml logs web      # HTTPS 인증서 발급 실패 등
```

| 증상 | 확인할 것 |
| --- | --- |
| https 가 안 열림 | DuckDNS IP = Elastic IP 인지, 보안 그룹 80 · 443, `logs web` 의 인증서 오류 |
| 카카오 로그인 후 오류 | 카카오 Redirect URI 가 https 주소와 정확히 같은지 |
| 지도가 안 뜸 | 카카오 Web 사이트 도메인에 https 주소 등록 |
| 추천 · 소개글이 안 나옴 | 서버 `backend/.env` 의 키 (`secrets.enc` 가 최신인지) |

- 운영에서는 개발용 로그인이 꺼진다 (`DEV_LOGIN_ENABLED=false`). 시연용 데모가 필요하면 루트 `.env` 에 `DEV_LOGIN_ENABLED=true` 를 넣고 `bash scripts/deploy.sh --no-pull` — 시연이 끝나면 반드시 지운다.
- 키를 바꾸면 로컬에서 `bash scripts/secrets.sh lock` → 커밋 → 서버에서 `bash scripts/secrets.sh unlock` → `deploy.sh`.
- 비용: t3.medium 이 시간당 약 0.05달러(주 9달러 안팎). 다 쓰면 인스턴스를 **종료**하고 Elastic IP 를 **해제**한다 (붙지 않은 IP 도 요금).
