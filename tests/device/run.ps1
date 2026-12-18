# Emulator test run for the Zhuyin keyboard. Uses only adb, always with -s <serial> (see lib.ps1).
# Needs: the debug APK installed on the emulator, and the Kindle oracle files from
#   luajit tools/kindle-compare.lua <koreader-zhuyin dir> <out dir>      (see README)
# Usage: powershell -File tests\device\run.ps1 [-Keyboards dachen,hsu] [-TimeoutSeconds 3600] [-AssocOnly]
# Output: <out dir>\result.txt, screenshots in <out dir>\shots
# The run switches off the learning of chosen characters and deletes its counts, and puts the setting back at the end.
param(
    [string[]]$Keyboards = @('dachen', 'hsu'),
    [int]$TimeoutSeconds = 3600,
    [switch]$AssocOnly, # only the associated-words tests and the measurement (a quick run)
    [switch]$GearOnly   # only the gear tests (0.3.1)
)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
Start-Result "$script:Out\result.txt"

# What to tap for each keyboard. Codes are the key codes of the engine; the oracle gives the expected candidates.
$Spec = @{
    dachen = @{
        Ni = @('ㄋ', 'ㄧ', 'ˇ'); NiCode = 'su3'; NiShown = 'ㄋㄧˇ'
        Hao = @('ㄏ', 'ㄠ', 'ˇ'); HaoCode = 'cl3'; HaoShown = 'ㄏㄠˇ'
        Many = @('ㄧ', 'ˋ'); ManyCode = 'u4'
        Many1Code = 'u'
        Jin = @('ㄐ', 'ㄧ', 'ㄣ'); JinCode = 'rup'
        Tian = @('ㄊ', 'ㄧ', 'ㄢ'); TianCode = 'wu0'
    }
    hsu = @{
        Ni = @('n', 'e', 'f'); NiCode = 'nef'; NiShown = 'ㄋㄧˇ'
        Hao = @('h', 'w', 'f'); HaoCode = 'hwf'; HaoShown = 'ㄏㄠˇ'
        Many = @('e', 'j'); ManyCode = 'ej'
        Many1Code = 'e'
        Jin = @('j', 'e', 'n'); JinCode = 'jen'
        Tian = @('t', 'e', 'm'); TianCode = 'tem'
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
        # New in 0.3.0: a tap on any character closes the page (after a character comes the list of associated
        # words, so the list is not empty and the page would stay open).
        Start-Sleep -Milliseconds 400
        Assert-True "$Kb/4b 點選候選字之後展開頁收起（log 的 page open=0）" ((Get-PageOpen) -eq $false) "open=$(Get-PageOpen)"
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

    # 8. Long press on the 中/英 key (candidate bar): the input method picker opens. (There is no globe key any more.)
    Start-Field 'trial' $S
    $c = Get-Cands
    $lang0 = (Get-KeyMap).ContainsKey($S.Ni[0])
    Hold-Xy $c.Lang[0] $c.Lang[1] 900
    Start-Sleep -Milliseconds 900
    $picker = Test-PickerShown
    Assert-True "$Kb/8a 長按中/英鍵：跳出輸入法選單" $picker "picker=$picker"
    Save-Shot "$Kb-ime-picker" | Out-Null
    Close-Picker
    Start-Field 'trial' $S
    $map = Get-KeyMap -Expect $S.Ni[0]
    Assert-True "$Kb/8b 選單關掉後語言沒有被切換（仍是注音頁）" ($lang0 -and $map.ContainsKey($S.Ni[0])) "before=$lang0"
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 400
    Assert-Equal "$Kb/8c 之後可以打字" (Read-Field 'trial') $ni

    # 9. Password, search and number fields.
    Focus-Field 'trial_password'
    $map = Get-KeyMap -Expect 'en-a'
    $c = Get-Cands
    Assert-True "$Kb/9a 密碼框：直接開英文頁、停用組字；候選列最左邊有中英鍵（log 的 lang 座標）" ($map.ContainsKey('en-a') -and -not $map.ContainsKey('LANG') -and $c -and $c.Lang[0] -gt 0 -and -not $map.ContainsKey($S.Ni[0])) "keys=$($map.Count) lang=$($c.Lang -join ',')"
    Tap-Key 'en-a'
    Tap-Key 'en-b'
    Tap-Xy $c.Lang[0] $c.Lang[1] # the 中/英 key on the candidate bar (dimmed here: no reaction)
    Start-Sleep -Milliseconds 800
    $map = Get-KeyMap
    Assert-True "$Kb/9b 密碼框：按「中英」沒有反應" ($map.ContainsKey('en-a') -and -not $map.ContainsKey($S.Ni[0])) ''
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

# ---- Associated words (0.3.0) ----

# Wait until the bar shows associated words (-Want $true) or nothing (-Want $false). Returns the last state read.
function Wait-Assoc([bool]$Want, [int]$WaitMs = 3000) {
    $deadline = (Get-Date).AddMilliseconds($WaitMs)
    do {
        $c = Get-Cands -WaitMs 500
        if ($c) {
            if ($Want -and $c.Count -gt 0 -and $c.Assoc) { return $c }
            if (-not $Want -and $c.Count -eq 0) { return $c }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return (Get-Cands -WaitMs 500)
}

# Make the "show associated words" box on the settings page checked or not. Returns the state read back.
function Set-AssocSetting([bool]$On) {
    $n = Find-Node (Get-Ui) 'cb_assoc'
    if (-not $n) { throw 'cb_assoc not on screen' }
    if (($n.checked -eq 'true') -ne $On) { Tap-Id 'cb_assoc' }
    $n = Find-Node (Get-Ui) 'cb_assoc'
    return ($n.checked -eq 'true')
}

# Tap a list of screen points one after the other in one adb shell call (no pause in between).
function Send-Taps([object[]]$Points) {
    $lines = foreach ($p in $Points) { "input tap $($p[0]) $($p[1])" }
    $f = "$script:Out\assoc-fast.sh"
    [System.IO.File]::WriteAllText($f, (($lines -join "`n") + "`n"), (New-Object System.Text.UTF8Encoding($false)))
    Invoke-Adb push $f /data/local/tmp/assoc-fast.sh | Out-Null
    Invoke-Adb shell sh /data/local/tmp/assoc-fast.sh | Out-Null
}

# Tap the first associated word [Count] times, slowly. Returns the texts of the field after each tap.
$script:AssocThree = ''
function Tap-FirstWord([int]$Count) {
    $texts = @()
    for ($i = 0; $i -lt $Count; $i++) {
        $c = Wait-Assoc $true
        if (-not ($c -and $c.Cells.ContainsKey(0))) { throw 'no associated word to tap' }
        Tap-Xy $c.Cells[0][0] $c.Cells[0][1]
        Start-Sleep -Milliseconds 500
        $texts += (Read-Field 'trial')
    }
    return ,$texts
}

function Test-Assoc([string]$Kb) {
    $S = $Spec[$Kb]
    $ni = (Get-Expected $Kb $S.NiCode)[0]
    $hao = (Get-Expected $Kb $S.HaoCode)[0]
    $jin = (Get-Expected $Kb $S.JinCode)[0]
    $tian = (Get-Expected $Kb $S.TianCode)[0]
    $exp = Get-AssocExpected $ni   # the words that follow the one character 你 (from assoc.txt, same rules)
    Write-Host "=== $Kb assoc (expected after 你: $($exp.Count) words) ==="
    Assert-True "$Kb/A0a assoc.txt 在「你」之後有關聯詞（測試的標準答案）" ($exp.Count -ge 6 -and $exp[0] -ceq '們') "count=$($exp.Count)"
    Clear-Log
    Use-Keyboard $Kb
    if ($Kb -eq 'hsu') { Tap-Id 'rb_hsu_zhuyin' }
    $on = Set-AssocSetting $true
    Assert-True "$Kb/A0b 設定頁「顯示關聯詞」開啟" $on ''
    Save-Shot "$Kb-settings-assoc" | Out-Null

    # 1. Type a character with Space: the bar shows words. Tap the first one.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 500
    $c = Wait-Assoc $true
    Assert-True "$Kb/A1a 打「ㄋㄧˇ」按空白：候選列是關聯詞" ($c -and $c.Count -gt 0 -and $c.Assoc) "count=$($c.Count) assoc=$($c.Assoc)"
    Save-Shot "$Kb-assoc-bar" | Out-Null
    if ($c -and $c.Cells.ContainsKey(0)) {
        Tap-Xy $c.Cells[0][0] $c.Cells[0][1]
        Start-Sleep -Milliseconds 600
        Assert-Equal "$Kb/A1b 點第一個關聯詞：輸入框是「你們」" (Read-Field 'trial') ($ni + $exp[0])
        $c = Wait-Assoc $true
        Assert-True "$Kb/A1c 點了關聯詞之後，候選列仍有關聯詞" ($c -and $c.Count -gt 0 -and $c.Assoc) "count=$($c.Count)"
    } else {
        Add-Result "$Kb/A1b 點第一個關聯詞" $false 'candidate cells not in the log'
    }

    # 2. Tap the first word three times, then type a Zhuyin at once. Slow run first (reads the text each time),
    #    then the same without pauses: the result must be the same, with no lost character.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    $c0 = Wait-Assoc $true
    $y0 = $c0.Cells[0][1] # row of the bar
    $texts = Tap-FirstWord 3
    $three = $texts[2]
    $grows = ($texts[0].StartsWith($ni) -and $texts[1].StartsWith($texts[0]) -and $texts[2].StartsWith($texts[1]) -and $texts[1].Length -gt $texts[0].Length -and $texts[2].Length -gt $texts[1].Length)
    Assert-True "$Kb/A2a 連點三次關聯詞（慢）：每次都接在後面，前面的字不變" $grows "len=$($texts[0].Length),$($texts[1].Length),$($texts[2].Length)"
    $script:AssocThree = $three
    Start-Field 'trial' $S
    $map = Get-KeyMap
    # The first cell is right of the 中/英 key (0.5.0; x = 40 px used to be inside the first cell and now toggles the
    # language). Its center comes from the log ("cand 0 x y"), the same place for all three taps (the words change, the cell stays).
    $x0 = [int]$c0.Cells[0][0]
    $fast = @()
    foreach ($n in $S.Ni) { $fast += ,$map[$n] }
    $fast += ,$map['SPACE']
    for ($i = 0; $i -lt 3; $i++) { $fast += ,@($x0, $y0) }
    foreach ($n in $S.Hao) { $fast += ,$map[$n] }
    $fast += ,$map['SPACE']
    Send-Taps $fast
    Start-Sleep -Milliseconds 1000
    Assert-Equal "$Kb/A2b 連點三次關聯詞後馬上打注音（同一個 shell，沒有等待）：沒有掉字" (Read-Field 'trial') ($three + $hao)

    # 3. Space while words show: a space is typed and the words are gone.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    [void](Wait-Assoc $true)
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 500
    Assert-Equal "$Kb/A3a 有關聯詞時按空白：輸入一個空白，沒有選到關聯詞" (Read-Field 'trial') ($ni + ' ')
    $c = Wait-Assoc $false
    Assert-Equal "$Kb/A3b 按空白之後關聯詞消失" $c.Count 0

    # 4. Backspace while words show.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    [void](Wait-Assoc $true)
    Tap-Key 'BACKSPACE'
    Start-Sleep -Milliseconds 500
    Assert-Equal "$Kb/A4a 有關聯詞時按退格：刪掉一個字" (Read-Field 'trial') ''
    $c = Wait-Assoc $false
    Assert-Equal "$Kb/A4b 退格之後關聯詞消失" $c.Count 0

    # 5. 今, then 天 without choosing in between (auto send). While 天 is composed the bar shows characters.
    Start-Field 'trial' $S
    Tap-Keys $S.Jin
    Tap-Keys $S.Tian
    Start-Sleep -Milliseconds 600
    $c = Get-Cands
    Assert-True "$Kb/A5a 自動送出後馬上又在組字：先顯示候選字，不是關聯詞" ($c -and $c.Count -gt 0 -and -not $c.Assoc) "count=$($c.Count) assoc=$($c.Assoc)"
    Assert-Equal "$Kb/A5b 連打「今」「天」：輸入框是「今」" (Read-Field 'trial') $jin
    Tap-Key 'SPACE'
    $c = Wait-Assoc $true
    if ($c -and $c.Cells.ContainsKey(0)) {
        Tap-Xy $c.Cells[0][0] $c.Cells[0][1]
        Start-Sleep -Milliseconds 600
        Assert-Equal "$Kb/A5c 「天」送出後第一個關聯詞是「的」（點下去得「今天的」）" (Read-Field 'trial') ($jin + $tian + '的')
    } else {
        Add-Result "$Kb/A5c 今天的" $false 'no associated words after the second character'
    }

    # 6. Backspace the Zhuyin to nothing: the words come back.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    [void](Wait-Assoc $true)
    Tap-Keys @($S.Hao[0])
    Start-Sleep -Milliseconds 500
    $c = Get-Cands
    Assert-True "$Kb/A6a 開始組字：候選列換成候選字" ($c -and $c.Count -gt 0 -and -not $c.Assoc) "count=$($c.Count) assoc=$($c.Assoc)"
    Tap-Key 'BACKSPACE'
    $c = Wait-Assoc $true
    Assert-True "$Kb/A6b 組字中退格到空：關聯詞回來" ($c -and $c.Count -gt 0 -and $c.Assoc) "count=$($c.Count) assoc=$($c.Assoc)"
    Assert-Equal "$Kb/A6c 退格沒有動到輸入框" (Read-Field 'trial') $ni
    if ($c -and $c.Cells.ContainsKey(0)) {
        Tap-Xy $c.Cells[0][0] $c.Cells[0][1]
        Start-Sleep -Milliseconds 600
        Assert-Equal "$Kb/A6d 點回來的第一個關聯詞正確" (Read-Field 'trial') ($ni + $exp[0])
    }

    # 7. The full page: words of different widths. Tap the 3rd item of the first row, then the first item of the 2nd row.
    foreach ($which in @('row1col3', 'row2col1')) {
        Start-Field 'trial' $S
        Tap-Keys $S.Ni
        Tap-Key 'SPACE'
        $c = Wait-Assoc $true
        if (-not $c) { Add-Result "$Kb/A7 展開頁（$which）" $false 'no state'; continue }
        Tap-Xy $c.Expand[0] $c.Expand[1]
        Start-Sleep -Milliseconds 900
        Assert-True "$Kb/A7a 展開頁開啟（$which）" ((Get-PageOpen) -eq $true) ''
        $items = Get-PageItems
        if ($which -eq 'row1col3') { Save-Shot "$Kb-assoc-page" | Out-Null }
        if ($items.Count -lt 8) { Add-Result "$Kb/A7b 展開頁項目座標（$which）" $false "items=$($items.Count)"; continue }
        $y0 = $items[0][1]
        $second = -1
        foreach ($i in ($items.Keys | Sort-Object)) { if ($items[$i][1] -gt $y0 + 20) { $second = $i; break } }
        $wide = @($items.Keys | Where-Object { $items[$_][2] -gt 1 }).Count
        $target = if ($which -eq 'row1col3') { 2 } else { $second }
        Assert-True "$Kb/A7b 展開頁：有不同寬度的詞（寬的 $wide 個），第二列從第 $($second + 1) 個開始" ($wide -gt 0 -and $second -gt 2 -and $target -ge 0) "items=$($items.Count)"
        if ($target -lt 0) { continue }
        Tap-Xy $items[$target][0] $items[$target][1]
        Start-Sleep -Milliseconds 700
        Assert-Equal "$Kb/A7c 展開頁點第 $($target + 1) 個詞（$which）：輸入框讀回正確" (Read-Field 'trial') ($ni + $exp[$target])
        Assert-True "$Kb/A7d 點選之後展開頁收起（$which）" ((Get-PageOpen) -eq $false) ''
        # The keys are back: a tap on the first Zhuyin key starts a composition (it would hit the page otherwise).
        Tap-Keys @($S.Ni[0])
        Start-Sleep -Milliseconds 500
        $c2 = Get-Cands
        Assert-True "$Kb/A7e 鍵盤回來：點注音鍵開始組字（$which）" ($c2 -and $c2.Count -gt 0 -and -not $c2.Assoc) "count=$($c2.Count) assoc=$($c2.Assoc)"
        if ($which -eq 'row1col3') { Save-Shot "$Kb-assoc-after-page" | Out-Null }
    }

    # 8. The cursor moves, the field changes: the words go.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    [void](Wait-Assoc $true)
    $n = Find-Node (Get-Ui) 'trial'
    if ($n) {
        $b = [regex]::Match($n.bounds, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]')
        Tap-Xy ([int]$b.Groups[1].Value + 8) ([int](([int]$b.Groups[2].Value + [int]$b.Groups[4].Value) / 2))
        Start-Sleep -Milliseconds 900
        $c = Wait-Assoc $false
        Assert-Equal "$Kb/A8a 移動游標：關聯詞消失" $c.Count 0
        Tap-Keys $S.Hao
        Tap-Key 'SPACE'
        Start-Sleep -Milliseconds 500
        Assert-Equal "$Kb/A8b 移動游標後從游標處繼續輸入" (Read-Field 'trial') ($hao + $ni)
    } else {
        Add-Result "$Kb/A8a 移動游標" $false 'trial field not on screen'
    }
    foreach ($f in @('trial_search', 'trial_password', 'trial_number')) {
        Start-Field 'trial' $S
        Tap-Keys $S.Ni
        Tap-Key 'SPACE'
        $before = Wait-Assoc $true
        Focus-Field $f
        Start-Sleep -Milliseconds 1200
        $c = Get-Cands
        Assert-True "$Kb/A8c 換到 $f：關聯詞消失（換之前有 $($before.Count) 個）" ($before.Assoc -and $c -and $c.Count -eq 0) "after=$($c.Count)"
    }

    # 9. Punctuation, Enter and "123" end the words.
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    [void](Wait-Assoc $true)
    Tap-Key '，'
    Start-Sleep -Milliseconds 500
    Assert-Equal "$Kb/A9a 有關聯詞時按「，」：輸入逗號" (Read-Field 'trial') ($ni + '，')
    $c = Wait-Assoc $false
    Assert-Equal "$Kb/A9b 標點之後關聯詞消失" $c.Count 0

    Focus-Field 'trial_search'
    [void](Get-KeyMap -Expect $S.Ni[0])
    Clear-Field 'trial_search'
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    [void](Wait-Assoc $true)
    Tap-Key 'ENTER'
    Start-Sleep -Milliseconds 600
    $c = Wait-Assoc $false
    Assert-Equal "$Kb/A9c 搜尋框有關聯詞時按 Enter：關聯詞消失" $c.Count 0
    Assert-Equal "$Kb/A9d 搜尋框的 Enter 執行搜尋動作（3）" (Read-Field 'result') 'Enter 動作：3'

    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    [void](Wait-Assoc $true)
    Tap-Key 'NUMBERS'
    Start-Sleep -Milliseconds 600
    $c = Wait-Assoc $false
    Assert-Equal "$Kb/A9e 按「123」：關聯詞消失" $c.Count 0
    Tap-KeyWhenShown 'ZHUYIN'

    # 10. The editor restarts the connection after each text change: three taps, same result, words still there.
    Start-Settings $Kb -Restart
    if ($Kb -eq 'hsu') { Tap-Id 'rb_hsu_zhuyin' }
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    $texts = Tap-FirstWord 3
    Assert-Equal "$Kb/A10a restartInput 開啟：連點三次關聯詞，內容與沒有重設時相同" $texts[2] $script:AssocThree
    $c = Wait-Assoc $true
    Assert-True "$Kb/A10b restartInput 開啟：關聯詞仍在" ($c -and $c.Count -gt 0 -and $c.Assoc) "count=$($c.Count)"
    $restarts = @(Get-LogLines | Where-Object { $_ -match 'startInput restarting=true' }).Count
    Assert-True "$Kb/A10c 確實有重設輸入框（restarting=true 的次數）" ($restarts -ge 3) "restarts=$restarts"

    # 11. The setting off: no words after a character. Back on: they return.
    Use-Keyboard $Kb
    if ($Kb -eq 'hsu') { Tap-Id 'rb_hsu_zhuyin' }
    $off = Set-AssocSetting $false
    Assert-True "$Kb/A11a 關掉「顯示關聯詞」" (-not $off) ''
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 800
    $c = Get-Cands
    Assert-Equal "$Kb/A11b 設定關閉：選字後候選列是空的" $c.Count 0
    Assert-Equal "$Kb/A11c 設定關閉：字照常送出" (Read-Field 'trial') $ni
    Save-Shot "$Kb-assoc-off" | Out-Null
    Use-Keyboard $Kb
    if ($Kb -eq 'hsu') { Tap-Id 'rb_hsu_zhuyin' }
    $on = Set-AssocSetting $true
    Assert-True "$Kb/A11d 再打開「顯示關聯詞」" $on ''
    Start-Field 'trial' $S
    Tap-Keys $S.Ni
    Tap-Key 'SPACE'
    $c = Wait-Assoc $true
    Assert-True "$Kb/A11e 設定打開：關聯詞恢復" ($c -and $c.Count -gt 0 -and $c.Assoc) "count=$($c.Count)"

    # 12. A web page in Chrome: 你, tap the first word, then 好.
    Hide-Keyboard
    Set-Ime $script:Ime
    $url = 'data:text/html,%3Cinput%20id=a%20style=font-size:40px;width:90%25%3E%3Cbr%3E%3Ctextarea%20id=b%20style=font-size:40px%3E%3C/textarea%3E'
    Invoke-Adb shell am force-stop com.android.chrome | Out-Null
    Invoke-Adb shell "am start -a android.intent.action.VIEW -d '$url' -n com.android.chrome/com.google.android.apps.chrome.Main" | Out-Null
    Start-Sleep -Milliseconds 5000
    $in = $null
    for ($try = 0; $try -lt 4 -and -not $in; $try++) {
        $in = (Get-Ui).SelectSingleNode("//node[@resource-id='a']")
        if (-not $in) { Start-Sleep -Milliseconds 2500 }
    }
    if (-not $in) {
        Save-Shot "$Kb-assoc-chrome-notfound" | Out-Null
        Add-Result "$Kb/A12 Chrome 網頁輸入框" $false 'the page input was not found (Chrome first-run page?)'
    } else {
        $cc = Get-Center $in
        Tap-Xy $cc[0] $cc[1]
        Start-Sleep -Milliseconds 1500
        [void](Get-KeyMap -Expect $S.Ni[0])
        Tap-Keys $S.Ni
        Tap-Key 'SPACE'
        $c = Wait-Assoc $true
        if ($c -and $c.Cells.ContainsKey(0)) {
            Tap-Xy $c.Cells[0][0] $c.Cells[0][1]
            Start-Sleep -Milliseconds 700
            Tap-Keys $S.Hao
            Tap-Key 'SPACE'
            Start-Sleep -Milliseconds 800
            $got = (Get-Ui).SelectSingleNode("//node[@resource-id='a']").text
            Assert-Equal "$Kb/A12 Chrome 網頁輸入框：打「你」、點「們」、再打「好」" $got ($ni + $exp[0] + $hao)
            Save-Shot "$Kb-assoc-chrome" | Out-Null
        } else {
            Add-Result "$Kb/A12 Chrome 網頁輸入框" $false 'no associated words in Chrome'
        }
    }
    Invoke-Adb shell input keyevent KEYCODE_HOME | Out-Null
    Start-Sleep -Milliseconds 800
}

# ---- The gear on the empty candidate bar (0.3.1) ----

$script:ChromeUrl = 'data:text/html,%3Cinput%20id=a%20style=font-size:40px;width:90%25%3E%3Cbr%3E%3Ctextarea%20id=b%20style=font-size:40px%3E%3C/textarea%3E'

# Tap the first EditText of the system settings search (another app) and wait for the keys of the keyboard $S.
function Open-OtherAppField($S) {
    Hide-Keyboard
    Invoke-Adb shell am start -a android.settings.APP_SEARCH_SETTINGS | Out-Null
    Start-Sleep -Milliseconds 2500
    $edit = (Get-Ui).SelectSingleNode("//node[@class='android.widget.EditText']")
    if (-not $edit) { return $false }
    $cc = Get-Center $edit
    Tap-Xy $cc[0] $cc[1]
    Start-Sleep -Milliseconds 1500
    [void](Get-KeyMap -Expect $S.Ni[0])
    return $true
}

function Test-Gear([string]$Kb) {
    $S = $Spec[$Kb]
    $other = if ($Kb -eq 'dachen') { 'hsu' } else { 'dachen' }
    $O = $Spec[$other]
    $niOther = (Get-Expected $other $O.NiCode)[0]
    Write-Host "=== $Kb gear ==="
    Clear-Log
    Use-Keyboard $Kb
    if ($Kb -eq 'hsu') { Tap-Id 'rb_hsu_zhuyin' }
    [void](Set-AssocSetting $true)

    # 1. The settings page: an empty bar shows the gear, right of the 中/英 key (52 dp wide cell after the 52 dp of the key, so x is about 78 dp).
    Start-Field 'trial' $S
    $c = Get-EmptyBar -Key $S.Ni[0]
    Assert-True "$Kb/G1a 候選列空白：有齒輪（log 的 gear 座標）" ($c -and $c.Count -eq 0 -and $c.Gear[0] -gt $c.Lang[0] -and $c.Gear[0] -lt $c.Lang[0] + 200 -and $c.Gear[1] -gt 0) "gear=$($c.Gear -join ',')"
    Save-Shot "$Kb-gear" | Out-Null
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 600
    $c = Get-Cands
    Assert-True "$Kb/G1b 組字中：沒有齒輪（gear=-1,-1）" ($c -and $c.Count -gt 0 -and $c.Gear[0] -eq -1 -and $c.Gear[1] -eq -1) "gear=$($c.Gear -join ',')"
    Tap-Key 'SPACE'
    $c = Wait-Assoc $true
    Assert-True "$Kb/G1c 有關聯詞時：沒有齒輪" ($c -and $c.Assoc -and $c.Gear[0] -eq -1) "gear=$($c.Gear -join ',')"

    # 2. A password field shows the gear too.
    Clear-Log
    Focus-Field 'trial_password'
    [void](Get-KeyMap -Expect 'ZHUYIN')
    Start-Sleep -Milliseconds 800
    $c = Get-Cands
    Assert-True "$Kb/G2 密碼框：候選列空白，有齒輪" ($c -and $c.Count -eq 0 -and $c.Gear[0] -gt 30) "count=$($c.Count) gear=$($c.Gear -join ',')"
    Save-Shot "$Kb-gear-password" | Out-Null

    # 3. Another app (the search box of the system settings): no gear while composing or while words show, and a tap
    #    at that place does nothing there. Then the gear on the empty bar opens the settings page.
    if (-not (Open-OtherAppField $S)) { Add-Result "$Kb/G3 另一個 App" $false 'no EditText in the settings search'; return }
    $c = Get-EmptyBar -Key $S.Ni[0]
    $gear = $c.Gear
    Assert-True "$Kb/G3a 另一個 App：候選列空白時有齒輪" ($c.Count -eq 0 -and $gear[0] -gt 30) "gear=$($gear -join ',')"
    Tap-Keys $S.Ni
    Start-Sleep -Milliseconds 600
    $c = Get-Cands
    $n = $c.Count
    Tap-Xy $gear[0] $gear[1]
    Start-Sleep -Milliseconds 1500
    $top = Get-TopActivity
    $c2 = Get-Cands
    Assert-True "$Kb/G3b 組字中點齒輪的位置：不開設定頁、鍵盤還在、候選字沒變（$n 個）" ($top -notlike '*SettingsActivity*' -and (Test-KeyboardShown) -and $c2.Count -eq $n) "top=$top shown=$(Test-KeyboardShown) count=$($c2.Count)"
    Tap-Key 'SPACE'
    $c = Wait-Assoc $true
    Assert-True "$Kb/G3c 有關聯詞時沒有齒輪（gear=-1,-1）" ($c -and $c.Assoc -and $c.Gear[0] -eq -1) "gear=$($c.Gear -join ',')"
    Tap-Xy $gear[0] $gear[1]
    Start-Sleep -Milliseconds 1500
    $top = Get-TopActivity
    Assert-True "$Kb/G3d 有關聯詞時點齒輪的位置：不開設定頁" ($top -notlike '*SettingsActivity*') "top=$top"

    # 3e. A fresh focus drops the words: the gear is back. Tap it.
    Hide-Keyboard
    $edit = (Get-Ui).SelectSingleNode("//node[@class='android.widget.EditText']")
    $cc = Get-Center $edit
    Tap-Xy $cc[0] $cc[1]
    Start-Sleep -Milliseconds 1500
    [void](Get-KeyMap -Expect $S.Ni[0])
    $c = Get-EmptyBar -Key $S.Ni[0]
    Assert-True "$Kb/G3e 再點輸入框：關聯詞已清掉，齒輪回來" ($c.Count -eq 0 -and $c.Gear[0] -gt 30) "gear=$($c.Gear -join ',')"
    Clear-Log
    Tap-Xy $c.Gear[0] $c.Gear[1]
    Start-Sleep -Milliseconds 1800
    $top = Get-TopActivity
    Assert-True "$Kb/G4a 點齒輪：最上層是 SettingsActivity" ($top -like '*SettingsActivity*') "top=$top"
    Assert-True "$Kb/G4b 點齒輪：鍵盤已收起" (-not (Test-KeyboardShown)) ''
    Save-Shot "$Kb-gear-settings" | Out-Null

    # 4. Choose the other keyboard on the settings page, then the trial box: it is the new keyboard.
    Tap-Id $(if ($other -eq 'hsu') { 'rb_hsu' } else { 'rb_dachen' })
    Focus-Field 'trial'
    $map = Get-KeyMap -Expect $O.Ni[0]
    Assert-True "$Kb/G5a 設定頁改選 $other 後，試打框是新的鍵盤（有鍵 $($O.Ni[0])，沒有鍵 $($S.Ni[0])）" ($map.ContainsKey($O.Ni[0]) -and -not $map.ContainsKey($S.Ni[0])) "keys=$($map.Count)"
    Clear-Field 'trial'
    Tap-Keys $O.Ni
    Tap-Key 'SPACE'
    Start-Sleep -Milliseconds 500
    Assert-Equal "$Kb/G5b 新的鍵盤可以打出「你」" (Read-Field 'trial') $niOther
    # The same in another app.
    if (Open-OtherAppField $O) {
        $map = Get-KeyMap -Expect $O.Ni[0]
        Assert-True "$Kb/G5c 回到另一個 App 的輸入框：也是新的鍵盤" ($map.ContainsKey($O.Ni[0]) -and -not $map.ContainsKey($S.Ni[0])) "keys=$($map.Count)"
    } else {
        Add-Result "$Kb/G5c 另一個 App" $false 'no EditText in the settings search'
    }
    Invoke-Adb shell input keyevent KEYCODE_HOME | Out-Null

    # 5. A web page in Chrome: the gear opens the settings page there too. First put the first keyboard back.
    Use-Keyboard $Kb
    if ($Kb -eq 'hsu') { Tap-Id 'rb_hsu_zhuyin' }
    Hide-Keyboard
    $url = $script:ChromeUrl
    Invoke-Adb shell am force-stop com.android.chrome | Out-Null
    Invoke-Adb shell "am start -a android.intent.action.VIEW -d '$url' -n com.android.chrome/com.google.android.apps.chrome.Main" | Out-Null
    Start-Sleep -Milliseconds 5000
    $in = $null
    for ($try = 0; $try -lt 4 -and -not $in; $try++) {
        $in = (Get-Ui).SelectSingleNode("//node[@resource-id='a']")
        if (-not $in) { Start-Sleep -Milliseconds 2500 }
    }
    if (-not $in) {
        Save-Shot "$Kb-gear-chrome-notfound" | Out-Null
        Add-Result "$Kb/G6 Chrome 網頁輸入框" $false 'the page input was not found (Chrome first-run page?)'
    } else {
        $cc = Get-Center $in
        Tap-Xy $cc[0] $cc[1]
        Start-Sleep -Milliseconds 1500
        [void](Get-KeyMap -Expect $S.Ni[0])
        $c = Get-EmptyBar -Key $S.Ni[0]
        Assert-True "$Kb/G6a Chrome：候選列空白時有齒輪" ($c.Count -eq 0 -and $c.Gear[0] -gt 30) "gear=$($c.Gear -join ',')"
        Save-Shot "$Kb-gear-chrome" | Out-Null
        Tap-Xy $c.Gear[0] $c.Gear[1]
        Start-Sleep -Milliseconds 1800
        $top = Get-TopActivity
        Assert-True "$Kb/G6b Chrome 點齒輪：最上層是 SettingsActivity、鍵盤已收起" ($top -like '*SettingsActivity*' -and -not (Test-KeyboardShown)) "top=$top"
    }
    Invoke-Adb shell input keyevent KEYCODE_HOME | Out-Null
    Start-Sleep -Milliseconds 800
}

# Load time of assoc.txt and time of one lookup, from the debug log. Five fresh starts of the process.
function Measure-Assoc {
    $S = $Spec['dachen']
    Write-Host '=== measure assoc ==='
    $loads = @(); $first = @(); $second = @()
    for ($i = 1; $i -le 5; $i++) {
        Clear-Log
        Use-Keyboard 'dachen'
        [void](Set-AssocSetting $true)
        Start-Field 'trial' $S
        $deadline = (Get-Date).AddSeconds(8)
        do {
            $l = @(Get-AssocLog 'load')
            if ($l.Count -eq 0) { Start-Sleep -Milliseconds 300 }
        } while ($l.Count -eq 0 -and (Get-Date) -lt $deadline)
        if ($l.Count -gt 0) { $loads += [double][regex]::Match($l[-1], 'ms=([\d.]+)').Groups[1].Value }
        Tap-Keys $S.Ni
        Tap-Key 'SPACE'
        $c = Wait-Assoc $true
        if ($c -and $c.Cells.ContainsKey(0)) {
            Tap-Xy $c.Cells[0][0] $c.Cells[0][1]
            Start-Sleep -Milliseconds 600
        }
        $lk = @(Get-AssocLog 'lookup')
        if ($lk.Count -ge 1) { $first += [double][regex]::Match($lk[0], 'ms=([\d.]+)').Groups[1].Value }
        if ($lk.Count -ge 2) { $second += [double][regex]::Match($lk[1], 'ms=([\d.]+)').Groups[1].Value }
    }
    function Range([double[]]$v) { if ($v.Count -eq 0) { 'none' } else { $m = $v | Measure-Object -Minimum -Maximum; ('{0} runs, min {1:N1} max {2:N1} ms' -f $v.Count, $m.Minimum, $m.Maximum) } }
    Add-Result 'measure/1 背景載入 assoc.txt（5 次重新啟動 process）' ($loads.Count -eq 5) (Range $loads)
    Add-Result 'measure/2 第一次 lookup（剛載入，1 字 context，5 次）' ($first.Count -eq 5) (Range $first)
    Add-Result 'measure/3 第二次 lookup（2 字 context，5 次）' ($second.Count -eq 5) (Range $second)
    $worst = (@($first) + @($second) | Measure-Object -Maximum).Maximum
    Assert-True 'measure/4 lookup 不超過 16 ms' ($worst -le 16) "worst=$worst ms"
}

# Learning of chosen characters (0.5.0) changes the candidate order after test 2 picks the 3rd candidate:
# switch it off and delete the counts for this run (Restore-Learning in the finally block puts the setting back).
$learnOff = Disable-Learning
Add-Result 'setup/選字學習已關閉、選字紀錄已刪除' $learnOff ''
Reset-Lang
$chromeOk = Set-ChromeFlags
Add-Result 'setup/Chrome 略過首次啟動頁（command-line 檔）' $chromeOk ''
try {
    foreach ($kb in $Keyboards) {
        try {
            if (-not $AssocOnly -and -not $GearOnly) { Test-Keyboard $kb }
        } catch {
            Add-Result "$kb/ERROR 測試中斷" $false $_.Exception.Message
        }
        try {
            if (-not $GearOnly) { Test-Assoc $kb }
        } catch {
            Add-Result "$kb/assoc ERROR 測試中斷" $false $_.Exception.Message
        }
        try {
            Test-Gear $kb
        } catch {
            Add-Result "$kb/gear ERROR 測試中斷" $false $_.Exception.Message
        }
    }
    try {
        if (-not $GearOnly) { Measure-Assoc }
    } catch {
        Add-Result 'measure/ERROR 測試中斷' $false $_.Exception.Message
    }
    if ($Keyboards -contains 'hsu' -and -not $AssocOnly -and -not $GearOnly) {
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
    Restore-Learning
    $pass =@($script:Results | Where-Object { $_ -like 'PASS*' }).Count
    $fail = @($script:Results | Where-Object { $_ -like 'FAIL*' }).Count
    [void]$script:Results.Add("TOTAL pass=$pass fail=$fail")
    Save-Results
    Write-Host "TOTAL pass=$pass fail=$fail"
}
