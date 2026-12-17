# Tests for the review fixes: two-finger order, input restart, cursor race, tone glyphs, status bar.
# Uses only adb with -s <serial> (see lib.ps1). Needs the debug APK installed and adb root (emulator).
# Usage: powershell -File tests\device\fixes.ps1 [-Label before|after] [-AppendTo <file>] [-Only 1,2,3]
param(
    [string[]]$Keyboards = @('dachen', 'hsu'),
    [string]$Label = 'after',
    [string]$AppendTo = '',
    [string]$Only = '1,2,3,4',
    [int]$TimeoutSeconds = 1500
)

. "$PSScriptRoot\lib.ps1"
Set-Deadline $TimeoutSeconds
$OnlySet = @($Only -split "," | ForEach-Object { [int]$_ })
Start-Result "$script:Out\result-fixes-$Label.txt"

$Spec = @{
    dachen = @{
        Ni = @('ㄋ', 'ㄧ', 'ˇ'); Hao = @('ㄏ', 'ㄠ', 'ˇ'); Ma = @('ㄇ', 'ㄚ'); MaCode = 'a8'; NiCode = 'su3'
    }
    hsu = @{
        Ni = @('n', 'e', 'f'); Hao = @('h', 'w', 'f'); Ma = @('m', 'y'); MaCode = 'my'; NiCode = 'nef'
    }
}

function Start-Field([string]$Id, [string]$FirstKey) {
    Focus-Field $Id
    [void](Get-KeyMap -Expect $FirstKey)
    Clear-Field $Id
}

function Skip([string]$Name, [string]$Why) {
    $line = "SKIP $Name ($Why)"
    [void]$script:Results.Add($line)
    Write-Host $line
}

$rooted = Enable-Root
Write-Host "adb root: $rooted"

function Test-One([string]$Kb) {
    $S = $Spec[$Kb]
    $ma = (Get-Expected $Kb $S.MaCode)[0]
    $ni = (Get-Expected $Kb $S.NiCode)[0]
    Write-Host "=== $Kb (ma=$ma ni=$ni) ==="
    Clear-Log

    # ---- 1. Two or three fingers, the second finger lifts first ----
    if ($OnlySet -contains 1) {
        if (-not $rooted) {
            Skip "$Kb/1 兩指重疊" 'adb root is not available on this device'
        } else {
            Start-Settings $Kb
            Start-Field 'trial' $S.Ni[0]
            $map = Get-KeyMap
            $a = $map[$S.Ma[0]]; $b = $map[$S.Ma[1]]
            # A down, B down, B up, A up
            Send-MultiTouch @(
                @{ Op = 'down'; Slot = 0; X = $a[0]; Y = $a[1] },
                @{ Op = 'down'; Slot = 1; X = $b[0]; Y = $b[1] },
                @{ Op = 'up'; Slot = 1 },
                @{ Op = 'up'; Slot = 0 })
            Start-Sleep -Milliseconds 500
            Tap-Key 'SPACE'
            Start-Sleep -Milliseconds 500
            Assert-Equal "$Kb/1a 兩指重疊（後按的先放開）：順序是按下的順序" (Read-Field 'trial') $ma
            Save-Shot "$Label-$Kb-two-finger" | Out-Null

            Clear-Field 'trial'
            Send-MultiTouch @(
                @{ Op = 'down'; Slot = 0; X = $a[0]; Y = $a[1] },
                @{ Op = 'down'; Slot = 1; X = $b[0]; Y = $b[1] },
                @{ Op = 'up'; Slot = 0 },
                @{ Op = 'up'; Slot = 1 })
            Start-Sleep -Milliseconds 500
            Tap-Key 'SPACE'
            Start-Sleep -Milliseconds 500
            Assert-Equal "$Kb/1b 兩指重疊（先按的先放開）" (Read-Field 'trial') $ma

            Clear-Field 'trial'
            $k = @($map[$S.Ni[0]], $map[$S.Ni[1]], $map[$S.Ni[2]])
            Send-MultiTouch @(
                @{ Op = 'down'; Slot = 0; X = $k[0][0]; Y = $k[0][1] },
                @{ Op = 'down'; Slot = 1; X = $k[1][0]; Y = $k[1][1] },
                @{ Op = 'down'; Slot = 2; X = $k[2][0]; Y = $k[2][1] },
                @{ Op = 'up'; Slot = 2 },
                @{ Op = 'up'; Slot = 1 },
                @{ Op = 'up'; Slot = 0 })
            Start-Sleep -Milliseconds 500
            Tap-Key 'SPACE'
            Start-Sleep -Milliseconds 500
            Assert-Equal "$Kb/1c 三指重疊（由後往前放開）" (Read-Field 'trial') $ni
        }
    }

    # ---- 2. The editor restarts the input connection after every text change ----
    if ($OnlySet -contains 2) {
        Start-Settings $Kb -Restart
        Start-Field 'trial' $S.Ni[0]
        # The key log must stay (Tap-Keys reads it), so count the restart lines before and after.
        $restartsBefore = @(Get-LogLines | ? { $_ -match 'startInput restarting=true' }).Count
        Tap-Keys $S.Ni
        Tap-Keys $S.Hao
        Tap-Key 'SPACE'
        Start-Sleep -Milliseconds 800
        $restarts = @(Get-LogLines | ? { $_ -match 'startInput restarting=true' }).Count - $restartsBefore
        Assert-True "$Kb/2a 試打框確實有重設輸入框（log 的 restarting=true 次數）" ($restarts -ge 1) "restarts=$restarts"
        Assert-Equal "$Kb/2b 輸入框每次重設，連打「你好」仍得到「你好」" (Read-Field 'trial') '你好'

        Clear-Field 'trial'
        try {
            Tap-Key 'SYMBOLS'
            Tap-KeyWhenShown '1'
            Tap-Key ','
            Tap-Key '2'
        } catch {
            # The page jumped back to Zhuyin, so the symbol keys are gone.
            Add-Result "$Kb/2c0 符號頁連續輸入途中沒有跳回注音頁" $false $_.Exception.Message
        }
        Start-Sleep -Milliseconds 800
        Assert-Equal "$Kb/2c 輸入框每次重設，符號頁連續輸入「1,2」" (Read-Field 'trial') '1,2'
        $map = Get-KeyMap -Expect 'ZHUYIN'
        Assert-True "$Kb/2d 輸入框重設後沒有跳回注音頁" ($map.ContainsKey('ZHUYIN') -and -not $map.ContainsKey($S.Ni[0])) "keys=$($map.Count)"
        Save-Shot "$Label-$Kb-restart-symbols" | Out-Null

        # The number page also stays while the editor restarts after every digit.
        Clear-Field 'trial'
        $numOk = $true
        try {
            Tap-Key 'NUMBERS'
            [void](Get-KeyMap -Expect '0')
            Tap-Key '1'
            Tap-Key '2'
            Tap-Key '3'
        } catch {
            $numOk = $false
            Add-Result "$Kb/2f0 數字版面連續輸入途中沒有跳頁" $false $_.Exception.Message
        }
        Start-Sleep -Milliseconds 800
        Assert-Equal "$Kb/2f 輸入框每次重設，數字版面連續輸入「123」" (Read-Field 'trial') '123'
        $map = Get-KeyMap -Expect '0'
        Assert-True "$Kb/2g 輸入框重設後還在數字版面" ($map.ContainsKey('0') -and -not $map.ContainsKey('NUMBERS')) "keys=$($map.Count)"

        # A web page in Chrome (data: URL, the page holds an <input id=a>).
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
            Save-Shot "$Label-$Kb-chrome-notfound" | Out-Null
            Skip "$Kb/2e Chrome 網頁輸入框" 'the page input was not found (Chrome first-run page?)'
        } else {
            $c = Get-Center $in
            Tap-Xy $c[0] $c[1]
            Start-Sleep -Milliseconds 1500
            [void](Get-KeyMap -Expect $S.Ni[0])
            Tap-Keys $S.Ni
            Tap-Keys $S.Hao
            Tap-Key 'SPACE'
            Start-Sleep -Milliseconds 800
            $got = (Get-Ui).SelectSingleNode("//node[@resource-id='a']").text
            Assert-Equal "$Kb/2e Chrome 網頁輸入框連打「你好」" $got '你好'
            Save-Shot "$Label-$Kb-chrome" | Out-Null
        }
        Invoke-Adb shell input keyevent KEYCODE_HOME | Out-Null
    }

    # ---- 3. Backspace, then type at once (late cursor event) ----
    if ($OnlySet -contains 3) {
        Start-Settings $Kb
        Start-Field 'trial' $S.Ni[0]
        $map = Get-KeyMap
        $seq = @($S.Ni) + @($S.Hao) + @('SPACE', 'BACKSPACE') + @($S.Ma) + @('SPACE')
        $lines = foreach ($n in $seq) { "input tap $($map[$n][0]) $($map[$n][1])" }
        $f = "$script:Out\race.sh"
        [System.IO.File]::WriteAllText($f, (($lines -join "`n") + "`n"), (New-Object System.Text.UTF8Encoding($false)))
        Invoke-Adb push $f /data/local/tmp/race.sh | Out-Null
        for ($i = 1; $i -le 10; $i++) {
            Clear-Field 'trial'
            Invoke-Adb shell sh /data/local/tmp/race.sh | Out-Null
            Start-Sleep -Milliseconds 700
            Assert-Equal "$Kb/3.$i 你好、退格、馬上打「ㄇㄚ」加空白（同一個 shell，沒有等待）" (Read-Field 'trial') ('你' + $ma)
        }
    }

    # ---- 4. Screenshots for tone glyphs and the status bar (viewed by hand) ----
    if ($OnlySet -contains 4) {
        Start-Settings $Kb
        Start-Field 'trial' $S.Ni[0]
        Save-Shot "$Label-$Kb-keys" | Out-Null
        Hide-Keyboard
        Invoke-Adb shell input swipe 540 500 540 1300 250 | Out-Null
        Start-Sleep -Milliseconds 600
        Save-Shot "$Label-$Kb-statusbar-light" | Out-Null
        Invoke-Adb shell cmd uimode night yes | Out-Null
        Start-Sleep -Milliseconds 1500
        Save-Shot "$Label-$Kb-statusbar-dark" | Out-Null
        Invoke-Adb shell cmd uimode night no | Out-Null
        Start-Sleep -Milliseconds 1200
        # Window appearance flags from the system (LIGHT_STATUS_BARS = dark icons).
        $w = (Invoke-Adb shell dumpsys window) -join "`n"
        $m = [regex]::Match($w, 'mSystemBarsAppearance=(\S+)|appearance=(\S+)')
        Write-Host "window appearance: $($m.Value)"
    }
}

try {
    foreach ($kb in $Keyboards) {
        try { Test-One $kb } catch { Add-Result "$kb/ERROR 測試中斷" $false $_.Exception.Message }
    }
} finally {
    Invoke-Adb shell cmd uimode night no | Out-Null
    $pass = @($script:Results | ? { $_ -like 'PASS*' }).Count
    $fail = @($script:Results | ? { $_ -like 'FAIL*' }).Count
    $skip = @($script:Results | ? { $_ -like 'SKIP*' }).Count
    [void]$script:Results.Add("TOTAL pass=$pass fail=$fail skip=$skip")
    Save-Results
    if ($AppendTo) {
        $text = "`r`n--- fixes.ps1 ($Label) ---`r`n" + ($script:Results -join "`r`n") + "`r`n"
        [System.IO.File]::AppendAllText($AppendTo, $text, (New-Object System.Text.UTF8Encoding($false)))
    }
    Write-Host "TOTAL pass=$pass fail=$fail skip=$skip"
}
