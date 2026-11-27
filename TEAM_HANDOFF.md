# 프론트 2차 인수인계

`codex/team-feature-handoff`에서 Android Studio의 **app / debug**를 실행한다. 화면을 바꿀 때 아래 진입점과 서버 응답 처리 흐름을 유지하면 두 기기에서도 같은 약속방을 사용할 수 있다.

| 앱에서 해볼 일 | 화면과 코드 |
|---|---|
| 인스타 공유 메뉴에서 앱 선택 → **공유 자료에서 장소 찾기** → 상호·주소 확인 → 한 곳 저장 | `ShareReceiveActivity`, `SourceAnalysis`. 이미지 한 장, 링크, 붙여넣은 글을 받는다. 실패한 원본은 메뉴의 **확인이 필요한 자료**에서 다시 연다. |
| 보관함 장소 상세 → **약속방에 후보로 추가** | `PlaceDetailActivity`. 참여 중인 방을 고른다. 같은 상호·주소를 다시 넣어도 후보는 하나다. |
| 공유 약속방 → **약속 관리** | `RoomManageActivity`. 후보를 내 보관함에 저장하고 내 글을 삭제한다. 방장은 일정 변경·취소·권한 위임과 코스 순서·시간·장소 편집을 할 수 있다. 일반 참여자는 방을 나갈 수 있다. |
| 확정 약속 다음 날 홈 열기 → 방문한 장소 선택 | `TeamLobby`, `VisitFlow`, `VisitChoices`. 한국 날짜 기준이며 날짜가 바뀌거나 취소되면 새 상태를 따른다. **앞으로도 같은 선택 적용**으로 자동 보관·건너뛰기를 선택할 수 있다. |
| 메뉴 → **방문 후 보관 설정 → 내 방문 이력**, 또는 장소 상세 → **이 장소의 방문 이력** | `VisitHistoryActivity`, `PlaceRepository`. 약속별 방문일과 직접·자동 보관 여부를 보여준다. 수정에서 장소를 빼거나 전부 해제할 수 있다. 같은 장소를 두 번 방문하면 카드 한 장에 두 이력이 생긴다. |

## 실행 환경

**혼자 에뮬레이터로 작업할 때** 프로젝트 루트에서 `python3 server/api.py`를 실행한다. 별도 테스트 체크아웃의 `local.properties`에 `TEAM_API_URL=http://10.0.2.2:8765`를 지정하고 앱을 다시 빌드한다. 지도는 기존 `NAVER_MAP_KEY_ID`를 사용한다. 실제 네이버 검색에는 서버의 `server/.env`에 있는 검색용 키 두 개가 필요하다. 키 이름과 설정 예시는 [네이버 지도 설정](NAVER_MAP_SETUP.md)에 있다. 로컬·팀 서버는 각각 별도 DB와 사용자 세션을 쓴다. 기존 팀 계정과 개인 앱 데이터를 유지하며 검증하려면 아래처럼 별도 패키지로 빌드한다.

```sh
./gradlew :app:assembleDebug -PverificationInstall -PverificationApiUrl=http://10.0.2.2:8765
```

**두 사람이 각자 기기에서 테스트할 때** 서버 담당자가 다음 순서로 새 버전을 반영한다.

1. 기존 Supabase DB에 [003_visits.sql](server/postgres/003_visits.sql)을 실행한다. 새 DB는 001, 002부터 순서대로 적용한다. 003은 기존 방을 보존하며 방문 기록 테이블과 워커 권한을 추가한다.
2. [GitHub Actions 워크플로](.github/workflows/runpod-image.yml)에서 이번 커밋이 든 브랜치를 선택해 이미지를 빌드한다. 결과로 나온 **커밋 SHA 태그**를 기존 RunPod 엔드포인트에 지정한다.
3. 같은 커밋의 [moa-api](supabase/functions/moa-api) 함수를 기존 Supabase 프로젝트에 배포한다. 기존 팀 키·세션 인증 설정과 엔드포인트 주소를 사용한다. 테스트 시간에는 Max workers를 1 이상으로 둔다. [팀 서버 설정](RUNPOD_TEAM.md)
4. 두 팀원은 각각 비공개로 받은 기존 팀 설정의 `TEAM_API_URL`, `MOA_TEAM_KEY`, `NAVER_MAP_KEY_ID`로 이 브랜치의 앱을 실행한다. 서로 다른 닉네임으로 같은 초대 코드에 참여해 방 공유·개인 보관을 확인한다.

## 화면에서 호출하는 API

기존 `RoomApi`와 `TeamCalls`가 팀 키, 사용자 세션, 쓰기 재시도 키를 처리한다. 방 쓰기는 성공 응답의 방 내용을 화면에 반영한다. 방장 변경·일정·코스 편집에는 화면에서 읽은 `version`을 보낸다. 409에서는 최신 방을 불러와 다시 선택한다. 아래에서 `R`은 `/v1/rooms/{roomId}`다.

| 요청 | 입력과 결과 |
|---|---|
| `POST /v1/places/identify` | 선택 입력 `text, url, ocr, query, hintAddress, hintRegion`. 응답 `state, items, queries, previewAvailable, previewText, previewImage, ocrUsed`. `choose_mention`이면 누른 항목의 `name, address, region`을 각각 `query, hintAddress, hintRegion`으로 보낸다. `region`은 선택 사항이다. `matched`는 상호·주소 일치, `review`는 후보 확인, `needs_input`은 추가 입력이다. 사용자가 카드를 눌러 보관을 확정한다. |
| `PUT R/schedule`, `POST R/cancel` | 방장만. `version`과 일정 변경 시 `appointmentAtMillis`를 보낸다. 취소한 방은 기존 내용 조회와 나가기를 지원한다. |
| `PUT R/owner`, `POST R/leave` | 위임은 `version, userId`. 진행 중인 방의 방장은 위임 후 나간다. 나가기 성공 응답은 `{"left":true}`. |
| `POST R/candidates`, `DELETE R/candidates/{id}` | 등록은 공개 장소 필드만 사용한다. 삭제는 등록자 또는 방장이 `version`과 함께 요청한다. |
| `DELETE R/messages/{seq}`, `DELETE R/candidates/{id}/comments/{seq}` | 작성자만 삭제할 수 있다. 삭제 후 최신 방을 반환한다. 관리 화면은 최근 대화·의견 최대 100개에서 내 글을 표시한다. |
| `PUT R/course`, `POST R/confirm` | 방장이 `version, stops:[{candidateId,time}]`로 전체 코스 순서를 저장한다. 시간은 `HH:mm` 또는 빈 문자열이다. 코스를 수정하면 재확정이 필요하다. |
| `GET /v1/visits` | 본인 전용 `pending, history`. 대기 항목에는 `roomId, version, name, appointmentAtMillis, places`가 있다. 취소한 방과 이미 처리한 방은 질문 대상에서 빠진다. |
| `POST R/visits` | `version, mode: manual/auto/skip, candidateIds`. `skip`은 빈 배열. 같은 사용자가 다시 제출해도 최초 결과를 돌려준다. |
| `PUT /v1/visits/{roomId}` | 본인의 `revision, candidateIds`로 방문 장소를 수정한다. 빈 배열은 해당 방문 이력을 지운다. 다시 묻지 않도록 처리 여부는 남긴다. 이미 방에서 나간 사용자도 자기 이력을 수정할 수 있다. |

## 게시물 식별의 실제 범위

공개 인스타 사진 게시물의 미리보기 본문을 읽고, 게시물이 제공하는 공개 대표 사진은 **공개 미리보기 사진에서 글자 읽기**로 기기에서 한글 OCR을 실행한다. 사용자가 직접 공유한 캡처도 같은 방식으로 읽는다. 서버에는 검색에 쓸 글자가 전달된다. 원본 캡처와 관련 자료는 개인 기기에 남는다. 공개 미리보기가 없거나 지점이 여럿이면 사용자가 캡처·검색어를 추가하거나 직접 연결할 수 있다. 로그인 전용 본문, 릴스, 캐러셀의 모든 사진 수집은 지원 범위 밖이다.

팀이 제공한 게시물에서는 5개 상호와 지번 주소가 나왔다. **꼬치주간**을 선택했을 때 네이버 응답은 **서울특별시 마포구 포은로 70-1**이었다. 앱은 네이버 업종과 좌표를 사용해 선택한 지점 한 곳을 보관한다. [검증 게시물](https://www.instagram.com/p/Df9Z60pEvQS/)

## 검증

홍대 소품샵 게시물에서 **헤이데이**를 고르면 본문에서 읽은 지역을 넣어 **홍대 헤이데이**를 검색한다. 주소가 없는 경우에는 결과를 확인한 뒤 저장한다. [검증 게시물](https://www.instagram.com/p/DcukxrhCaI6/)

네이버지도 앱의 장소 카드에서 **공유 → 모아밥**을 누르면 상호·주소·짧은 링크가 함께 전달된다. 링크만 받으면 네이버의 공개 장소 정보를 조회한다. 이름을 읽을 수 없으면 원본 링크를 열어 네이버지도에서 다시 공유할 수 있다. 같은 링크로 이미 확인한 장소가 이 기기의 보관함에 있으면 그 카드를 직접 연결할 수도 있다.

`python3 -m unittest discover -s server`로 SQLite·인증·방·방문·식별 검사를 실행한다. 전용 PostgreSQL 테스트 DB에 001~003을 적용하고 `MOA_TEST_POSTGRES_URL`을 설정하면 같은 방·방문 시나리오를 PostgreSQL에서도 실행한다. 테스트 DB 이름은 `_test`로 끝나야 한다.

Android 계측 검사 `HandoffFlowTest`는 별도 패키지와 전용 로컬 서버 `http://10.0.2.2:18767`에서 실행한다. `liveShare=true`를 테스트 러너에 넘기면 공개 인스타 공유부터 네이버 한 곳 저장까지, 한글 캡처 OCR부터 실제 장소 검색까지 확인한다. 네이버 검색 키는 로컬 서버에서만 설정한다.
