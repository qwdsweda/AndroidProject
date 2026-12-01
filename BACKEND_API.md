# 약속방 백엔드 실행과 프론트 연결

**공유 테스트 모드는 [RUNPOD_TEAM.md](RUNPOD_TEAM.md) 참고.** 아래는 2026-11-05 로컬 시연 모드 기준이다. 클라우드 디버그 모드에서는 홈의 방 생성·코드 참여·의견 화면이 API에 연결된다.

2026-11-05 기준. 기존 Python 네이버 검색 중계에 SQLite 기반 약속방 API를 추가했다. 별도 로그인 화면 없이 설치별 익명 UID와 토큰을 발급한다. 개인 보관함·원본 이미지·개인 메모는 기기에 남는다. 인스타 수집·OCR·방문 자동 보관은 이번 범위에 포함하지 않는다.

## 실행

Python 3.10 이상에서 추가 패키지 없이 실행한다.

```sh
python3 server/api.py
```

기존 `server/.env`의 검색 키와 `PLACE_SEARCH_PORT`를 그대로 사용한다. `server/place_search.py`가 같은 포트에서 실행 중이면 먼저 종료한다. 기본 주소는 `http://127.0.0.1:8765`, DB는 `server/data/moa.sqlite3`이다. `MOA_DB_PATH`로 DB 위치를 바꿀 수 있다. 프로세스를 종료하고 다시 실행해도 방·참여자·투표·의견·코스가 유지된다. DB와 세션·요청 기록은 Git에서 제외한다. DB 스키마 버전은 `PRAGMA user_version=1`이다.

- 에뮬레이터: `local.properties`의 `PLACE_SEARCH_BASE_URL=http://10.0.2.2:8765`.
- USB 기기: 각 기기에 `adb -s <기기번호> reverse tcp:8765 tcp:8765`, 앱 URL은 `http://127.0.0.1:8765`로 설정 후 빌드.
- 여러 기기는 **같은 DB를 사용하는 같은 서버**에 연결해야 한다. 각 팀원이 따로 서버를 실행하면 서로 다른 방 목록이다.
- `api.py`는 `/health`, `/v1/places/search`도 제공한다. 기존 지도 화면과 검색 응답 형식은 유지한다.
- 로컬 개발 서버다. 인터넷 배포는 하지 않았다. 배포 단계에는 HTTPS 진입점, 운영용 HTTP 서버, 사용자별 호출 제한, 백업·복원 및 익명 계정 복구 정책이 필요하다. 현재는 루프백만 수신한다.

## 인증과 공통 규칙

요청·응답은 UTF-8 JSON이다. 정상 응답은 200, 오류는 `{"error":{"code":"VERSION_CONFLICT","message":"..."}}` 형태다. 기존 장소 검색 오류는 기존 문자열 형식을 유지한다.

`POST /v1/sessions`에 `{"nickname":"용기"}`를 보내면 `{id,nickname,token,expiresAt}`을 받는다. 같은 닉네임도 허용하지만 UID는 서로 다르다. 앱 내부 저장소에 저장하고 이후 `Authorization: Bearer <token>` 헤더로 전달한다. DB에는 토큰 해시만 저장한다. 액세스 토큰의 유효기간은 90일이다. 미리 등록한 기기에서는 아래 세션 갱신 API로 같은 UID를 복구할 수 있다. 인증 오류에서 자동으로 새 사용자를 만들지 않는다.

세션 발급·갱신(POST) 외 **모든 변경 요청**에는 `Idempotency-Key` 헤더가 필요하다. UUID 등 영문·숫자·하이픈·밑줄 16~80자로 생성한다. 네트워크 타임아웃 후 같은 요청을 재시도할 때 같은 키와 같은 본문을 재사용한다. 이미 처리된 요청은 저장된 결과를 반환하며 중복 방·의견을 만들지 않는다. 같은 키를 다른 본문에 사용하면 409다. 세션 발급 응답 유실 시 재발급하면 별도 UID가 생길 수 있다.

요청 본문 최대 64KiB. 닉네임 20자, 방 이름 80자, 의견 4,000자, 참여자 50명/방, 후보 100개/방, 참여 방 100개/사용자. 앞뒤 공백 제거·공백 전용 입력 거부. 서버는 본문·검색어·토큰을 로그에 출력하지 않는다.

## 프론트 연결 계약

- **방 갱신**. 로컬에 해당 방 전체가 있을 때 마지막으로 적용한 버전을 `GET /v1/rooms/{room}?since=12`로 보낸다. 같으면 HTTP 200과 `{"id":"…","version":12,"unchanged":true}`만 받는다. 기존 화면과 캐시를 유지하고 다음 조회 간격을 늘린다. 버전이 다르거나 전체 캐시가 없어서 `since`를 생략하면 전체 방을 받는다. 전체 응답에서 `revote`는 항상 객체이고 재투표가 없으면 `{}`다. 404로 참여 권한이 사라진 방을 캐시에서 지운다. 팀 키 오류인 403 `TEAM_ONLY`는 앱 전체 연결 설정을 확인한다.
- **기기 등록**. 신규·기존 사용자 모두 유효한 액세스 토큰으로 한 번 등록한다. 앱에서 보안 난수 32바이트를 URL-safe Base64(패딩·줄바꿈 없음)로 인코딩하고 앞에 `rf_`를 붙인다. 서버 주소·UID별로 이 값을 기기 내부에 먼저 저장한다. `PUT /v1/session`에 기존 액세스 토큰으로 인증하고, `Idempotency-Key`와 본문 `{"refreshToken":"rf_…"}`를 보낸다. 응답의 `refreshExpiresAt`은 등록 후 365일 시점이다. 전송 재시도에는 같은 값과 요청 키를 쓴다.
- **401 처리**. API가 401이면 기기별로 갱신 요청 하나만 실행한다. `POST /v1/session`의 `Authorization: Bearer <refreshToken>`으로 같은 UID의 `{id,nickname,token,expiresAt}`을 받는다. 팀 서버는 기존 `X-Moa-Team-Key`도 요구한다. UID를 확인하고 새 액세스 토큰을 저장한 뒤 원래 요청을 같은 본문과 같은 요청 키로 한 번 재시도한다. 갱신도 401이면 자동 재시도를 멈추고 재연결 안내를 표시한다. 이미 만료된 미등록 사용자는 닉네임만으로 복구할 수 없다. `DELETE /v1/session`은 두 자격 증명을 함께 폐기한다.
- **방 의견**. 일반 의견은 `type:"user"`, 새 후보 추가 안내는 `type:"system"`이다. 안내도 `seq,text,createdAt`을 가지며 방 전체와 의견 페이지에 같은 순서로 나온다. 안내 행은 가운데 표시하고 삭제 버튼을 숨긴다. 후보 의견 개수에는 합산하지 않는다. 배포 중 구버전 응답에서 `type`이 빠지면 일반 의견으로 표시한다.
- **링크와 사진**. `POST /v1/places/identify`에서 `needs_input`이면 공유 글·캡처 OCR·직접 입력을 계속 사용할 수 있다. 워커의 `place_preview` 로그에는 서비스, 실패 이유와 상위 HTTP 상태만 남긴다. `previewImage`는 공유 게시물의 미리보기다. 장소를 대표하는 사진으로 검증된 데이터는 아니다.

## API 목록

`{room}`과 `{candidate}`는 서버에서 받은 UUID다. URL에 닉네임이나 개인 보관함의 로컬 ID를 대신 사용하지 않는다.

| 메서드·경로 | 본문 / 결과 |
|---|---|
| POST `/v1/sessions` | `nickname` → UID·토큰 발급, 인증 불필요 |
| GET `/v1/me` | 현재 `id,nickname,expiresAt` |
| PATCH `/v1/me` | `nickname` → 현재 이름 변경; 과거 의견 작성자 표시 이름은 유지 |
| PUT `/v1/session` | 현재 액세스 토큰으로 기기 복구 수단 등록 |
| POST `/v1/session` | 등록한 기기 복구 토큰으로 같은 UID의 액세스 토큰 발급 |
| DELETE `/v1/session` | 액세스·복구 토큰 폐기 |
| GET `/v1/rooms` | 참여 중인 방 요약 `items` (최신 생성 순) |
| POST `/v1/rooms` | `name,appointmentAtMillis` → 방 생성, 생성자를 방장·참여자로 등록 |
| POST `/v1/rooms/join` | `code` → 실제 초대 코드로 참여, 중복 참여 방지 |
| GET `/v1/rooms/{room}` | 방 전체 상태·참여자·후보·최신 방 의견 100개·코스 |
| POST `/v1/rooms/{room}/candidates` | 아래 장소 필드 → 후보 추가, 이름+주소 중복 방지 |
| DELETE `/v1/rooms/{room}/candidates/{candidate}` | `version` → 추가자 또는 방장만 삭제; 표·후보 의견·코스 참조 함께 정리 |
| PUT `/v1/rooms/{room}/candidates/{candidate}/vote` | `selected`(boolean), `round` → 내 표 설정/해제 |
| GET `/v1/rooms/{room}/messages?after=0` | 방 의견 100개씩 `items,nextAfter,hasMore` |
| POST `/v1/rooms/{room}/messages` | `text` → 방 의견 전송 |
| GET `/v1/rooms/{room}/candidates/{candidate}/comments?after=0` | 후보 의견 페이지 |
| POST `/v1/rooms/{room}/candidates/{candidate}/comments` | `text` → 후보 의견 전송 (방 의견과 분리) |
| POST `/v1/rooms/{room}/draft` | `version` → 방장이 업종별 1위로 코스 생성 또는 재투표 시작·마감 |
| PUT `/v1/rooms/{room}/course` | `version,stops:[{candidateId,time}]` → 방장만 순서·시간 변경; 확정 해제 |
| POST `/v1/rooms/{room}/confirm` | `version` → 방장만 비어 있지 않은 코스 확정 |
| PUT `/v1/rooms/{room}/owner` | `version,userId` → 방장이 기존 참여자에게 권한 이전 |

후보의 허용 필드: `name,address,category,region,source,providerCategory,latitude,longitude`. 이름·주소·업종은 필수다. 좌표는 함께 보내거나 둘 다 생략한다. 다른 지점은 주소가 다르면 별개 후보다. `sourceNote`, 개인 관심·방문 여부, 로컬 원본 파일 등 추가 필드는 공유하지 않는다. `category`는 식당·카페·전시·야외·쇼핑·기타로 정규화하며 네이버 원본 분류는 `providerCategory`에 보관한다.

방 요약은 `id,code,name,appointmentAtMillis,ownerId,status,version,updatedAt,memberCount,candidateCount,courseCount`를 포함한다. 전체 상태의 참여자는 `members:[{id,nickname}]`, 후보에는 `id,addedById,addedBy,voters:[uid],revoters:[uid],commentCount`가 추가된다. 후보 의견은 별도 comments API로 읽는다. 방·후보 의견 항목은 `seq,type,authorId,author,text,createdAt`이며 `authorId == 내 UID`로 본인 말풍선을 구분한다. 일시는 Unix 밀리초, 코스 시간은 `HH:mm` 또는 빈 문자열이다. 날짜·시간 표시 변환은 Android에서 한다.

## 투표와 코스 규칙

첫 투표는 후보별 한 사용자 한 표다. 같은 업종 1위가 동점이면 코스 초안을 만들지 않고 해당 후보들로 재투표한다. 재투표는 업종별 한 후보를 선택할 수 있고, 기타 업종에서는 여러 후보를 선택할 수 있다. 최초 표는 유지한다. 다시 동점이면 해당 후보들로 새 라운드를 열고 재투표 표를 비운다. `round`가 오래된 투표 요청은 409로 거부한다.

코스 초안 순서는 식당 → 전시·야외·쇼핑·기타 → 카페다. 실제 방문 시간을 임의로 확정하지 않아 초안 시간은 비워 둔다. 기존 코스가 있으면 `PUT /course`로 비운 뒤 다시 초안을 만든다. 재투표 중 후보 추가·삭제와 수동 코스 편집은 409로 막아 투표 대상을 고정한다. 프론트의 메모리 시연에서는 허용되던 동작이므로 API 오류에 맞춰 안내해야 한다.

코스 변경·확정·후보 삭제·방장 이전에는 마지막으로 읽은 `version`을 보낸다. 다른 기기에서 변경했다면 서버가 409 `VERSION_CONFLICT`를 반환한다. 새 상태를 받아 사용자에게 보여준 뒤 다시 편집하게 한다. SQLite 트랜잭션 안에서 검증·저장·중복 요청 기록을 함께 처리한다.

## Android 연결 위치

`data/RoomApi.java`는 실제 HTTP 클라이언트다. 연결·요청은 작업 스레드에서 실행하고 콜백은 UI 스레드로 전달한다. 토큰과 UID는 서버 주소와 함께 앱 내부 SharedPreferences에 저장한다. `close()` 이후에는 화면 콜백을 호출하지 않는다. 변경 요청의 키는 `RoomApi.newRequestId()`로 생성하고 재시도 동안 보관한다.

```java
RoomApi api = new RoomApi(this);
api.connect(new UserPrefs(this).getNickname(), callback);
api.request("GET", "/v1/rooms", null, null, callback);
// 후보 공유 전용 본문: 개인 메모와 방문 이력은 제외
JSONObject body = RoomApi.candidateBody(place);
api.request("POST", "/v1/rooms/" + roomId + "/candidates",
        body, RoomApi.newRequestId(), callback);
```

**기존 1차 화면은 현재 `RoomStore`의 메모리 데이터를 사용한다. 이번 작업은 백엔드와 공용 클라이언트를 완료한 것이며, 화면 전체의 실제 서버 전환을 완료한 것은 아니다.** 요구서의 역할 분담에 따라 프론트 담당자가 연결할 위치는 다음과 같다.

| 프론트 연결 위치 | 변경 방법 |
|---|---|
| 초기 화면·닉네임 수정 | 최초 `connect` 후 UID 보관, 이름 수정은 PATCH `/me` 성공 후 표시 갱신 |
| MainActivity·RoomCreationDialog | 방 목록·생성·참여 응답의 서버 UUID로 진입 |
| RoomActivity·CandidateActivity | 후보·투표·의견 요청 후 서버 상태로 갱신; 전송 성공 전 입력 지우지 않기 |
| 의견 탭·참여자 표시 | UID로 본인 판단. 닉네임이 같은 참여자도 다른 사람 |
| 코스 편집·삭제 | `version`과 권한 확인, 409에서 다시 조회; 서버 응답 후 성공 표시 |
| 보관함 → 후보 / 후보 → 보관함 | 전자는 `candidateBody`; 후자는 로컬 저장. 개인 메모는 업로드하지 않음 |

동기화는 HTTP 조회 방식이다. 화면이 보이는 동안 마지막 방 버전으로 조회한다. 프론트의 3.5 → 7 → 15 → 30초 간격은 같은 버전일 때 적용하고, 새 전체 응답을 받으면 기본 간격으로 돌아간다. 화면 종료 시 중단하고 통신 오류 시 간격을 늘린다. 방 의견의 과거 전체 기록은 `after=0`부터 `hasMore`가 false일 때까지 읽는다. 이후 `nextAfter`를 보관해 새 의견만 읽는다. WebSocket·푸시 알림·백그라운드 동기화는 구현하지 않았다.

주요 오류: 400 입력 오류, 401 인증 만료·누락, 403 권한 없음, 404 접근할 수 없는 방/후보/코드, 409 중복 키·버전 충돌·재투표 상태, 413 본문 크기 초과, 415 JSON 아님, 429 호출 제한, 503 저장소 사용 불가. 401에서 로컬 보관함을 지우거나 새 UID를 조용히 발급하지 않는다.

## 검증

```sh
python3 -m unittest discover -s server -v
```

실제 HTTP 요청, DB 재시작, 동일 닉네임 분리, 비참여자 접근, 중복 요청·동시 전송, 동시 투표, 개인 메모 제외, 지점 구분, 의견 페이지, 권한 이전, 업종별 재투표, 코스 버전 충돌을 검증한다. 테스트 DB는 임시 폴더에 생성되며 실제 DB는 사용하지 않는다.

Android 통합 테스트는 임시 API를 포트 8766에서 실행한 뒤 아래처럼 실행한다. 서버가 없으면 일반 기기 테스트에서 이 테스트만 건너뛴다.

```sh
# 새 터미널에서, 프로젝트 루트
python3 server/run_test_api.py
# Android Studio의 JDK 환경에서
sh gradlew :app:connectedDebugAndroidTest -PverificationInstall \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.androidproject.data.RoomApiTest \
  -Pandroid.testInstrumentationRunnerArguments.roomApiBaseUrl=http://10.0.2.2:8766
```

두 독립 Android 클라이언트의 가입→방 생성→코드 참여→후보→투표→의견→재연결 흐름을 검사한다. 물리 기기 두 대나 실제 앱 화면 전체를 연결한 검증과는 구분한다.
