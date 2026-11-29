# 모아밥 개발 현황

> **v7 디자인 확인 중:** `design/v7-feedback` 브랜치 → [확인 부탁 목록](DESIGN_V7_REVIEW.md)

2차 프론트 작업은 공유 게시물 식별, 약속방 관리, 개인 방문 기록까지 실제 API에 연결된 화면에서 시작할 수 있다. 실행 경로와 API 계약, 팀 서버 배포 순서는 [프론트 2차 인수인계](TEAM_HANDOFF.md)에 정리했다.

약속방의 **지도 / 일정** 탭도 실제 네이버 지도를 사용한다. 지도 탭의 마커를 누르면 해당 후보 카드가 선택되고, 일정 지도에는 방문 순서 번호와 장소 간 직선 연결선이 표시된다. 일정 카드를 누르면 해당 위치로 확대·이동하고 마커를 강조한다. 좌표가 없는 장소는 위치 미등록으로 안내하며, 중간 방문지의 좌표가 없으면 그 구간을 건너뛰어 연결하지 않는다. 디버그 더미 약속에는 지도 확인용 예시 좌표와 식당·카페·편집숍·파스타 네 곳의 일정이 들어 있다.

보관함의 **지도** 보기와 카드의 **장소 상세** 화면은 실제 네이버 지도를 사용한다. 보관함 지도에는 검색·필터에 해당하는 장소를 마커로 표시하며, 마커를 누르면 하단 카드가 선택된다. 상세 지도에는 선택한 장소의 위치를 표시한다. 좌표가 없는 장소는 위치 미등록으로 안내하며, 상세 화면의 **지도에서 장소 찾기**로 검색할 수 있다. 지도 키는 기존 `NAVER_MAP_KEY_ID` 설정을 사용한다.

## 팀원이 앱 실행하기

디버그 팀 모드에서 서버 없이 약속방 화면을 확인하려면 홈 하단의 **약속** 탭을 길게 누른다. 네 곳의 후보와 일정이 있는 **화면 확인용 더미 약속**을 열며, 같은 앱 프로세스 안에서는 다시 열어도 같은 방을 사용한다. 이 로컬 더미 방은 서버에 저장되지 않고 앱 프로세스가 종료되면 초기화된다.

장소 상세에서는 장소 정보 아래의 **가고 싶은 곳 / 다녀온 곳** 체크박스로 상태를 즉시 저장한다. 두 상태는 함께 선택할 수 있으며 지도 위치·메모·원본 연결은 유지된다. 상단 **⋮** 메뉴에서 **장소 정보 수정**을 열 수 있고, 좌표가 있는 장소는 **네이버 지도에서 더 보기**로 연결된다.

1. GitHub의 `main` 브랜치를 받아 Android Studio에서 프로젝트를 연다. 이미 받아 둔 경우 `main`에서 최신 변경을 Pull한다.
2. 팀에서 비공개로 받은 `moa-team-settings.txt`의 세 줄을 프로젝트 루트의 `local.properties`에 추가한다. 같은 이름의 항목이 있으면 값을 바꾸고, `sdk.dir`은 각자 컴퓨터의 경로를 유지한다.
3. Gradle Sync 후 `app`을 **debug**로 실행한다. 에뮬레이터와 실제 안드로이드 기기 모두 인터넷을 통해 같은 서버에 접속한다.
4. 한 사람이 **약속 만들기**로 방을 만들고 5자리 초대 코드를 공유한다. 다른 사람은 **코드로 참여**에 입력한다. 방에 두 사람의 닉네임과 의견이 표시되면 연결된 상태다.

서버 담당자는 테스트 시간에 RunPod `moa-team-api`의 **Max workers**를 1 이상으로 둔다. **Active workers**가 0이면 첫 요청 때 워커가 시작되므로 첫 접속에는 시간이 걸릴 수 있다. 방과 의견은 Supabase PostgreSQL에 저장되고 개인 보관함은 각 기기에 저장된다. [서버 설정과 연결 확인](RUNPOD_TEAM.md)

## 이전 단계 (로컬 시연)


2026-11-05: `main`의 네이버 지도 구현과 `fix/room-phase1` 프론트 보완을 병합했다.

- [1차 프론트 검수와 병합 내용](FRONTEND_AUDIT.md)
- [Python 백엔드 실행·API 규격·Android 연결](BACKEND_API.md)
- [네이버 지도와 검색 키 설정](NAVER_MAP_SETUP.md)

백엔드 실행: `python3 server/api.py`. 개인 보관함은 기기에 저장한다. 공유 약속방 API와 Android 공용 클라이언트는 구현됐으며, 기존 화면의 `RoomStore`는 아직 메모리 시연용이다. 화면별 서버 전환은 연결 문서의 담당 지점을 참고한다.

아래는 기존 프론트 작업 기록이다. 최신 상태는 위 두 문서를 기준으로 확인한다.

---

# 장소 모으기 — 프론트 1차 (이송은 담당 화면)

네이버 지도와 실제 점포 검색 설정: [NAVER_MAP_SETUP.md](NAVER_MAP_SETUP.md).

> **후속 기능 작업본**: 공유 수신·원본 보관·장소 확인/수정·검색/필터·보관 설정 로컬 저장을 추가했다. 현재 구현과 남은 API 연결은 [IMPLEMENTATION.md](IMPLEMENTATION.md)를 먼저 확인한다. 아래는 기존 1차 작업 설명이다.

초기 닉네임 화면, 개인 보관함, 메뉴 슬라이드바의 뼈대야. 메인은 이 세 화면을 시험하려고 만든 **임시 껍데기**고, 실제 메인은 나준상 담당 화면으로 바뀌어.

## 실행
Android Studio에서 `settings.gradle`과 `gradlew.bat`가 있는 **이 폴더**를 **Open** → Gradle 동기화 → 실행 구성 **app**, Build Variant **debug**, 에뮬레이터 **Medium Phone** 선택 → **Run ▶**.
압축 파일을 풀었으면 바깥 폴더가 아니라 `AndroidProject-main` 하위 폴더를 연다.

`local.properties`의 `sdk.dir`을 설치된 Android SDK 경로로 지정한다. Windows에서는 `sdk.dir=C\:/Android Studio/SDK`처럼 드라이브의 `:` 앞에 `\`를 붙이고 경로 구분자로 `/`를 사용한다. Gradle JVM은 Android Studio에 포함된 **JetBrains JDK 25 (`jbr-25`)**를 사용한다. `gradle/gradle-daemon-jvm.properties`에서 이 JDK를 선택하도록 지정하여 `jlink.exe`가 없는 다른 Java 런타임을 선택하지 않게 한다.

팀에서 받은 지도·서버·테스트 키가 없으면 프론트 시연 모드로 앱을 실행할 수 있다. 실제 네이버 지도와 기기 간 약속방 공유는 위의 팀 설정 세 항목을 입력한 뒤 다시 빌드해야 한다.

빌드 설정: AGP 9.4.1, Gradle 9.6.0, compileSdk 37, targetSdk 36, minSdk 23. AGP 9.4.1은 현재 설치된 Android Studio Quail 4와 호환되는 버전이다.

## 파일 구성
| 위치 | 내용 |
|---|---|
| `ui/start/StartActivity` | 초기 화면. 닉네임 입력·공백 검사·저장, 재실행하면 메인으로 바로 이동 |
| `ui/archive/` | 보관함. 보기 선택(전체/가고 싶은 곳/다녀온 곳), 빈 상태 2종, 상세 대화상자 |
| `ui/menu/MenuDrawerController` + `layout/view_menu_drawer.xml` | 메뉴 슬라이드바 |
| `ui/main/MainActivity` | ⚠ 임시 메인 (나준상 화면으로 교체) |
| `data/DummyData` | ⚠ 테스트 데이터 (장소 7개, 실제 가게 아님) |
| `data/PlaceRepository` | 화면이 데이터를 받는 유일한 통로. `TODO(API)` 위치를 서버 호출로 바꾸면 됨 |
| `data/UserPrefs` | 닉네임 로컬 저장 (SharedPreferences) |
| `res/values/colors.xml`, `dimens.xml`, `themes.xml` | 공통 색상·간격·카드 모양. 나준상과 같이 맞출 값 |

## 메인에 합칠 때 (나준상)
1. 메인 레이아웃 루트를 `DrawerLayout`(id `drawer_layout`)으로 두고 `<include layout="@layout/view_menu_drawer"/>` 추가
2. `menu = new MenuDrawerController(this, drawerLayout, listener)` 를 만들고 메뉴 버튼에서 `menu.open()`
3. `Listener.onMyRoomsSelected()`에서 방 목록으로 이동, `onNicknameChanged()`에서 메인의 닉네임 표시 갱신
4. 보관함 버튼은 `startActivity(new Intent(this, ArchiveActivity.class))`
5. `StartActivity.goMain()`이 여는 대상을 실제 메인 클래스로 맞추기

## 1차 검수 확인 방법
- **빈 닉네임**: 공백만 넣고 시작하기 → 오류 표시, 진행 안 됨
- **재실행**: 앱을 완전히 종료했다가 다시 열기 → 초기 화면 없이 메인
- **처음부터 다시**: 기기 설정 → 앱 → 저장공간 지우기
- **보관함 빈 상태**: 보관함 오른쪽 위 ⋮ → "테스트: 빈 보관함으로 보기"
- **보기별 빈 상태**: 더미 데이터는 모든 보기에 결과가 있으니까, `DummyData`에서 항목을 바꿔서 확인
- **메뉴**: 바깥 영역을 누르거나 뒤로가기 → 메뉴만 닫히고 화면은 유지

## 후속 단계로 남긴 것
정식 UID·토큰, 서버 연동, 방문 후 보관 설정 저장, 원본 열기, 장소 검색, 공유 수신과 OCR(`place-proof`의 검증 코드를 옮길 예정).
