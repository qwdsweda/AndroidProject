# 모아밥 개발 현황

## 팀원이 앱 실행하기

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
Android Studio에서 이 폴더(`front-1st`)를 **Open** → Gradle 동기화 → 에뮬레이터 선택 → **Run ▶**.
빌드 설정은 기존 `place-proof`와 같아 (AGP 9.4.1, Gradle 9.6.0, compileSdk 37, minSdk 23).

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
