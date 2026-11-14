# RunPod와 PostgreSQL로 두 기기에서 같은 약속 테스트하기

서버는 RunPod **Serverless CPU**에서 실행하고 DB는 **Supabase PostgreSQL**에 둔다. 맥·Tailscale·상시 Pod는 필요 없다. 워커가 0개가 되거나 새 컨테이너로 교체되어도 DB 프로젝트를 유지하면 방과 초대 코드, 의견은 남는다. 테스트하지 않을 때도 DB 서비스의 보관·휴면·백업 정책은 별도다. Supabase 프로젝트를 삭제하면 기록은 보장되지 않는다.

두 앱 → Supabase Edge Function(팀 테스트 접근 확인) → RunPod HTTP API → PostgreSQL. RunPod 계정 키는 Edge Function만 보유한다. 사용자의 방 세션은 별도 헤더로 전달하며, 방 권한과 트랜잭션은 API 서버에서 확인한다. 공개 앱 출시용이 아닌 팀원 전용 디버그 빌드 구성이다.

## 1. 새 PostgreSQL 만들기

1. [Supabase 대시보드](https://supabase.com/dashboard)에서 New project. 예: 이름 `moa-team-test`. DB 비밀번호는 비밀번호 관리자에 저장한다. 과금 조건은 생성 화면에서 확인한다.
2. 프로젝트의 **SQL Editor**에서 [001_init.sql](server/postgres/001_init.sql) 전체를 실행하고, 이어서 [002_worker_grants.sql](server/postgres/002_worker_grants.sql)을 실행한다. 테이블은 전용 `moa` 스키마에 만든다. 이 스키마를 공개 Data API의 exposed schemas에 추가하지 않는다.
3. 생성된 로그인 역할 `moa_worker`에 새 임의 비밀번호를 설정한다. 예: PostgreSQL 클라이언트 `psql`로 프로젝트 관리자 연결 후 `\password moa_worker` (두 번 입력). SQL Editor의 SQL 문과 psql의 역슬래시 명령은 다르다. 사용자별 방 권한 검사는 워커가 담당하며 DB 관리 계정을 워커에 제공할 필요가 없다.
4. 프로젝트 **Connect → Transaction pooler**에서 연결 URI를 확인한다. 호스트·포트·프로젝트 ref는 표시값을 그대로 쓰되, 사용자 이름은 `moa_worker.<project-ref>`, 비밀번호는 이 역할의 것으로 바꾼다. URL 특수문자는 퍼센트 인코딩하고 TLS를 활성화한다(최소 `sslmode=require`). 이 값이 RunPod의 `DATABASE_URL`이다. 앱이나 GitHub에 넣지 않는다. [연결 옵션](https://supabase.com/docs/guides/database/connecting-to-postgres)
5. 이미 사용한 로컬 SQLite 방을 옮기려면 **새 DB에 팀원이 접속하기 전** 아래의 선택 절차를 수행한다. 새 약속방으로 테스트할 때는 생략한다.

## 2. 워커 이미지 준비

저장소의 `main` 브랜치를 사용한다. [Dockerfile](server/Dockerfile)은 서버 코드만 복사하며 로컬 .env·DB·앱·Git 파일은 이미지에 들어가지 않는다.

- GitHub Packages를 사용하는 경우 코드가 있는 커밋에 `moa-worker-`로 시작하는 **새 태그**를 붙여 push하면 [이미지 빌드 워크플로](.github/workflows/runpod-image.yml)가 실행된다. 예: 해당 브랜치에서 `git tag moa-worker-test-1` 후 `git push origin moa-worker-test-1`. 저장소에서 Actions와 패키지 쓰기 권한이 필요하다. 동일한 태그를 재사용하지 않는다. 워크플로 파일이 기본 브랜치에도 있으면 Actions → Run workflow에서 대상 브랜치를 지정해 실행할 수도 있다.
- Actions 실행 요약에 표시된 `ghcr.io/<owner>/<repo>-api:<커밋 전체 해시>`가 배포 이미지다. 패키지가 비공개라면 RunPod에 **읽기 전용** 레지스트리 자격 증명을 구성한다. 저장소나 패키지를 공개로 바꿀 필요는 없다.
- 대안: 로그인한 개인 컨테이너 레지스트리에 직접 `docker buildx build --platform linux/amd64 -t <자기 레지스트리의 이미지:태그> --push server`. 클라우드 연결 키는 build argument로 전달하지 않는다.

## 3. RunPod Serverless 엔드포인트 만들기

[RunPod Console](https://console.runpod.io/)의 **Serverless**로 이동한다. Pods·Queue-based job이 아니라 **Load Balancing HTTP endpoint**를 선택하고 위 Docker 이미지를 지정한다. 이 서버는 일반 GET·POST·PATCH·PUT·DELETE 경로를 쓰며 /run 또는 /runsync용 핸들러가 아니다.

| 항목 | 팀 테스트 설정 |
|---|---|
| Compute | CPU, 작은 구성부터 시작. 2 vCPU가 있으면 충분한 출발점. 현재 리전 재고·가격 확인 |
| Active/min workers | 0 (첫 요청에 기동 시간이 걸림) |
| Max workers | 1부터 시작. 모든 워커가 동일한 PostgreSQL을 사용 |
| HTTP 포트 / PORT / PORT_HEALTH | 모두 8000 |
| Health check path | /ping |
| 시작 명령 | 이미지의 기본 CMD 사용 |
| 워커 저장 디스크 | 방 데이터를 저장하지 않으므로 별도 Network Volume 불필요 |

RunPod 환경변수:
- `DATABASE_URL`: 1단계의 PostgreSQL 연결 URI
- `MOA_ORIGIN_SECRET`: 게이트웨이와 워커 사이에만 쓸 새 난수. 예: 비밀번호 관리자로 ASCII 48자 이상 생성
- `NAVER_SEARCH_CLIENT_ID`와 `NAVER_SEARCH_CLIENT_SECRET`: 기존 검색 API 키. 지도 SDK 공개 키와 다르다.
- `PORT=8000`, `PORT_HEALTH=8000`

예산·컴퓨트 요금을 확인한 뒤 배포한다. 엔드포인트 ID를 기록하고 이 엔드포인트 호출에 사용할 RunPod 키를 준비한다(계정이 지원하는 최소 권한 사용). `/ping`은 DB 스키마 검사를 통과해 워커가 시작된 뒤 200을 반환한다. **맥에서 DB를 실행할 필요는 없다.** [HTTP 워커 공식 안내](https://docs.runpod.io/serverless/load-balancing/build-a-worker) · [워커 설정](https://docs.runpod.io/serverless/endpoints/endpoint-configurations)

## 4. 팀원이 사용할 HTTPS 주소 만들기

[Supabase Edge Function](supabase/functions/moa-api/index.ts)이 앱의 API 요청을 받는다. RunPod 계정 키 대신 팀원에게는 전용 테스트 키만 준다. RunPod에 직접 보내는 앱을 만들거나 계정 API 키를 APK에 넣지 않는다.

1. 프로젝트의 Edge Functions → Secrets에 아래 네 값을 입력한다. `MOA_TEAM_KEY`는 `MOA_ORIGIN_SECRET`과 **다른** ASCII 난수 48자 이상이다.
2. 맥에서 저장소 루트에 있는 상태로 Supabase CLI에 로그인한 뒤 `supabase functions deploy moa-api --project-ref <project-ref> --no-verify-jwt` 실행. CLI가 없다면 Node 20+ 환경에서 `npx supabase login`, `npx supabase functions deploy moa-api --project-ref <project-ref> --no-verify-jwt` 사용 가능. [함수 설정](https://supabase.com/docs/guides/functions/function-configuration) · [시크릿](https://supabase.com/docs/guides/functions/secrets)
3. `verify_jwt=false`는 Supabase Auth JWT를 사용하지 않는 이 함수에만 적용한다. 함수가 팀 키를 먼저 검사하고, 서버가 별도의 익명 사용자 토큰과 방 참여 여부를 검사한다. 팀 키는 디버그 앱에서 추출 가능하므로 팀 외부에 APK를 배포하지 않는다.

| Edge Function secret | 값 |
|---|---|
| MOA_RUNPOD_ENDPOINT_ID | RunPod 엔드포인트 ID (URL 전체가 아님) |
| MOA_RUNPOD_KEY | RunPod 호출용 자격 증명 |
| MOA_ORIGIN_SECRET | RunPod에 넣은 값과 동일 |
| MOA_TEAM_KEY | 팀원 앱용 별도 테스트 키 |

팀 주소는 `https://<project-ref>.supabase.co/functions/v1/moa-api`다. 브라우저에서 키 없이 이 주소의 `/health`를 열면 **403 TEAM_ONLY가 정상**이다. REST 클라이언트에서 `X-Moa-Team-Key` 헤더에 팀 키를 넣고 /health를 요청하면 200과 status=ok가 나와야 한다. 이때 DB·이미지·엔드포인트·키 설정이 잘못됐으면 503 등이 표시된다. 응답을 확인하고 나서 팀원에게 주소를 공유한다.

Windows PowerShell에서는 팀 키를 현재 세션의 `MOA_TEAM_KEY` 환경변수에 준비하고, 팀에서 받은 주소를 넣어 다음 명령을 실행한다. 정상 응답의 `status`는 `ok`다.

```powershell
$teamApiUrl = 'https://<project-ref>.supabase.co/functions/v1/moa-api'
$healthUrl = $teamApiUrl.TrimEnd('/') + '/health'
Invoke-RestMethod -Uri $healthUrl -TimeoutSec 60 -Headers @{ 'X-Moa-Team-Key' = $env:MOA_TEAM_KEY }
```

## 5. 두 휴대폰에서 확인

두 사람 모두 GitHub의 `main`을 받고, 팀에서 전달받은 세 항목을 각자의 `local.properties`에 반영한다. `sdk.dir`은 각자 컴퓨터의 값을 사용한다. Gradle Sync 후 **debug**로 빌드한다. 네이버 검색 키·DB 비밀번호·RunPod 키는 서버 담당자가 관리한다.

```properties
NAVER_MAP_KEY_ID=<팀에서 받은 지도 키 ID>
TEAM_API_URL=https://<project-ref>.supabase.co/functions/v1/moa-api
MOA_TEAM_KEY=<팀에서 받은 테스트 키>
```

프로젝트 루트에서 `git check-ignore -- local.properties moa-team-settings.txt`를 실행하면 두 설정 경로에 Git 제외 규칙이 적용되는지 확인할 수 있다.

- **A:** 닉네임 입력 → 홈에서 약속 만들기 → 이름·날짜·시간 선택 → 방의 5자리 코드를 복사한다.
- **B:** 다른 휴대폰에서 코드로 참여 → A의 코드 입력. 두 화면에서 참여자 2명이 보이는지 확인한다.
- **A/B:** 각각 의견을 보내서 맞은편에 표시되는지 확인한다. 화면이 열려 있을 때 약 3.5초 간격으로 갱신하며, 실패하면 8초 후 재시도한다. 서버 실패를 더미 성공으로 대체하지 않는다.
- 네이버 지도에서 저장한 **개인 보관함은 기기별 로컬**이다. 팀 방에서 후보 추가를 누른 장소만 공유한다. 서로 투표하고 방장이 투표 마감·코스 확정을 시험할 수 있다. 후보 의견은 후보 상세 대화상자에서 열어 조회·작성한다.
- 앱을 종료하고 워커가 0개가 될 때까지 기다린 뒤 두 앱을 다시 열어 같은 방·코드·의견을 확인한다. 프로젝트 DB를 유지하고 앱의 저장공간을 지우지 않는다. 기기별 인증 토큰은 앱 내부에 보관하며 만료(90일)·재설치 후 계정 복구 UI는 없다.
- `TEAM_API_URL`을 지정하지 않으면 기존 프론트 시연 모드(RoomStore)를 유지한다. 이 모드에서 만든 방 코드는 다른 기기에서 쓸 수 없다. 공유 모드 화면은 방·참여·의견·후보·투표·코스 초안/확정을 연결했다. 모든 시연 화면의 세부 편집(예: 코스 드래그/시간 수정·방장 이전)을 서버 UI로 옮긴 것은 아니다.

디버그 앱에 `TEAM_API_URL`이 설정되면 약속방과 장소 검색 모두 그 주소를 사용한다. 로컬 API로 돌아갈 때는 `local.properties`에서 팀 주소를 지우고 `PLACE_SEARCH_BASE_URL`을 확인한 뒤 디버그 앱을 다시 빌드한다.

## 선택: 기존 SQLite 기록 이전

이 과정은 자동 실행되지 않는다. 원본 서버의 쓰기를 중지하고 SQLite 백업 도구로 백업한다. 개인 보관함은 옮길 대상이 아니다. 관리자용 DATABASE_URL을 Git 바깥의 환경에 설정하고, 프로젝트 루트에서 임시 가상환경에 server/requirements-cloud.txt를 설치한 뒤 실행한다.

```sh
python3 server/migrate_sqlite.py /absolute/path/to/moa.sqlite3 --apply
```

비어 있는 PostgreSQL 테이블에만 가져온다. 원본은 읽기 전용으로 열고 기존 방 UUID, 초대 코드, 구성원, 메시지 순번, 아이디·토큰 해시, 중복 요청 기록을 보존한다. 기존 데이터가 있거나 중간 오류가 나면 적용하지 않는다. DB 이전은 익명 기기의 로그인 정보를 복구하는 기능이 아니다. 기존 앱의 서버 주소가 바뀌면 다른 서버로 취급하므로 예전 방이 필요하면 초대 코드로 다시 참여해야 한다. 이미 잃어버린 방장 권한을 닉네임만으로 부여하지 않는다.

## 배포 전 확인 결과와 개발용 재현

- SQLite·네이버 검색·PostgreSQL 검사 총 42개 통과. PostgreSQL에서는 실제 DB 트랜잭션으로 동시 투표·중복 전송·다중 사용자 격리를 검사했다. 현재 소규모 팀 테스트용으로 쓰기 트랜잭션을 DB advisory lock으로 직렬화한다.
- 같은 초대 코드·방·의견을 두 사용자가 공유한 뒤 로컬의 워커 컨테이너를 **새 컨테이너로 교체**해도 두 세션에서 기존 상태 복원 확인.
- 에뮬레이터의 실제 홈 화면에서 방 생성·코드 참여, 다른 사용자와 의견 왕복 확인. Android 통합 검사 2개 통과(생략 0개), 디버그 빌드·Lint 통과.
- 임시 SQLite → 빈 PostgreSQL 이전 후 세션·방·의견·메시지 순번 보존, 기존 DB에 다시 가져오기 거부 확인.
- 검증에는 로컬 PostgreSQL 16, 워커 이미지, 실제 게이트웨이 요청 처리 코드를 사용했다. Supabase 호스팅·RunPod 제어면·실제 결제·원격 휴대폰 두 대는 클라우드 배포 후 확인할 부분이다.

재현하려면 Docker Compose로 `docker compose -p moa-runpod-check -f server/compose.test.yml up --build -d` 실행. DB는 테스트 컨테이너에만 접속되며 워커 포트는 호스트 127.0.0.1에만 노출한다. 이어서 별도 터미널에서 `node server/checks/local-gateway.mjs`, 프로젝트 루트에서 `python3 server/checks/restart_smoke.py`를 실행한다. 테스트용 Compose 자격 증명을 실제 환경에 사용하지 않는다. 테스트 종료 시 로컬 게이트웨이를 종료하고 `docker compose -p moa-runpod-check -f server/compose.test.yml down -v`로 **테스트 전용 DB만** 정리한다.
