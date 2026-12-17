# Smoke test of the release APK on the emulator. The release build does not log key coordinates,
# so the coordinates come from a debug install: run once with -Record (debug APK installed), then with -Apk.
# Uses only adb with -s <serial> (see lib.ps1).
# Usage: powershell -File tests\device\release-smoke.ps1 -Record
#        powershell -File tests\device\release-smoke.ps1 -Apk <app-release.apk> [-AppendTo <file>]
param(
    [switch]$Record,
    [string]$Apk = '',
    [string]$AppendTo = '',
    [int]$TimeoutSeconds = 300
)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
$mapFile = "$script:Out\dachen-keymap.json"
$names = @('ㄋ', 'ㄧ', 'ˇ', 'SPACE')

if ($Record) {
    Use-Keyboard 'dachen'
    Focus-Field 'trial'
    $map = Get-KeyMap -Expect 'ㄋ'
    $o = [ordered]@{}
    foreach ($n in $names) { $o[$n] = $map[$n] }
    [System.IO.File]::WriteAllText($mapFile, ($o | ConvertTo-Json -Compress), (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "recorded: $mapFile"
    return
}

Start-Result "$script:Out\result-release-smoke.txt"
$coords = [System.IO.File]::ReadAllText($mapFile) | ConvertFrom-Json

Invoke-Adb install -r $Apk | Out-Null
Clear-Log
Use-Keyboard 'dachen'
Focus-Field 'trial'
Start-Sleep -Milliseconds 1200
Clear-Field 'trial'
foreach ($n in $names) {
    Tap-Xy $coords.$n[0] $coords.$n[1]
    Start-Sleep -Milliseconds 250
}
Start-Sleep -Milliseconds 600
Assert-Equal 'release/1 release 版可以打字（用記下的座標點「ㄋㄧˇ」加空白）' (Read-Field 'trial') '你'
$log = @(Get-LogLines | ? { $_ -match 'ZhuyinKeys: (key|cand|cands|layout|page|startInput)' })
Assert-True 'release/2 release 版不輸出按鍵座標與狀態 log（ZhuyinKeys 行數 0）' ($log.Count -eq 0) "lines=$($log.Count)"
$dbg = (Get-Ui).SelectSingleNode("//node[@resource-id='$script:Pkg:id/dbg_restart']")
Assert-True 'release/3 release 版沒有測試用選項（重設輸入框的核取方塊）' ($null -eq $dbg) ''
$flags = (Invoke-Adb shell dumpsys package $script:Pkg) -join "`n"
Assert-True 'release/4 dumpsys package 的 flags 沒有 DEBUGGABLE' (-not ($flags -match 'flags=\[[^\]]*DEBUGGABLE')) ''
$perm = $flags -match 'android.permission.INTERNET'
Assert-True 'release/5 沒有 INTERNET 權限' (-not $perm) ''
Save-Shot 'release-smoke' | Out-Null

$pass = @($script:Results | ? { $_ -like 'PASS*' }).Count
$fail = @($script:Results | ? { $_ -like 'FAIL*' }).Count
[void]$script:Results.Add("TOTAL pass=$pass fail=$fail")
Save-Results
if ($AppendTo) {
    $text = "`r`n--- release-smoke.ps1 ---`r`n" + ($script:Results -join "`r`n") + "`r`n"
    [System.IO.File]::AppendAllText($AppendTo, $text, (New-Object System.Text.UTF8Encoding($false)))
}
Write-Host "TOTAL pass=$pass fail=$fail"
