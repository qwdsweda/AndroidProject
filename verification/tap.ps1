# 사용: .\verification\tap.ps1 "약속 만들기"  → 화면에서 text/content-desc가 일치하는 첫 요소를 누른다
param([string]$Text, [switch]$Contains, [switch]$Long)
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb shell uiautomator dump /sdcard/ui.xml | Out-Null
& $adb pull /sdcard/ui.xml "$env:TEMP\ui.xml" | Out-Null
[xml]$x = Get-Content -Encoding UTF8 "$env:TEMP\ui.xml"
$n = $x.SelectNodes("//node") | Where-Object {
  if ($Contains) { $_.text -like "*$Text*" -or $_.'content-desc' -like "*$Text*" }
  else { $_.text -eq $Text -or $_.'content-desc' -eq $Text } } | Select-Object -First 1
if (-not $n) { Write-Output "NOT FOUND: $Text"; exit 1 }
if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
  $cx = ([int]$Matches[1] + [int]$Matches[3]) / 2; $cy = ([int]$Matches[2] + [int]$Matches[4]) / 2
  if ($Long) { & $adb shell input swipe $cx $cy $cx $cy 900 } else { & $adb shell input tap $cx $cy }
  Write-Output "tap $Text ($cx,$cy)"
}
