# 네이버 지도와 실제 점포 검색 실행

메인 **지도에서 장소 찾기** → 지도 위 가게 이름/아이콘 선택 → 검색 결과에서 주소 확인 → 점포 정보 → **내 보관함에 저장** 또는 **네이버 지도에서 더 보기**.

## 1. 지도 키 입력

프로젝트 루트의 `local.properties`를 열고, 기존 `sdk.dir` 줄을 유지한 채 다음 값을 입력한다.

```properties
NAVER_MAP_KEY_ID=발급받은_네이버_클라우드_Maps_키_ID
PLACE_SEARCH_BASE_URL=http://10.0.2.2:8765
```

네이버 클라우드 Maps에 Dynamic Map을 선택하고 Android 패키지 `com.example.androidproject`를 등록한다. 지도 키는 앱에 포함되는 클라이언트 식별자다. 네이버 검색의 Client Secret과는 다르다.

## 2. 검색 키 입력

네이버 개발자센터에서는 2026년 7월 31일부터 검색 API 신규 신청이 중단됐다. 신규 발급은 **네이버 클라우드 NAVER API HUB**에서 진행한다.

1. 네이버 클라우드 콘솔 → All Services → Application Services → NAVER API HUB.
2. Subscription → 서비스 이용 신청.
3. Application → Application 등록 → **NAVER 검색 카테고리의 지역** 선택. 카드의 요금 안내를 확인한다.
4. 애플리케이션 이름 입력 후 등록 → 인증 정보에서 Client ID와 Client Secret 확인.
5. `server/.env`에 아래 두 값을 입력한다. 파일이 없으면 `server/.env.example`을 복사한다. **Maps 애플리케이션의 인증정보와 구분한다.**

검색 서버는 `https://naverapihub.apigw.ntruss.com/search/v1/local`과 `X-NCP-APIGW-API-KEY-ID`, `X-NCP-APIGW-API-KEY` 헤더를 사용한다.

```dotenv
NAVER_SEARCH_CLIENT_ID=발급받은_검색_Client_ID
NAVER_SEARCH_CLIENT_SECRET=발급받은_검색_Client_Secret
PLACE_SEARCH_PORT=8765
```

`local.properties`, `server/.env`는 Git에서 제외한다. 검색 비밀 키는 Android 코드, 리소스, Gradle 설정에 넣지 않는다.

## 3. 검색 서버 실행

Android Studio의 Terminal에서 프로젝트 루트를 기준으로 실행한다. Python 3 외에 추가 패키지는 필요 없다.

```sh
python3 server/api.py
```

이 터미널을 켜 둔 채 Gradle Sync 후 앱을 실행한다. `http://127.0.0.1:8765/health`의 `configured: true`는 키 입력 여부만 뜻하며 인증 성공을 보장하지 않는다.

- Android Studio 에뮬레이터: 기본 URL `http://10.0.2.2:8765` 사용.
- USB 실기기: `adb reverse tcp:8765 tcp:8765` 실행 후 `PLACE_SEARCH_BASE_URL=http://127.0.0.1:8765`로 바꾸고 재빌드.
- 서버는 이 컴퓨터의 `127.0.0.1`에서만 수신한다. 여러 팀원에게 배포할 때는 HTTPS, 사용자 인증, 사용자별 호출 제한을 갖춘 서버로 이전한다. 현재 개발 서버를 인터넷에 그대로 공개하지 않는다.
- HTTP 예외는 디버그 앱의 로컬 호스트에만 허용한다. 출시용 앱은 HTTPS 서버 주소가 필요하다.

## 동작과 제한

- **약속방 → 지도 / 일정**: 로컬 더미 약속과 팀 서버 약속 모두 실제 네이버 지도를 사용한다. 후보 마커 선택은 하단 후보 카드와 연결되며, 일정 지도는 방문 순서 번호와 직선 연결선을 표시한다. 일정 순서를 바꿔도 사용자가 옮긴 지도 카메라는 유지한다. 위치 미등록 방문지는 마커에서 제외하며 그 앞뒤를 임의로 연결하지 않는다. 길찾기나 이동 시간 계산은 제공하지 않는다.

- **보관함 → 지도**: 현재 검색·필터에 맞는 장소 중 유효한 저장 좌표가 있는 장소를 표시한다. 마커를 누르면 하단 장소 카드가 선택되며, 카드를 누르면 상세 화면으로 이동한다. 위치 미등록 장소는 목록에서 확인할 수 있다.
- **보관함 → 장소 카드 → 장소 상세**: 상단 지도에 해당 장소의 마커를 표시한다. 수정 화면에서 돌아오면 지도 인스턴스를 유지하며 좌표를 갱신한다. 좌표 없는 장소는 위치 미등록 안내와 지도 검색 버튼을 제공한다.

- SDK의 표시 이름으로 지역 검색을 실행하고, 클릭한 좌표와 검색 결과 사이의 거리를 비교해 가까운 순서로 보여준다. 검색 결과를 자동으로 같은 점포라고 확정하지 않는다.
- 지역 검색은 최대 5건이다. 누른 가게가 없으면 동네·지점명을 더해 재검색한다. 이 구현에는 Reverse Geocoding API가 필요 없다.
- 상호, 주소, 네이버 원본 업종, 위도·경도를 보관한다. 보관함 필터용 업종은 기존 6개 분류로 매핑하고 원본 업종도 별도로 유지한다.
- 지도 SDK나 지역 검색에서 플레이스 고유 ID를 받지 못하므로 상호+주소로 중복을 구분한다. 같은 상호라도 주소가 다르면 별도 장소다. 이름/주소가 바뀐 업체까지 동일성을 보장하지 않는다.
- 재저장 시 기존 메모, 관심·방문 상태, 저장일, 원본 연결을 유지한다. 기존 수동 입력 장소와 상호·지점·주소가 정확히 같으면 해당 카드에 지도 정보를 붙인다.
- 보관함에서 메모·상태를 수정해도 좌표를 유지한다. 상호·지점·주소를 직접 바꾸면 기존 좌표를 제거하여 잘못된 위치로 연결하지 않는다.
- **네이버 지도에서 더 보기**는 지역(주소의 앞 두 단어)+상호로 검색한다. 전체 주소의 층수·건물명을 포함하면 결과가 없어지는 사례를 확인하여 검색어에서 제외했다. 고유 ID가 없으므로 정확한 플레이스 상세 페이지로 직접 연결한다고 보장하지 않는다. 앱 미설치 시 네이버 웹 지도로 연다.
- 키 미설정, 검색 서버 중단, API 오류, 검색 결과 없음, 이름 없는 지도 아이콘을 안내한다. 오래된 검색 응답은 새 선택을 덮어쓰지 않는다.
- 개인 보관함은 기기에만 저장한다. 약속방 공유 서버와 기존 방 안의 시뮬레이션 지도는 별도 후속 범위다.

## 검증

약속방 지도는 `com.example.androidproject.data.RoomMapsTest`에서 로컬 후보 선택·일정 연결선 순서·좌표 미등록 구간·화면 재생성과 공유 약속방의 실제 HTTP 응답 렌더링을 검사한다. 원격 팀 서버 대신 테스트용 API를 `127.0.0.1:18767`에 실행하고 아래 옵션으로 별도 검증 APK를 빌드한다. `verificationApiUrl`은 `verificationInstall`을 함께 지정했을 때만 적용된다.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -PverificationInstall -PverificationApiUrl=http://10.0.2.2:18767
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class com.example.androidproject.data.RoomMapsTest,com.example.androidproject.SavedPlacesMapTest,com.example.androidproject.MapPlaceTest com.example.androidproject.frontnextverify.test/androidx.test.runner.AndroidJUnitRunner
```

기존 보관함·상세 검사와 일정 카드 위치 이동·더미 좌표 보완 검사를 포함해 총 21개다. 테스트 API는 `PLACE_SEARCH_PORT=18767`, 별도의 임시 `MOA_DB_PATH`로 `server/api.py`를 실행해 준비한다. 검증 후 일반 앱은 두 검증 옵션 없이 다시 빌드한다.

저장 장소 지도 UI는 `SavedPlacesMapTest`에서 실제 마커 클릭·검색 필터·상세 수정 후 지도 유지·화면 재생성·좌표 미등록 상태를 검사한다. 상세 체크박스의 독립 선택·즉시 저장·실패 시 복구·메타데이터 보존과 보관함 복귀 후 필터 갱신도 검사한다. `MapPlaceTest`의 기존 지도·저장 회귀 검사와 함께 총 14개를 별도 검증 앱에서 실행한다. Gradle 기기 검사 보고서가 테스트 0개로 끝나는 환경에서는 아래처럼 검증용 APK 두 개를 직접 설치해 AndroidJUnitRunner를 실행한다.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest -PverificationInstall
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class com.example.androidproject.SavedPlacesMapTest,com.example.androidproject.MapPlaceTest com.example.androidproject.frontnextverify.test/androidx.test.runner.AndroidJUnitRunner
```

Windows PowerShell에서는 첫 명령의 `./gradlew` 대신 `.\gradlew.bat`를 사용한다. 검증이 끝나면 `verificationInstall` 없이 일반 디버그 APK를 다시 빌드한다.

```sh
python3 -m unittest discover -s server -v
sh gradlew :app:assembleDebug :app:lintDebug
sh gradlew :app:connectedDebugAndroidTest -PverificationInstall
```

검증용 앱은 `com.example.androidproject.frontnextverify` 패키지로 분리된다. 이 패키지에서도 실제 지도 인증을 시험하려면 네이버 콘솔에 추가 등록해야 한다.

실제 키 입력 후 확인할 항목:
1. 메인에서 지도가 표시되고 가게 이름 클릭으로 실제 검색 결과가 나오는지.
2. 같은 상호의 다른 지점을 주소로 구분할 수 있는지.
3. 저장 후 보관함 이동, 앱 재시작 후 장소·좌표 유지, 중복 카드 방지.
4. 지도/보관함 상세에서 네이버 지도 앱 또는 웹 검색 열기.
5. 검색 서버 종료 후 오류 안내와 재시도.

공식 참고:
- https://navermaps.github.io/android-map-sdk/guide-ko/1.html
- https://navermaps.github.io/android-map-sdk/reference/com/naver/maps/map/Symbol.html
- https://api.ncloud-docs.com/docs/naver-api-hub-search-local
- https://guide.ncloud-docs.com/docs/apihub-application
- https://developers.naver.com/notice/article/32530
- https://guide.ncloud-docs.com/docs/maps-url-scheme


## 실제 연결 검증 2026년 11월 3일

- NAVER API HUB 인증 및 지역 검색 성공.
- 실제 네이버 지도 표시, 지도 위 남촌회관 클릭 시 이름을 받아 검색 실행.
- 남촌회관 시청본점의 주소·업종·위도·경도 조회 및 결과 선택 확인.
- 내 보관함에 저장 후 보관함 화면 이동, 재저장 시 중복 카드 없음 확인.
- 앱 강제 종료 및 재실행 후 저장 장소와 좌표 유지 확인.
- 네이버 지도 앱 설치 후 보관함의 더 보기 버튼으로 남촌회관 시청본점의 사진·평점·영업시간 표시 확인.
- 전체 주소(층수·건물명 포함)로 검색하면 결과가 없는 문제를 발견해 지역+상호 검색으로 수정.
- 지도 앱을 잠시 비활성화한 상태에서 동일 버튼의 Chrome 대체 연결 확인. 모바일 웹 지도에 정확한 점포명과 주소가 표시됨을 확인한 뒤 지도 앱을 다시 활성화함.
- 수정 후 디버그 빌드와 Lint 통과(오류 0개).
- 최종 디버그 APK 빌드 성공. 검증에 사용한 점포 한 건은 에뮬레이터 보관함에 남겨 두었다.
