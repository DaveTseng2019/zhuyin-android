# Screenshots of the associated words: the bar (light, dark, density 480), the full page (density 480) and the
# settings page with the new option. The shots are looked at by hand. Only adb with -s <serial> (see lib.ps1).
# The density and the dark mode are put back at the end, also after an error.
# Usage: powershell -File tests\device\assoc-shots.ps1 [-AppendTo <result.txt>]
param(
    [string]$AppendTo = '',
    [int]$TimeoutSeconds = 600
)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
Start-Result "$script:Out\result-assoc-shots.txt"

$S = @{ Ni = @('ㄋ', 'ㄧ', 'ˇ') }

function Show-Words {
    Focus-Field 'trial'
    [void](Get-KeyMap -Expect $S.Ni[0])
    Clear-Field 'trial'
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 900
}

try {
    Clear-Log
    Use-Keyboard 'dachen'
    $n = Find-Node (Get-Ui) 'cb_assoc'
    if ($n -and $n.checked -ne 'true') { Tap-Id 'cb_assoc' }
    $p = Save-Shot 'assoc-settings'
    Add-Result 'shots/1 設定頁（新選項）' ($null -ne $n) $p

    Show-Words
    $c = Get-Cands
    $p = Save-Shot 'assoc-bar-light'
    Add-Result 'shots/2 關聯詞候選列（淺色）' ($c -and $c.Assoc -and $c.Count -gt 0) "count=$($c.Count) $p"

    Invoke-Adb shell cmd uimode night yes | Out-Null
    Start-Sleep -Milliseconds 1500
    Show-Words
    $c = Get-Cands
    $p = Save-Shot 'assoc-bar-dark'
    Add-Result 'shots/3 關聯詞候選列（深色）' ($c -and $c.Assoc -and $c.Count -gt 0) "count=$($c.Count) $p"
    Invoke-Adb shell cmd uimode night no | Out-Null
    Start-Sleep -Milliseconds 1500

    Invoke-Adb shell wm density 480 | Out-Null
    Start-Sleep -Milliseconds 2500
    Use-Keyboard 'dachen'
    $p = Save-Shot 'assoc-settings-d480'
    Add-Result 'shots/4 設定頁（density 480）' $true $p
    Show-Words
    $c = Get-Cands
    $p = Save-Shot 'assoc-bar-d480'
    Add-Result 'shots/5 關聯詞候選列（density 480）' ($c -and $c.Assoc -and $c.Count -gt 0) "count=$($c.Count) $p"
    Tap-Xy $c.Expand[0] $c.Expand[1]
    Start-Sleep -Milliseconds 1000
    $p = Save-Shot 'assoc-page-d480'
    $items = Get-PageItems
    Add-Result 'shots/6 展開頁（density 480）' ($items.Count -gt 0) "items=$($items.Count) $p"
} finally {
    Invoke-Adb shell cmd uimode night no | Out-Null
    Invoke-Adb shell wm density reset | Out-Null
    Start-Sleep -Milliseconds 2000
    Write-Host ("wm after reset: " + ((Invoke-Adb shell wm density) -join ' '))
    $pass = @($script:Results | Where-Object { $_ -like 'PASS*' }).Count
    $fail = @($script:Results | Where-Object { $_ -like 'FAIL*' }).Count
    [void]$script:Results.Add("TOTAL pass=$pass fail=$fail")
    Save-Results
    if ($AppendTo) {
        $text = "`r`n--- assoc-shots.ps1 ---`r`n" + ($script:Results -join "`r`n") + "`r`n"
        [System.IO.File]::AppendAllText($AppendTo, $text, (New-Object System.Text.UTF8Encoding($false)))
    }
    Write-Host "TOTAL pass=$pass fail=$fail"
}
