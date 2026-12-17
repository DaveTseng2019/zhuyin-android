# Update test: the old release APK is installed, the Hsu keyboard is chosen, then the new release APK is
# installed over it with "install -r". The setting, the enabled keyboard and the selected keyboard must stay,
# and the option "show associated words" is there and on (default 0.3.0 -> 0.3.1; 0.2.0 -> 0.3.0 also works).
# The old APK is a copy of the previous release build. Only adb with -s <serial> (see lib.ps1).
# This replaces the debug build on the emulator: install the debug APK again before the next debug test.
# Usage: powershell -File tests\device\release-update.ps1 -Old <old apk> -New <new apk>
#          [-OldVersion 0.3.0/3] [-NewVersion 0.3.1/4] [-AppendTo <result.txt>]
param(
    [Parameter(Mandatory = $true)][string]$Old,
    [Parameter(Mandatory = $true)][string]$New,
    [string]$OldVersion = '0.3.0/3', # versionName/versionCode of the old APK (checked after the install)
    [string]$NewVersion = '0.3.1/4', # versionName/versionCode of the new APK
    [string]$AppendTo = '',
    [int]$TimeoutSeconds = 300
)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
Start-Result "$script:Out\result-release-update.txt"

function Get-Version {
    $d = (Invoke-Adb shell dumpsys package $script:Pkg) -join "`n"
    $name = [regex]::Match($d, 'versionName=(\S+)').Groups[1].Value
    $code = [regex]::Match($d, 'versionCode=(\d+)').Groups[1].Value
    return "$name/$code"
}

function Get-Checked([string]$Id) {
    $n = Find-Node (Get-Ui) $Id
    if (-not $n) { return $null }
    return $n.checked
}

try {
    Invoke-Adb uninstall $script:Pkg | Out-Null
    $msg = (Invoke-Adb install $Old) -join ' '
    Assert-True "update/1 安裝舊版 release（$OldVersion）" ($msg -match 'Success' -and (Get-Version) -eq $OldVersion) "$msg | $(Get-Version)"

    Invoke-Adb shell ime enable $script:Ime | Out-Null
    Invoke-Adb shell ime set $script:Ime | Out-Null
    Invoke-Adb shell am start -n "$script:Pkg/.SettingsActivity" | Out-Null
    Start-Sleep -Milliseconds 1500
    Tap-Id 'rb_hsu'
    Assert-Equal "update/2 舊版（$OldVersion）：選許氏鍵盤" (Get-Checked 'rb_hsu') 'true'
    if ($OldVersion -like '0.2.*') {
        Assert-True 'update/2b 0.2.0 沒有「顯示關聯詞」選項' ($null -eq (Find-Node (Get-Ui) 'cb_assoc')) ''
    }

    $msg = (Invoke-Adb install -r $New) -join ' '
    Assert-True "update/3 直接 install -r 更新成 $NewVersion" ($msg -match 'Success' -and (Get-Version) -eq $NewVersion) "$msg | $(Get-Version)"

    Invoke-Adb shell am start -n "$script:Pkg/.SettingsActivity" | Out-Null
    Start-Sleep -Milliseconds 1500
    Assert-Equal 'update/4 更新後：許氏鍵盤的選擇還在' (Get-Checked 'rb_hsu') 'true'
    Assert-Equal 'update/5 更新後：許氏鍵面顯示是預設（注音符號）' (Get-Checked 'rb_hsu_zhuyin') 'true'
    Assert-Equal 'update/5b 更新後：「顯示關聯詞」是預設的開啟' (Get-Checked 'cb_assoc') 'true'
    $enabled = (Invoke-Adb shell ime list -s) -join ' '
    Assert-True 'update/6 更新後：輸入法仍是啟用的' ($enabled -like "*$script:Ime*") $enabled
    Assert-Equal 'update/7 更新後：目前的輸入法仍是「我的注音」' (Get-CurrentIme) $script:Ime

    Focus-Field 'trial'
    Start-Sleep -Milliseconds 1500
    Assert-True 'update/8 更新後：點輸入框，鍵盤顯示' (Test-KeyboardShown) ''
    Save-Shot 'release-update' | Out-Null
} finally {
    $pass = @($script:Results | Where-Object { $_ -like 'PASS*' }).Count
    $fail = @($script:Results | Where-Object { $_ -like 'FAIL*' }).Count
    [void]$script:Results.Add("TOTAL pass=$pass fail=$fail")
    Save-Results
    if ($AppendTo) {
        $text = "`r`n--- release-update.ps1 ---`r`n" + ($script:Results -join "`r`n") + "`r`n"
        [System.IO.File]::AppendAllText($AppendTo, $text, (New-Object System.Text.UTF8Encoding($false)))
    }
    Write-Host "TOTAL pass=$pass fail=$fail"
}
