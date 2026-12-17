# Emulator test run for the Zhuyin keyboard. Uses only adb, always with -s <serial> (see lib.ps1).
# Needs: the debug APK installed on the emulator, and the Kindle oracle files from
#   luajit tools/kindle-compare.lua <koreader-zhuyin dir> <out dir>      (see README)
# Usage: powershell -File tests\device\run.ps1 [-Keyboards dachen,hsu] [-TimeoutSeconds 2400]
# Output: <out dir>\result.txt, screenshots in <out dir>\shots
param(
    [string[]]$Keyboards = @('dachen', 'hsu'),
    [int]$TimeoutSeconds = 2400
)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
Start-Result "$script:Out\result.txt"

$Gboard = 'com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME'

# What to tap for each keyboard. Codes are the key codes of the engine; the oracle gives the expected candidates.
$Spec = @{
    dachen = @{
        Ni = @('ㄋ', 'ㄧ', 'ˇ'); NiCode = 'su3'; NiShown = 'ㄋㄧˇ'
        Hao = @('ㄏ', 'ㄠ', 'ˇ'); HaoCode = 'cl3'; HaoShown = 'ㄏㄠˇ'
        Many = @('ㄧ', 'ˋ'); ManyCode = 'u4'
        Many1Code = 'u'
    }
    hsu = @{
        Ni = @('n', 'e', 'f'); NiCode = 'nef'; NiShown = 'ㄋㄧˇ'
        Hao = @('h', 'w', 'f'); HaoCode = 'hwf'; HaoShown = 'ㄏㄠˇ'
        Many = @('e', 'j'); ManyCode = 'ej'
        Many1Code = 'e'
    }
}

# Open a settings-page field, wait for the keys and clear the field.
function Start-Field([string]$Id, [hashtable]$S) {
    Focus-Field $Id
    [void](Get-KeyMap -Expect $S.Ni[0])
    Clear-Field $Id
}

function Test-Keyboard([string]$Kb) {
    $S = $Spec[$Kb]
    $ni = (Get-Expected $Kb $S.NiCode)[0]
    $hao = (Get-Expected $Kb $S.HaoCode)[0]
    $many = Get-Expected $Kb $S.ManyCode
    Write-Host "=== $Kb ==="
    Clear-Log
    Use-Keyboard $Kb
    # The Hsu key face is a setting that stays: start from the default (Zhuyin shown on the keys).
    if ($Kb -eq 'hsu') { Tap-Id 'rb_hsu_zhuyin' }
    Start-Field 'trial' $S

    # 1. Type "你好" without choosing in between. The first word is sent by the second one.
    Tap-Keys $S.Ni
    Tap-Keys $S.Hao
    Start-Sleep -Milliseconds 500
    # The Zhuyin of the second word is only in the candidate bar. The editor holds the sent word.
    Assert-Equal "$Kb/1a 你好連打：第二個音開始後，第一個字已送出，注音不在輸入框" (Read-Field 'trial') $ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/1b 空白＝選第一個候選字" (Read-Field 'trial') ($ni + $hao)

    # 2. Tap the 3rd candidate.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 700
    $c = Get-Cands
    if ($c -and $c.Cells.ContainsKey(2)) {
        Tap-Xy $c.Cells[2][0] $c.Cells[2][1]
        Start-Sleep -Milliseconds 500
        Assert-Equal "$Kb/2 點第 3 個候選字" (Read-Field 'trial') ((Get-Expected $Kb $S.NiCode)[2])
    } else {
        Add-Result "$Kb/2 點第 3 個候選字" $false 'candidate cells not in the log'
    }

    # 3. Scroll the candidate bar sideways, then tap a candidate that was off screen.
    Start-Field 'trial' $S
    Tap-Keys $S.Many
    Start-Sleep -Milliseconds 700
    $c = Get-Cands
    Assert-True "$Kb/3a 候選字夠多可以滑動" ($c -and $c.Count -ge 20) "count=$($c.Count)"
    if ($c -and $c.Cells.ContainsKey(0) -and $c.Cells.ContainsKey(1)) {
        $cellW = $c.Cells[1][0] - $c.Cells[0][0]
        $y = $c.Cells[0][1]
        $target = 10
        $drag = 700
        Drag-Slow 900 (900 - $drag) $y
        Tap-Xy ($c.Cells[0][0] + $cellW * $target - $drag) $y
        Start-Sleep -Milliseconds 500
        Assert-Equal "$Kb/3b 滑動候選列後再點（第 $($target + 1) 個）" (Read-Field 'trial') $many[$target]
    } else {
        Add-Result "$Kb/3b 滑動候選列後再點" $false 'candidate cells not in the log'
    }

    # 4. Open the full page of candidates and tap one.
    Start-Field 'trial' $S
    Tap-Keys $S.Many
    Start-Sleep -Milliseconds 700
    $c = Get-Cands
    if ($c) {
        Tap-Xy $c.Expand[0] $c.Expand[1]
        Start-Sleep -Milliseconds 900
        Save-Shot "$Kb-page" | Out-Null
        $p = Get-PageInfo
        $j = 15
        $x = $p.X + ($j % $p.Cols) * $p.CellW
        $yy = $p.Y + [math]::Floor($j / $p.Cols) * $p.RowH
        Tap-Xy $x $yy
        Start-Sleep -Milliseconds 600
        Assert-Equal "$Kb/4 展開候選頁後再點（第 $($j + 1) 個）" (Read-Field 'trial') $many[$j]
    } else {
        Add-Result "$Kb/4 展開候選頁後再點" $false 'no candidate state in the log'
    }

    # 5. Backspace while composing, then with nothing composing.
    Start-Field 'trial' $S
    # Many = a reading with a tone and a shorter code (the first key alone) that both have candidates.
    Tap-Keys $S.Many
    Start-Sleep -Milliseconds 600
    $c = Get-Cands
    $n2 = (Get-Expected $Kb $S.ManyCode).Count
    Assert-True "$Kb/5a 組字中：兩個鍵的候選字數與 Kindle 版相同（$n2）" ($c.Count -eq $n2 -and $n2 -gt 10) "count=$($c.Count) expected=$n2"
    Tap-Key 'BACKSPACE'
    Start-Sleep -Milliseconds 600
    $c = Get-Cands
    $n1 = (Get-Expected $Kb $S.Many1Code).Count
    Assert-True "$Kb/5b 組字中退格：刪掉最後一個鍵，候選字回到一個鍵的（$n1）" ($c.Count -eq $n1 -and $n1 -gt 10 -and $n1 -ne $n2) "count=$($c.Count) expected=$n1"
    Assert-Equal "$Kb/5c 退格沒有動到輸入框" (Read-Field 'trial') ''
    Tap-Key 'BACKSPACE'
    Start-Sleep -Milliseconds 600
    $c = Get-Cands
    Assert-Equal "$Kb/5d 組字退完：候選列清空" $c.Count 0
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/5e 沒有在組字時，空白鍵輸入空白" (Read-Field 'trial') ' '
    Tap-Key 'BACKSPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/5f 沒有組字時退格：刪掉前一個字元" (Read-Field 'trial') ''
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Tap-Key 'BACKSPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/5g 剛選好的字也能退格刪掉" (Read-Field 'trial') ''

    # 6. Switch to another field in the middle of a composition.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 400
    Invoke-Adb shell input keyevent KEYCODE_TAB | Out-Null
    Start-Sleep -Milliseconds 1200
    Assert-Equal "$Kb/6a 組字到一半切到別的輸入框：舊框沒有殘字" (Read-Field 'trial') $ni
    Assert-True "$Kb/6b 切換輸入框後沒有當掉" (Test-Alive) ''
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/6c 新輸入框從空的組字區開始" (Read-Field 'trial_search') $ni

    # 6d. Move the cursor in the middle of a composition.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Tap-Keys $S.Hao
    Tap-Key 'SPACE'
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 400
    $n = Find-Node (Get-Ui) 'trial'
    if ($n) {
        $b = [regex]::Match($n.bounds, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]')
        Tap-Xy ([int]$b.Groups[1].Value + 8) ([int](([int]$b.Groups[2].Value + [int]$b.Groups[4].Value) / 2))
        Start-Sleep -Milliseconds 900
        Assert-Equal "$Kb/6d 組字中移動游標：未選字的組字被丟棄" (Read-Field 'trial') ($ni + $hao)
        Tap-Keys $S.Hao
        Tap-Key 'SPACE'
        Start-Sleep -Milliseconds 500
        Assert-Equal "$Kb/6e 移動游標後在游標處繼續輸入" (Read-Field 'trial') ($hao + $ni + $hao)
    } else {
        Add-Result "$Kb/6d 組字中移動游標" $false 'trial field not on screen'
    }

    # 7. Symbol page: digits, comma, period. Long press on the comma key.
    Start-Field 'trial' $S
    Tap-Key 'SYMBOLS'
    Tap-KeyWhenShown '1'
    Tap-Key '，'
    Tap-Key '.'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/7a 符號頁輸入數字、逗號、句號" (Read-Field 'trial') '1，.'
    Tap-KeyWhenShown 'ZHUYIN'
    [void](Get-KeyMap -Expect $S.Ni[0])
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/7b 回到注音頁後可以組字" (Read-Field 'trial') ('1，.' + $ni)
    $map = Get-KeyMap
    Hold-Xy $map['，'][0] $map['，'][1] 800
    Assert-Equal "$Kb/7c 長按逗號輸入「；」" (Read-Field 'trial') ('1，.' + $ni + '；')

    # 8. Globe key: switch to Gboard and come back.
    Set-Ime $Gboard
    Set-Ime $script:Ime
    Start-Field 'trial' $S
    Tap-Key 'GLOBE'
    Start-Sleep -Milliseconds 1500
    $cur = Get-CurrentIme
    Assert-True "$Kb/8a 🌐 切到另一個輸入法" ($cur -like '*latin*') "current=$cur"
    Save-Shot "$Kb-after-globe" | Out-Null
    Set-Ime $script:Ime
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/8b 切回來後可以打字" (Read-Field 'trial') $ni

    # 9. Password, search and number fields.
    Focus-Field 'trial_password'
    $map = Get-KeyMap -Expect 'ZHUYIN'
    Assert-True "$Kb/9a 密碼框：直接開符號頁、停用組字" ($map.ContainsKey('ZHUYIN') -and -not $map.ContainsKey($S.Ni[0])) "keys=$($map.Count)"
    Tap-Key '1'
    Tap-Key '2'
    Tap-Key 'ZHUYIN'
    Start-Sleep -Milliseconds 800
    $map = Get-KeyMap
    Assert-True "$Kb/9b 密碼框：按「ㄅㄆ」沒有反應" (-not $map.ContainsKey($S.Ni[0])) ''
    $pw = Read-Field 'trial_password'
    Assert-Equal "$Kb/9c 密碼框收到 2 個字元" $pw.Length 2
    Save-Shot "$Kb-password" | Out-Null

    Focus-Field 'trial_number'
    $map = Get-KeyMap -Expect 'ZHUYIN'
    # The number page: it has the key 0, but no "123" key and no full-width comma (those are on the other pages).
    Assert-True "$Kb/9d 數字框：直接開數字版面" ($map.ContainsKey('ZHUYIN') -and $map.ContainsKey('0') -and -not $map.ContainsKey('NUMBERS') -and -not $map.ContainsKey('，')) "keys=$($map.Count)"
    Save-Shot "$Kb-numberfield" | Out-Null
    Tap-Key '7'
    Assert-Equal "$Kb/9e 數字框收到數字" (Read-Field 'trial_number') '7'

    Focus-Field 'trial_search'
    [void](Get-KeyMap -Expect $S.Ni[0])
    Clear-Field 'trial_search'
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 400
    Save-Shot "$Kb-search" | Out-Null
    Tap-Key 'ENTER'
    Start-Sleep -Milliseconds 500
    Assert-Equal "$Kb/9f 搜尋框：組字中按 Enter 先送出字" (Read-Field 'trial_search') $ni
    Assert-Equal "$Kb/9g 搜尋框：這一下還沒有執行搜尋" (Read-Field 'result') 'Enter 動作：無'
    Tap-Key 'ENTER'
    Start-Sleep -Milliseconds 600
    Assert-Equal "$Kb/9h 搜尋框：Enter 執行搜尋動作（3）" (Read-Field 'result') 'Enter 動作：3'

    # 12. The "123" key and the number page.
    Start-Field 'trial' $S
    Tap-Key 'NUMBERS'
    [void](Get-KeyMap -Expect '0')
    Tap-Keys @('1', '2', '.', '5')
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/12a 按「123」進數字版面，輸入 12.5" (Read-Field 'trial') '12.5'
    Save-Shot "$Kb-numbers" | Out-Null
    Tap-Key 'ZHUYIN'
    [void](Get-KeyMap -Expect $S.Ni[0])
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/12b 數字版面按「注音」回注音頁，可以打字" (Read-Field 'trial') ('12.5' + $ni)

    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'NUMBERS'
    [void](Get-KeyMap -Expect '0')
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/12c 組字中按「123」：先送出第一個候選字" (Read-Field 'trial') $ni
    Assert-Equal "$Kb/12d 組字中按「123」後候選列清空" (Get-Cands).Count 0

    $map = Get-KeyMap -Expect '0'
    Hold-Xy $map['-'][0] $map['-'][1] 800
    Assert-Equal "$Kb/12e 數字版面長按「-」得到「+」" (Read-Field 'trial') ($ni + '+')
    Tap-Key 'SYMBOLS'
    $map = Get-KeyMap -Expect 'NUMBERS'
    Assert-True "$Kb/12f 數字版面的「符號」鍵到符號頁（有「123」鍵）" ($map.ContainsKey('NUMBERS') -and $map.ContainsKey('ZHUYIN') -and $map.ContainsKey('，')) "keys=$($map.Count)"
    Save-Shot "$Kb-symbols" | Out-Null
    Tap-Key 'NUMBERS'
    $map = Get-KeyMap -Expect '0'
    Assert-True "$Kb/12g 符號頁的「123」鍵到數字版面" ($map.ContainsKey('0') -and -not $map.ContainsKey('NUMBERS')) "keys=$($map.Count)"
    Tap-Key 'ZHUYIN'
    [void](Get-KeyMap -Expect $S.Ni[0])
    Save-Shot "$Kb-keys" | Out-Null

    # 10. Dark mode and landscape screenshots.
    Invoke-Adb shell cmd uimode night yes | Out-Null
    Start-Sleep -Milliseconds 1500
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 600
    Save-Shot "$Kb-dark" | Out-Null
    Invoke-Adb shell cmd uimode night no | Out-Null
    Start-Sleep -Milliseconds 1500

    Invoke-Adb shell settings put system accelerometer_rotation 0 | Out-Null
    Invoke-Adb shell settings put system user_rotation 1 | Out-Null
    Start-Sleep -Milliseconds 2500
    Hide-Keyboard
    $shot = $false
    for ($i = 0; $i -lt 6 -and -not $shot; $i++) {
        $n = Find-Node (Get-Ui) 'trial'
        if ($n) {
            $cc = Get-Center $n
            Tap-Xy $cc[0] $cc[1]
            $shot = $true
        } else {
            Invoke-Adb shell input swipe 540 900 540 300 300 | Out-Null
            Start-Sleep -Milliseconds 600
        }
    }
    if ($shot) {
        Start-Sleep -Milliseconds 1200
        $map = Get-KeyMap -Expect $S.Ni[0]
        Tap-Keys $S.Ni
        Start-Sleep -Milliseconds 700
        Save-Shot "$Kb-landscape" | Out-Null
        Assert-True "$Kb/10 橫向：鍵盤顯示並可輸入" ($map.ContainsKey($S.Ni[0])) "keys=$($map.Count)"
    } else {
        Add-Result "$Kb/10 橫向" $false 'trial field not found in landscape'
    }
    Invoke-Adb shell settings put system user_rotation 0 | Out-Null
    Invoke-Adb shell settings put system accelerometer_rotation 1 | Out-Null
    Start-Sleep -Milliseconds 2000

    # 11. A field in another app (the search box of the system settings).
    Hide-Keyboard
    Invoke-Adb shell am start -a android.settings.APP_SEARCH_SETTINGS | Out-Null
    Start-Sleep -Milliseconds 2500
    $ui = Get-Ui
    $edit = $ui.SelectSingleNode("//node[@class='android.widget.EditText']")
    if ($edit) {
        $cc = Get-Center $edit
        Tap-Xy $cc[0] $cc[1]
        Start-Sleep -Milliseconds 1500
        [void](Get-KeyMap -Expect $S.Ni[0])
        Clear-Field 'other'
        Tap-Keys $S.Ni
        Tap-Key 'SPACE'
        Start-Sleep -Milliseconds 700
        $edit2 = (Get-Ui).SelectSingleNode("//node[@class='android.widget.EditText']")
        Assert-Equal "$Kb/11a 另一個 App 的輸入框打字" $edit2.text $ni
        Tap-Keys $S.Ni
        Start-Sleep -Milliseconds 400
        Save-Shot "$Kb-other-app" | Out-Null
        Invoke-Adb shell input keyevent KEYCODE_HOME | Out-Null
        Start-Sleep -Milliseconds 1000
        Assert-True "$Kb/11b 另一個 App 組字到一半離開沒有當掉" (Test-Alive) ''
        Invoke-Adb shell am start -a android.settings.APP_SEARCH_SETTINGS | Out-Null
        Start-Sleep -Milliseconds 2000
        $edit3 = (Get-Ui).SelectSingleNode("//node[@class='android.widget.EditText']")
        Assert-Equal "$Kb/11c 離開再回來：輸入框沒有殘字" $edit3.text $ni
        Invoke-Adb shell input keyevent KEYCODE_HOME | Out-Null
    } else {
        Add-Result "$Kb/11 另一個 App 的輸入框" $false 'no EditText in the settings search'
    }
}

# The "Hsu key face" setting: letters only. The setting takes effect when the keyboard opens next
# (the page is not restarted after the choice).
function Test-HsuLetters {
    $S = $Spec['hsu']
    $ni = (Get-Expected 'hsu' $S.NiCode)[0]
    $hao = (Get-Expected 'hsu' $S.HaoCode)[0]
    Write-Host '=== hsu letters ==='
    Clear-Log
    Use-Keyboard 'dachen'
    $n = Find-Node (Get-Ui) 'rb_hsu_letters'
    Assert-True 'hsu-letters/0a 選大千時「許氏鍵面顯示」停用' ($n -and $n.enabled -eq 'false') "enabled=$($n.enabled)"
    Use-Keyboard 'hsu'
    $n = Find-Node (Get-Ui) 'rb_hsu_letters'
    Assert-True 'hsu-letters/0b 選許氏時「許氏鍵面顯示」可用' ($n -and $n.enabled -eq 'true') "enabled=$($n.enabled)"
    Tap-Id 'rb_hsu_letters'
    Start-Field 'trial' $S
    Save-Shot 'hsu-letters' | Out-Null

    Tap-Keys $S.Ni
    Tap-Keys $S.Hao
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 500
    Assert-Equal 'hsu-letters/1 只顯示字母：打「你好」' (Read-Field 'trial') ($ni + $hao)

    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 700
    $c = Get-Cands
    Assert-True 'hsu-letters/2a 候選列照常顯示（候選字數與 Kindle 版相同）' ($c -and $c.Count -eq (Get-Expected 'hsu' $S.NiCode).Count) "count=$($c.Count)"
    if ($c -and $c.Cells.ContainsKey(2)) {
        Tap-Xy $c.Cells[2][0] $c.Cells[2][1]
        Start-Sleep -Milliseconds 500
        Assert-Equal 'hsu-letters/2b 只顯示字母：點第 3 個候選字' (Read-Field 'trial') ((Get-Expected 'hsu' $S.NiCode)[2])
    } else {
        Add-Result 'hsu-letters/2b 點候選字' $false 'candidate cells not in the log'
    }

    # Back to the Zhuyin face: the next open of the keyboard shows it.
    Use-Keyboard 'hsu'
    Tap-Id 'rb_hsu_zhuyin'
    Start-Field 'trial' $S
    Save-Shot 'hsu-zhuyin-again' | Out-Null
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal 'hsu-letters/3 切回注音符號後可以打字' (Read-Field 'trial') $ni
}

try {
    foreach ($kb in $Keyboards) {
        try {
            Test-Keyboard $kb
        } catch {
            Add-Result "$kb/ERROR 測試中斷" $false $_.Exception.Message
        }
    }
    if ($Keyboards -contains 'hsu') {
        try {
            Test-HsuLetters
        } catch {
            Add-Result 'hsu-letters/ERROR 測試中斷' $false $_.Exception.Message
        }
    }
} finally {
    Invoke-Adb shell cmd uimode night no | Out-Null
    Invoke-Adb shell settings put system user_rotation 0 | Out-Null
    Invoke-Adb shell settings put system accelerometer_rotation 1 | Out-Null
    $pass = @($script:Results | Where-Object { $_ -like 'PASS*' }).Count
    $fail = @($script:Results | Where-Object { $_ -like 'FAIL*' }).Count
    [void]$script:Results.Add("TOTAL pass=$pass fail=$fail")
    Save-Results
    Write-Host "TOTAL pass=$pass fail=$fail"
}
