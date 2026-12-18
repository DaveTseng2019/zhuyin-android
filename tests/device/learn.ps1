# Emulator test of "frequently used characters first" (0.5.0). Uses only adb, always with -s <serial> (see lib.ps1).
# Needs: the debug APK installed on the emulator.
# Usage: powershell -File tests\device\learn.ps1
# Output: C:\_NoBak\zhuyin-android\learn\result.txt and screenshots in the same folder.
# The order is judged by tapping the first candidate and reading the trial box (the candidate bar is a custom view,
# so uiautomator cannot read it), and by screenshots.
param([int]$TimeoutSeconds = 900)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
$LearnOut = 'C:\_NoBak\zhuyin-android\learn'
New-Item -ItemType Directory -Force $LearnOut | Out-Null
Start-Result "$LearnOut\result.txt"

$Ni = @('ㄋ', 'ㄧ', 'ˇ')
$Reading = 'ㄋㄧˇ'

# Dictionary order of the reading (Dachen has no other reading with the same keys).
$dictFile = Join-Path $PSScriptRoot '..\..\app\src\main\assets\dict.txt'
$line = [System.IO.File]::ReadAllLines($dictFile, [System.Text.Encoding]::UTF8) | Where-Object { $_.StartsWith("$Reading`t") } | Select-Object -First 1
$base = $line.Split("`t")[1].Split(' ')
$third = $base[2]
Write-Host "dictionary order: first=$($base[0]) third=$third"

function Shot([string]$Name) {
    Invoke-Adb shell screencap -p /sdcard/learn.png | Out-Null
    Invoke-Adb pull /sdcard/learn.png "$LearnOut\$Name.png" | Out-Null
    "$Name.png"
}

# Find a view of the settings page; scroll up and down until it is on the screen.
function Find-Scroll([string]$Id) {
    for ($i = 0; $i -lt 6; $i++) {
        $n = Find-Node (Get-Ui) $Id
        if ($n) { return $n }
        if ($i % 2 -eq 0) { Invoke-Adb shell input swipe 540 500 540 1300 250 | Out-Null }
        else { Invoke-Adb shell input swipe 540 1300 540 500 250 | Out-Null }
        Start-Sleep -Milliseconds 500
    }
    return $null
}

function Tap-Scroll([string]$Id) {
    $n = Find-Scroll $Id
    if (-not $n) { throw "view $Id not found" }
    $c = Get-Center $n
    Tap-Xy $c[0] $c[1]
    Start-Sleep -Milliseconds 700
}

# Text of a view of the settings page, after scrolling it into view (the result text is at the top of the page).
function Get-ScrollText([string]$Id) {
    $n = Find-Scroll $Id
    if (-not $n) { return $null }
    return $n.text
}

function Set-LearnBox([bool]$On) {
    Hide-Keyboard
    $n = Find-Scroll 'cb_learn'
    if (-not $n) { throw 'cb_learn not found' }
    if (($n.checked -eq 'true') -ne $On) {
        $c = Get-Center $n
        Tap-Xy $c[0] $c[1]
        Start-Sleep -Milliseconds 600
    }
    $n2 = Find-Scroll 'cb_learn'
    Assert-Equal "設定頁勾選框狀態 = $On" ($n2.checked -eq 'true') $On
}

# Keyboard open on the empty trial box.
function Open-Trial {
    Focus-Field 'trial'
    [void](Get-KeyMap -Expect 'ㄋ')
    Clear-Field 'trial'
}

# Type the reading and wait until the candidate bar shows candidates.
function Type-Ni {
    Tap-Keys $Ni
    Start-Sleep -Milliseconds 800
}

# Tap candidate $i of the bar and return what the trial box holds.
function Tap-Cell([int]$i) {
    $c = Get-Cands
    if (-not $c -or -not $c.Cells.ContainsKey($i)) { throw "candidate $i not in the log" }
    Tap-Xy $c.Cells[$i][0] $c.Cells[$i][1]
    Start-Sleep -Milliseconds 600
    return (Read-Field 'trial')
}

function Show-File {
    $t = (Invoke-Adb shell run-as $script:Pkg cat files/userfreq.txt 2>&1) -join "`n"
    return $t
}

Write-Host '=== setup ==='
Invoke-Adb shell am force-stop $script:Pkg | Out-Null
Invoke-Adb shell run-as $script:Pkg rm -f files/userfreq.txt | Out-Null
Clear-Log
Use-Keyboard 'dachen'
Set-LearnBox $true
Open-Trial

# a. Pick the third candidate; after closing and opening the keyboard it is first.
Write-Host '=== a ==='
Type-Ni
Shot 'a1-before-dictionary-order' | Out-Null
$got = Tap-Cell 2
Assert-Equal "a1 點第 3 個候選字（字典順序第 3 個 = $third）" $got $third
Hide-Keyboard
Start-Sleep -Milliseconds 800
$file = Show-File
Assert-True 'a2 收起鍵盤後 userfreq.txt 已寫入（含標頭與一筆）' ($file -match '# zhuyin userfreq v1' -and $file -match [regex]::Escape($Reading)) "bytes=$($file.Length)"
Open-Trial
Type-Ni
$a3 = Shot 'a3-reopen-sorted'
$got = Tap-Cell 0
Assert-Equal "a3 重新打開鍵盤再打同一個讀音：第 1 個 = $third（截圖 $a3）" $got $third

# b. Kill the process, start again: the order stays.
Write-Host '=== b ==='
Hide-Keyboard
Invoke-Adb shell am force-stop $script:Pkg | Out-Null
Start-Sleep -Milliseconds 800
Invoke-Adb shell am start -n "$($script:Pkg)/.SettingsActivity" | Out-Null
Start-Sleep -Milliseconds 1500
Set-Ime $script:Ime
Open-Trial
Type-Ni
$b1 = Shot 'b1-after-force-stop-sorted'
$got = Tap-Cell 0
Assert-Equal "b force-stop 之後重開，第 1 個仍是 $third（截圖 $b1）" $got $third

# c. Untick the setting: dictionary order. Tick again: learned order.
Write-Host '=== c ==='
Set-LearnBox $false
Open-Trial
Type-Ni
$c1 = Shot 'c1-learning-off-dictionary-order'
$got = Tap-Cell 0
Assert-Equal "c1 取消勾選：第 1 個回到字典順序的 $($base[0])（截圖 $c1）" $got $base[0]
Set-LearnBox $true
Open-Trial
Type-Ni
$c2 = Shot 'c2-learning-on-sorted'
$got = Tap-Cell 0
Assert-Equal "c2 重新勾選：學過的字又排第 1（$third，截圖 $c2）" $got $third

# d. Clear the record: dictionary order. First a "cancel" that must change nothing.
Write-Host '=== d ==='
Hide-Keyboard
Tap-Scroll 'btn_clear_learn'
$ui = Get-Ui
$yes = $ui.SelectSingleNode("//node[@resource-id='android:id/button1']")
$no = $ui.SelectSingleNode("//node[@resource-id='android:id/button2']")
Assert-True 'd0 按「清除選字紀錄」跳出確認對話框（有「清除」與「取消」）' ($yes -and $no -and $yes.text -eq '清除' -and $no.text -eq '取消') "yes=$($yes.text) no=$($no.text)"
Shot 'd0-confirm-dialog' | Out-Null
$c = Get-Center $no
Tap-Xy $c[0] $c[1]
Start-Sleep -Milliseconds 700
Assert-True 'd0 按「取消」：結果文字沒有「已清除」' ((Get-ScrollText 'result') -ne '已清除') "result=$(Get-ScrollText 'result')"
Open-Trial
Type-Ni
$got = Tap-Cell 0
Assert-Equal 'd0 取消之後排序不變（第 1 個仍是學過的字）' $got $third

Hide-Keyboard
Tap-Scroll 'btn_clear_learn'
$ui = Get-Ui
$yes = $ui.SelectSingleNode("//node[@resource-id='android:id/button1']")
$c = Get-Center $yes
Tap-Xy $c[0] $c[1]
Start-Sleep -Milliseconds 900
Assert-Equal 'd1 確認清除後 result 文字' (Get-ScrollText 'result') '已清除'
Shot 'd1-cleared-result' | Out-Null
$ls = (Invoke-Adb shell run-as $script:Pkg ls files 2>&1) -join ' '
Start-Sleep -Milliseconds 500
$ls = (Invoke-Adb shell run-as $script:Pkg ls files 2>&1) -join ' '
Assert-True 'd2 userfreq.txt 已刪除' ($ls -notmatch 'userfreq') "files=$ls"
Open-Trial
Type-Ni
$d3 = Shot 'd3-after-clear-dictionary-order'
$got = Tap-Cell 0
Assert-Equal "d3 清除後第 1 個回到字典順序的 $($base[0])（截圖 $d3）" $got $base[0]

# e. The last pick is first, even when another character was picked more often (0.5.1). The record is empty here (d).
Write-Host '=== e ==='
Open-Trial
for ($i = 0; $i -lt 2; $i++) {   # the dictionary's first character twice
    Type-Ni
    [void](Tap-Cell 0)
    Clear-Field 'trial'
}
Type-Ni
$got = Tap-Cell 2                # the learned one is first, so cell 2 is the dictionary's third (the two of it before are 1st and 2nd)
Assert-Equal "e1 學過 2 次的 $($base[0]) 之後，點第 3 格：$third" $got $third
Clear-Field 'trial'
Type-Ni
$e2 = Shot 'e2-last-pick-first'
$got = Tap-Cell 0
Assert-Equal "e2 最近選的 $third 排第 1，雖然 $($base[0]) 選過 2 次、它只選過 1 次（截圖 $e2）" $got $third
Clear-Field 'trial'
Type-Ni
$got = Tap-Cell 1
Assert-Equal "e3 第 2 格是 $($base[0])（次數較多，但不是最近選的）" $got $base[0]
Clear-Field 'trial'
Type-Ni
$got = Tap-Cell 0
Assert-Equal "e4 再選過 $($base[0]) 之後，它又回到第 1 格" $got $base[0]

Add-Result 'process alive, no crash' (Test-Alive) ''
Hide-Keyboard
Save-Results
