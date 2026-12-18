# Emulator test of the 中/英 key at the left end of the candidate bar. Uses only adb, always with -s <serial> (see lib.ps1).
# Needs: the debug APK installed on the emulator.
# Usage: powershell -File tests\device\langbar.ps1
# Output: C:\_NoBak\zhuyin-android\langbar\result.txt and screenshots in the same folder.
# The bar is a custom view: its places come from the debug log (cands ... gear=x,y lang=x,y and cand i x y).
param([int]$TimeoutSeconds = 1200)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
$Out2 = 'C:\_NoBak\zhuyin-android\langbar'
New-Item -ItemType Directory -Force $Out2 | Out-Null
Start-Result "$Out2\result.txt"

$Ni = @('ㄋ', 'ㄧ', 'ˇ')
$Reading = 'ㄋㄧˇ'
$dictFile = Join-Path $PSScriptRoot '..\..\app\src\main\assets\dict.txt'
$line = [System.IO.File]::ReadAllLines($dictFile, [System.Text.Encoding]::UTF8) | Where-Object { $_.StartsWith("$Reading`t") } | Select-Object -First 1
$base = $line.Split("`t")[1].Split(' ')

function Shot([string]$Name) {
    Invoke-Adb shell screencap -p /sdcard/lb.png | Out-Null
    Invoke-Adb pull /sdcard/lb.png "$Out2\$Name.png" | Out-Null
    "$Name.png"
}

function Open-Trial {
    Focus-Field 'trial'
    [void](Get-KeyMap -Expect 'ㄋ')
    Clear-Field 'trial'
}

function Tap-Lang {
    $c = Get-Cands
    if (-not $c -or $c.Lang[0] -lt 0) { throw 'no lang= in the log' }
    Tap-Xy $c.Lang[0] $c.Lang[1]
    Start-Sleep -Milliseconds 800
}

function Tap-Cell([int]$i) {
    $c = Get-Cands
    if (-not $c -or -not $c.Cells.ContainsKey($i)) { throw "candidate $i not in the log" }
    Tap-Xy $c.Cells[$i][0] $c.Cells[$i][1]
    Start-Sleep -Milliseconds 600
}

# Wait for a key block that holds $Name (and not $Not), then return it.
function Wait-Keys([string]$Name, [string]$Not = '', [int]$Ms = 4000) {
    $deadline = (Get-Date).AddMilliseconds($Ms)
    do {
        $m = Get-KeyMap -WaitMs 600 -Expect $Name
        if ($m.ContainsKey($Name) -and ($Not -eq '' -or -not $m.ContainsKey($Not))) { return $m }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return (Get-KeyMap -WaitMs 500)
}

function Open-OtherAppField {
    Hide-Keyboard
    Invoke-Adb shell am start -a android.settings.APP_SEARCH_SETTINGS | Out-Null
    Start-Sleep -Milliseconds 2500
    $edit = (Get-Ui).SelectSingleNode("//node[@class='android.widget.EditText']")
    if (-not $edit) { return $false }
    $cc = Get-Center $edit
    Tap-Xy $cc[0] $cc[1]
    Start-Sleep -Milliseconds 1500
    [void](Get-KeyMap -Expect 'ㄋ')
    return $true
}

Write-Host '=== setup ==='
# Learning off and the counts deleted, so the order of the candidates is the order of the dictionary (put back at the end).
$learnOff = Disable-Learning
Add-Result 'setup 選字學習已關閉、選字紀錄已刪除' $learnOff ''
Reset-Lang
Invoke-Adb shell cmd window user-rotation free | Out-Null
Clear-Log
Use-Keyboard 'dachen'

# a. Empty bar: [中/英][gear]; the gear still opens the settings page (in another app).
Write-Host '=== a ==='
if (-not (Open-OtherAppField)) { throw 'no EditText in the settings search' }
$c = Get-EmptyBar -Key 'ㄋ'
$a1 = Shot 'a1-empty-bar-lang-gear'
Assert-True "a1 空白列有中/英鍵與齒輪，齒輪在中/英鍵右邊、同一列（截圖 $a1）" ($c -and $c.Count -eq 0 -and $c.Lang[0] -gt 0 -and $c.Gear[0] -gt $c.Lang[0] -and $c.Gear[1] -eq $c.Lang[1]) "lang=$($c.Lang -join ',') gear=$($c.Gear -join ',')"
Tap-Xy $c.Gear[0] $c.Gear[1]
Start-Sleep -Milliseconds 1800
$top = Get-TopActivity
Assert-True 'a2 點齒輪：最上層是 SettingsActivity、鍵盤已收起' ($top -like '*SettingsActivity*' -and -not (Test-KeyboardShown)) "top=$top shown=$(Test-KeyboardShown)"

# b. Typing: [中/英] | preedit candidates | expand. Tap the 1st and the 3rd candidate.
Write-Host '=== b ==='
Open-Trial
Tap-Keys $Ni
Start-Sleep -Milliseconds 800
$c = Get-Cands
$b1 = Shot 'b1-typing-lang-preedit-candidates'
$firstLeft = $c.Cells[0][0]
Assert-True "b1 打注音時中/英鍵在最左邊，第 1 個候選字在它右邊（截圖 $b1）" ($c.Count -gt 0 -and $c.Lang[0] -gt 0 -and $firstLeft -gt $c.Lang[0] + 100 -and $c.Gear[0] -eq -1) "lang=$($c.Lang -join ',') cand0=$($c.Cells[0] -join ',') expand=$($c.Expand -join ',')"
Tap-Cell 0
Assert-Equal "b2 點第 1 個候選字：$($base[0])" (Read-Field 'trial') $base[0]

# c. After choosing a character, associated words show: the 中/英 key is still there. Tap it.
Write-Host '=== c ==='
$c = Get-Cands
$c1 = Shot 'c1-assoc-words-lang'
Assert-True "c1 出現關聯詞，中/英鍵仍在最左邊（截圖 $c1）" ($c.Assoc -and $c.Lang[0] -gt 0 -and $c.Cells[0][0] -gt $c.Lang[0]) "assoc=$($c.Assoc) lang=$($c.Lang -join ',') cand0=$($c.Cells[0] -join ',')"
Tap-Lang
$m = Wait-Keys 'en-a' 'ㄋ'
Assert-True 'c2 有關聯詞時點中/英鍵：切到英文頁，輸入框文字不變' ($m.ContainsKey('en-a') -and -not $m.ContainsKey('ㄋ') -and (Read-Field 'trial') -ceq $base[0]) "text=$(Read-Field 'trial')"
Shot 'c2-english-page-lang-on-bar' | Out-Null
Tap-Lang
$m = Wait-Keys 'ㄋ' 'en-a'
Assert-True 'd1 英文頁點中/英鍵：回注音頁' ($m.ContainsKey('ㄋ') -and -not $m.ContainsKey('en-a')) ''

# c3. An unfinished Zhuyin is sent first (its first candidate), then the English page opens.
Clear-Field 'trial'
Tap-Keys $Ni
Start-Sleep -Milliseconds 600
Tap-Lang
$m = Wait-Keys 'en-a' 'ㄋ'
Assert-True "c3 組字中點中/英鍵：先送出第 1 個候選字 $($base[0])，再切到英文頁" ($m.ContainsKey('en-a') -and (Read-Field 'trial') -ceq $base[0]) "text=$(Read-Field 'trial')"

# d. Symbol page: tap 中/英 there goes to the OTHER language's letter page.
Write-Host '=== d ==='
Tap-Lang                       # English -> Zhuyin
[void](Wait-Keys 'ㄋ' 'en-a')
Tap-KeyWhenShown 'SYMBOLS'     # symbol page of Chinese
$m = Wait-Keys 'ZHUYIN' 'en-a'
Assert-True 'd2 注音頁進符號頁（回去的鍵是注音）' ($m.ContainsKey('ZHUYIN') -and $m.ContainsKey('1')) "keys=$($m.Count)"
Shot 'd2-symbols-zh-lang-on-bar' | Out-Null
Tap-Lang
$m = Wait-Keys 'en-a' 'ZHUYIN'
Assert-True 'd3 中文的符號頁點中/英鍵：切到英文字母頁（另一個語言）' ($m.ContainsKey('en-a')) "keys=$($m.Count)"
Tap-KeyWhenShown 'SYMBOLS'     # symbol page of English
$m = Wait-Keys 'ABC' 'en-a'
Assert-True 'd4 英文頁進符號頁（回去的鍵是 ABC）' ($m.ContainsKey('ABC')) "keys=$($m.Count)"
Tap-Lang
$m = Wait-Keys 'ㄋ' 'ABC'
Assert-True 'd5 英文的符號頁點中/英鍵：切到注音頁（另一個語言）' ($m.ContainsKey('ㄋ') -and -not $m.ContainsKey('en-a')) "keys=$($m.Count)"

# b3. Third candidate (after the page changes above, back on the Zhuyin page).
Clear-Field 'trial'
Tap-Keys $Ni
Start-Sleep -Milliseconds 800
Tap-Cell 2
Assert-Equal "b3 點第 3 個候選字：$($base[2])" (Read-Field 'trial') $base[2]

# e. Password field: English page, the key is dimmed and a tap does nothing.
Write-Host '=== e ==='
Focus-Field 'trial_password'
$m = Wait-Keys 'en-a'
Start-Sleep -Milliseconds 800
$c = Get-Cands
$e1 = Shot 'e1-password-lang-dimmed'
Tap-Xy $c.Lang[0] $c.Lang[1]
Start-Sleep -Milliseconds 900
$m2 = Get-KeyMap -WaitMs 800
Assert-True "e1 密碼欄：中/英鍵（變淡，截圖 $e1）點了沒反應，仍是英文頁、沒有注音鍵" ($c.Lang[0] -gt 0 -and $m2.ContainsKey('en-a') -and -not $m2.ContainsKey('ㄋ')) "lang=$($c.Lang -join ',')"

# f. The bottom row has no 中/英 key and the space key is wider.
Write-Host '=== f ==='
Open-Trial
$m = Get-KeyMap -Expect 'SPACE'
$f1 = Shot 'f1-bottom-row'
$unit = $m['。'][0] - $m['，'][0]       # comma center to period center: 0.5 + 4.25 + 0.5 = 5.25 units
$small = $m['，'][0] - $m['NUMBERS'][0]  # 123 center to comma center: 0.625 + 0.5 = 1.125 units
Assert-True "f1 最下面一列沒有 🌐 與中/英鍵，空白鍵變寬（截圖 $f1）" (-not $m.ContainsKey('LANG') -and -not $m.ContainsKey('GLOBE') -and $unit -gt $small * 4) "comma-period=$unit 123-comma=$small keys=$($m.Count)"

# h. Long press on the 中/英 key opens the input method picker (replaces the old long press on the globe key).
Write-Host '=== h ==='
Open-Trial
$c = Get-Cands
Hold-Xy $c.Lang[0] $c.Lang[1] 900
Start-Sleep -Milliseconds 900
$picker = Test-PickerShown
$h1 = Shot 'h1-long-press-ime-picker'
Assert-True "h1 長按中/英鍵：跳出輸入法選單（截圖 $h1）" $picker "picker=$picker"
Close-Picker
Open-Trial
$m = Get-KeyMap -Expect 'ㄋ'
Assert-True 'h2 放開、關掉選單後語言沒有被切換（仍是注音頁）' ($m.ContainsKey('ㄋ') -and -not $m.ContainsKey('en-a')) ''
# Password field: the key is dimmed, a tap does nothing, but a long press still opens the picker.
Focus-Field 'trial_password'
[void](Wait-Keys 'en-a')
Start-Sleep -Milliseconds 800
$c = Get-Cands
Hold-Xy $c.Lang[0] $c.Lang[1] 900
Start-Sleep -Milliseconds 900
$picker = Test-PickerShown
$h3 = Shot 'h3-password-long-press-ime-picker'
Assert-True "h3 密碼欄：長按變淡的中/英鍵也跳出輸入法選單（截圖 $h3）" $picker "picker=$picker"
Close-Picker
$m = Get-KeyMap -WaitMs 800
Assert-True 'h4 密碼欄：選單關掉後仍是英文頁' ($m.ContainsKey('en-a') -and -not $m.ContainsKey('ㄋ')) ''

# g. Landscape: no overlap.
Write-Host '=== g ==='
Invoke-Adb shell cmd window user-rotation lock 1 | Out-Null
Start-Sleep -Milliseconds 2500
Focus-Field 'trial'
[void](Get-KeyMap -Expect 'ㄋ')
Clear-Field 'trial'
Tap-Keys $Ni
Start-Sleep -Milliseconds 800
$c = Get-Cands
$g1 = Shot 'g1-landscape'
Assert-True "g1 橫向：中/英鍵在最左邊，候選字與展開鈕在它右邊、不重疊（截圖 $g1）" ($c.Count -gt 0 -and $c.Lang[0] -gt 0 -and $c.Cells[0][0] -gt $c.Lang[0] + 80 -and $c.Expand[0] -gt $c.Cells[$c.Cells.Count - 1][0]) "lang=$($c.Lang -join ',') cand0=$($c.Cells[0] -join ',') expand=$($c.Expand -join ',')"
Invoke-Adb shell cmd window user-rotation free | Out-Null
Invoke-Adb shell cmd window user-rotation lock 0 | Out-Null
Invoke-Adb shell cmd window user-rotation free | Out-Null
Start-Sleep -Milliseconds 1500

# Settings page, top part (step 1 text).
Hide-Keyboard
Invoke-Adb shell am start -n "$($script:Pkg)/.SettingsActivity" | Out-Null
Start-Sleep -Milliseconds 1200
for ($i = 0; $i -lt 3; $i++) { Invoke-Adb shell input swipe 540 500 540 1700 250 | Out-Null; Start-Sleep -Milliseconds 300 }
Shot 'settings-step1' | Out-Null
$t = Get-NodeText 'result'
Add-Result 'settings step1 screenshot saved' $true "settings-step1.png"

Add-Result 'process alive, no crash' (Test-Alive) ''
Restore-Learning
Save-Results
