# 화면 검수용 캡처 스크립트 (디버그 빌드 전용)
# 사용: front-1st 폴더에서  powershell -ExecutionPolicy Bypass -File verification\capture.ps1
# 실행 중인 에뮬레이터 1대가 필요하다. 앱 데이터를 초기화하므로 테스트 기기에서만 쓴다.
$ErrorActionPreference = "Continue"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$pkg = "com.example.androidproject"
$out = Join-Path $PSScriptRoot "shots"
New-Item -ItemType Directory -Force $out | Out-Null
"[$(Get-Date -Format s)] start" | Out-File (Join-Path $out "log.txt")

function Log($m) { $m | Tee-Object -FilePath (Join-Path $out "log.txt") -Append }
function Shot($name) {
    Start-Sleep -Milliseconds 1800
    & $adb shell screencap -p "/sdcard/$name.png" | Out-Null
    & $adb pull "/sdcard/$name.png" (Join-Path $out "$name.png") 2>&1 | Out-Null
    Log "shot $name"
}
function Dump() {
    for ($i = 0; $i -lt 4; $i++) {
        $r = & $adb shell uiautomator dump /sdcard/ui.xml 2>&1 | Out-String
        if ($r -match "dumped") { return (& $adb shell cat /sdcard/ui.xml | Out-String) }
        Start-Sleep -Milliseconds 800
    }
    Log "ui dump failed"; return ""
}
function Start-Screen($extra) {
    $a = @("shell", "am", "start", "-S", "-W", "-n", "$pkg/.ui.start.StartActivity") + $extra
    & $adb @a | Out-Null
}

& $adb wait-for-device
Log ("devices: " + (& $adb devices | Out-String))

# 1) 최신 코드로 설치
Push-Location (Split-Path $PSScriptRoot -Parent)
& .\gradlew.bat installDebug --console=plain *> (Join-Path $out "install.txt")
Pop-Location
Log ("install exit: $LASTEXITCODE")

# 화면 크기 (탭 좌표 계산용)
$size = (& $adb shell wm size) -replace '.*: ', ''
$dens = (& $adb shell wm density) -replace '.*: ', ''
Log "size=$size density=$dens"
$w = [int]($size.Split('x')[0]); $h = [int]($size.Split('x')[1]); $d = [double]$dens / 160

# 2) 첫 실행: 초기 화면
& $adb shell pm clear $pkg | Out-Null
Start-Screen @()
Shot "01_start"

# 닉네임 입력 → 메인 (입력란을 찾아 탭)
$xml = Dump
if ($xml -match 'resource-id="com.example.androidproject:id/nickname_input"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"') {
    $x = ([int]$matches[1] + [int]$matches[3]) / 2; $y = ([int]$matches[2] + [int]$matches[4]) / 2
    & $adb shell input tap $x $y
} else { & $adb shell input tap ($w / 2) ($h / 2) }
Start-Sleep -Milliseconds 600
& $adb shell input text "Songeun"
& $adb shell input keyevent 66
Shot "02_home"

# 메뉴 슬라이드바
$xml = Dump
if ($xml -match 'resource-id="com.example.androidproject:id/main_menu"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"') {
    & $adb shell input tap (([int]$matches[1] + [int]$matches[3]) / 2) (([int]$matches[2] + [int]$matches[4]) / 2)
    Shot "03_menu"
    & $adb shell input keyevent 4
}

# 3) 약속방: 후보 → 내 투표 1개 → 지도 → 투표 완료 후 코스
Start-Screen @("--es", "debug_screen", "room", "--ei", "tab", "0")
Shot "04_room_candidates"
$xml = Dump
$checks = [regex]::Matches($xml, 'resource-id="com.example.androidproject:id/cand_check"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
if ($checks.Count -ge 1) {
    $m = $checks[0]
    & $adb shell input tap (([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2) (([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)
    Shot "05_room_voted"
}
Start-Screen @("--es", "debug_screen", "room", "--ei", "tab", "1")
Shot "06_room_map"
$xml = Dump
if ($xml -match 'resource-id="com.example.androidproject:id/action_primary"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"') {
    & $adb shell input tap (([int]$matches[1] + [int]$matches[3]) / 2) (([int]$matches[2] + [int]$matches[4]) / 2)
    Shot "07_room_course"
}

# 4) 후보 상세 · 의견
Start-Screen @("--es", "debug_screen", "candidate")
Shot "08_candidate"

# 5) 보관함 (빈 상태 → 예시 장소)
Start-Screen @("--es", "debug_screen", "archive")
Shot "09_archive_empty"

Log "done"
