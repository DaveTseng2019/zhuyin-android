# Layout check at the display density of the Galaxy A52s (wm density 480, a screen 360 dp wide).
# Takes one screenshot of each page and reads the debug log for labels that are cut off ("clip" lines).
# Only adb with -s <serial> (see lib.ps1). The density is put back at the end, also after an error.
# Usage: powershell -File tests\device\density480.ps1 [-AppendTo <result.txt>]
param(
    [string]$AppendTo = '',
    [int]$TimeoutSeconds = 600
)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
Start-Result "$script:Out\result-density480.txt"

# Names of the keys of the latest layout whose label is cut off.
function Get-ClipKeys {
    $lines = Get-LogLines
    $begin = -1
    for ($i = $lines.Count - 1; $i -ge 0; $i--) { if ($lines[$i] -match 'layout begin$') { $begin = $i; break } }
    $out = @()
    if ($begin -ge 0) {
        for ($i = $begin; $i -lt $lines.Count; $i++) {
            $m = [regex]::Match($lines[$i], 'ZhuyinKeys: clip (\S+)')
            if ($m.Success) { $out += $m.Groups[1].Value }
        }
    }
    return ,$out
}

function Check-Page([string]$Name, [string]$Expect, [string]$Shot) {
    $map = Get-KeyMap -Expect $Expect
    Start-Sleep -Milliseconds 600
    $path = Save-Shot $Shot
    $clip = Get-ClipKeys
    $w = [int](($script:ScreenW))
    $inside = $true
    foreach ($k in $map.Keys) { if ($map[$k][0] -lt 0 -or $map[$k][0] -gt $w) { $inside = $false } }
    Assert-True "d480/$Name 按鍵都在螢幕內，標字沒有被切掉（clip 行：$($clip -join ',')）" ($map.ContainsKey($Expect) -and $inside -and $clip.Count -eq 0) "keys=$($map.Count) shot=$path"
}

function Start-TrialField([string]$Expect) {
    Focus-Field 'trial'
    [void](Get-KeyMap -Expect $Expect)
}

try {
    Invoke-Adb shell wm density 480 | Out-Null
    Start-Sleep -Milliseconds 2500
    $size = (Invoke-Adb shell wm size) -join ' '
    $dens = (Invoke-Adb shell wm density) -join ' '
    Write-Host "wm: $size | $dens"
    $script:ScreenW = [int]([regex]::Match($size, 'Physical size: (\d+)x').Groups[1].Value)
    Assert-True 'd480/0 顯示密度 480（螢幕寬 360 dp）' ($dens -match 'Override density: 480' -and $script:ScreenW -eq 1080) "$size | $dens"

    # Dachen: Zhuyin page, then 123, then symbols.
    Clear-Log
    Use-Keyboard 'dachen'
    Start-TrialField 'ㄋ'
    Check-Page '大千注音頁' 'ㄋ' 'd480-dachen'
    Tap-Key 'NUMBERS'
    Check-Page '數字版面' '0' 'd480-numbers'
    Tap-Key 'SYMBOLS'
    Check-Page '符號頁' 'NUMBERS' 'd480-symbols'

    # Hsu with Zhuyin on the keys, then letters only.
    Use-Keyboard 'hsu'
    Tap-Id 'rb_hsu_zhuyin'
    Start-TrialField 'n'
    Check-Page '許氏（注音符號）' 'n' 'd480-hsu'
    Use-Keyboard 'hsu'
    Tap-Id 'rb_hsu_letters'
    Start-TrialField 'n'
    Check-Page '許氏（只顯示字母）' 'n' 'd480-hsu-letters'

    # Search field: the Enter key says "搜尋".
    Focus-Field 'trial_search'
    Check-Page '搜尋框（Enter 鍵標「搜尋」）' 'n' 'd480-hsu-search'
    Use-Keyboard 'hsu'
    Tap-Id 'rb_hsu_zhuyin'
} finally {
    Invoke-Adb shell wm density reset | Out-Null
    Start-Sleep -Milliseconds 2000
    Write-Host ("wm after reset: " + ((Invoke-Adb shell wm density) -join ' '))
    $pass = @($script:Results | Where-Object { $_ -like 'PASS*' }).Count
    $fail = @($script:Results | Where-Object { $_ -like 'FAIL*' }).Count
    [void]$script:Results.Add("TOTAL pass=$pass fail=$fail")
    Save-Results
    if ($AppendTo) {
        $text = "`r`n--- density480.ps1 ---`r`n" + ($script:Results -join "`r`n") + "`r`n"
        [System.IO.File]::AppendAllText($AppendTo, $text, (New-Object System.Text.UTF8Encoding($false)))
    }
    Write-Host "TOTAL pass=$pass fail=$fail"
}
