# Helpers for the emulator tests. Works in Windows PowerShell 5.1 and in pwsh 7. Only adb is used.
# Every adb call carries -s <serial>, so a phone on USB is never touched.
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$script:Serial = 'emulator-5554'
$script:Out = 'C:\_NoBak\zhuyin-android'
$script:Pkg = 'local.zhuyin.ime'
$script:Ime = 'local.zhuyin.ime/.ZhuyinService'
$script:Results = New-Object System.Collections.ArrayList
$script:Hints = @{
    trial = '試打框'
    trial_search = '搜尋框（Enter 會變成搜尋）'
    trial_password = '密碼框（直接開符號頁）'
    trial_number = '數字框（直接開數字版面）'
}

# The whole run stops with an error when it takes longer than this (no process is killed).
$script:Deadline = $null
function Set-Deadline([int]$Seconds) { $script:Deadline = (Get-Date).AddSeconds($Seconds) }

function Invoke-Adb {
    # Never run adb without a serial.
    if ($script:Deadline -and (Get-Date) -gt $script:Deadline) { throw 'test run timed out' }
    & adb.exe -s $script:Serial @args
}

function Start-Result([string]$File) {
    $script:ResultFile = $File
    $script:Results.Clear()
}

function Add-Result([string]$Name, [bool]$Ok, [string]$Detail) {
    $status = if ($Ok) { 'PASS' } else { 'FAIL' }
    $line = "$status $Name" + $(if ($Detail) { " ($Detail)" } else { '' })
    [void]$script:Results.Add($line)
    Write-Host $line
}

function Assert-Equal([string]$Name, $Actual, $Expected) {
    $ok = ($Actual -ceq $Expected)
    $detail = if ($ok) { "got '$Actual'" } else { "expected '$Expected' but got '$Actual'" }
    Add-Result $Name $ok $detail
}

function Assert-True([string]$Name, [bool]$Cond, [string]$Detail) {
    Add-Result $Name $Cond $Detail
}

function Save-Results {
    $text = ($script:Results -join "`r`n") + "`r`n"
    [System.IO.File]::WriteAllText($script:ResultFile, $text, (New-Object System.Text.UTF8Encoding($false)))
}

# ---- Screen ----

function Get-Ui {
    Invoke-Adb shell uiautomator dump /sdcard/ui.xml | Out-Null
    Invoke-Adb pull /sdcard/ui.xml "$script:Out\ui.xml" | Out-Null
    [xml][System.IO.File]::ReadAllText("$script:Out\ui.xml", [System.Text.Encoding]::UTF8)
}

function Find-Node($Ui, [string]$Id) {
    $Ui.SelectSingleNode("//node[@resource-id='$($script:Pkg):id/$Id']")
}

function Get-Center($Node) {
    $m = [regex]::Match($Node.bounds, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]')
    $l = [int]$m.Groups[1].Value; $t = [int]$m.Groups[2].Value
    $r = [int]$m.Groups[3].Value; $b = [int]$m.Groups[4].Value
    @([int](($l + $r) / 2), [int](($t + $b) / 2))
}

function Tap-Xy([int]$X, [int]$Y) {
    Invoke-Adb shell input tap $X $Y | Out-Null
}

function Tap-Id([string]$Id) {
    $n = Find-Node (Get-Ui) $Id
    if (-not $n) { throw "view $Id not found" }
    $c = Get-Center $n
    Tap-Xy $c[0] $c[1]
    Start-Sleep -Milliseconds 700
}

# The text of a field. An empty field shows its hint in the dump, so the hint counts as empty.
function Get-FieldText([string]$Id) {
    $n = Find-Node (Get-Ui) $Id
    if (-not $n) { return $null }
    $t = $n.text
    if ($script:Hints.ContainsKey($Id) -and $t -ceq $script:Hints[$Id]) { return '' }
    return $t
}

function Save-Shot([string]$Name) {
    $dir = "$script:Out\shots"
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Force $dir | Out-Null }
    Invoke-Adb shell screencap -p /sdcard/shot.png | Out-Null
    Invoke-Adb pull /sdcard/shot.png "$dir\$Name.png" | Out-Null
    "$dir\$Name.png"
}

# ---- Keyboard coordinates (debug build writes key names and positions to logcat) ----

function Clear-Log { Invoke-Adb logcat -c | Out-Null }

function Get-LogLines { @(Invoke-Adb logcat -d -s ZhuyinKeys:D) }

# Latest complete key block: name -> @(x, y)
# -Expect: wait until the block holds this key name (the log is written a moment after a layout change).
function Get-KeyMap([int]$WaitMs = 4000, [string]$Expect = '') {
    $deadline = (Get-Date).AddMilliseconds($WaitMs)
    do {
        $lines = Get-LogLines
        $end = -1
        for ($i = $lines.Count - 1; $i -ge 0; $i--) { if ($lines[$i] -match 'layout end$') { $end = $i; break } }
        if ($end -ge 0) {
            $begin = -1
            for ($i = $end; $i -ge 0; $i--) { if ($lines[$i] -match 'layout begin$') { $begin = $i; break } }
            if ($begin -ge 0) {
                $map = @{}
                for ($i = $begin + 1; $i -lt $end; $i++) {
                    $m = [regex]::Match($lines[$i], 'ZhuyinKeys: key (\S+) (-?\d+) (-?\d+)$')
                    if ($m.Success) { $map[$m.Groups[1].Value] = @([int]$m.Groups[2].Value, [int]$m.Groups[3].Value) }
                }
                if ($map.Count -gt 0 -and ($Expect -eq '' -or $map.ContainsKey($Expect))) { return $map }
            }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return @{}
}

function Tap-Key([string]$Name, [int]$Pause = 180) {
    $map = Get-KeyMap
    if (-not $map.ContainsKey($Name)) { throw "key $Name not on screen" }
    Tap-Xy $map[$Name][0] $map[$Name][1]
    Start-Sleep -Milliseconds $Pause
}

# Type a list of key names. Reads the key block once.
function Tap-Keys([string[]]$Names, [int]$Pause = 180) {
    $map = Get-KeyMap
    foreach ($n in $Names) {
        if (-not $map.ContainsKey($n)) { throw "key $n not on screen" }
        Tap-Xy $map[$n][0] $map[$n][1]
        Start-Sleep -Milliseconds $Pause
    }
}

function Split-Chars([string]$s) {
    $out = @()
    $e = [System.Globalization.StringInfo]::GetTextElementEnumerator($s)
    while ($e.MoveNext()) { $out += [string]$e.Current }
    return $out
}

# Latest candidate bar state from the log: count, shown, expand button position, cell centers.
function Get-Cands([int]$WaitMs = 3000) {
    $deadline = (Get-Date).AddMilliseconds($WaitMs)
    do {
        $lines = Get-LogLines
        $idx = -1
        for ($i = $lines.Count - 1; $i -ge 0; $i--) { if ($lines[$i] -match 'cands count=') { $idx = $i; break } }
        if ($idx -ge 0) {
            $m = [regex]::Match($lines[$idx], 'count=(\d+) shown=(\d+) expand=(-?\d+),(-?\d+)( assoc=(\d))?( gear=(-?\d+),(-?\d+))?( lang=(-?\d+),(-?\d+))?')
            # gear=-1,-1: the bar shows no gear (a Zhuyin is being typed, or candidates / words show).
            $gx = if ($m.Groups[8].Success) { [int]$m.Groups[8].Value } else { -1 }
            $gy = if ($m.Groups[9].Success) { [int]$m.Groups[9].Value } else { -1 }
            # lang=x,y: the 中/英 key at the left end of the bar.
            $lx = if ($m.Groups[11].Success) { [int]$m.Groups[11].Value } else { -1 }
            $ly = if ($m.Groups[12].Success) { [int]$m.Groups[12].Value } else { -1 }
            $cells = @{}
            for ($i = $idx + 1; $i -lt $lines.Count; $i++) {
                $c = [regex]::Match($lines[$i], 'ZhuyinKeys: cand (\d+) (-?\d+) (-?\d+)$')
                if ($c.Success) { $cells[[int]$c.Groups[1].Value] = @([int]$c.Groups[2].Value, [int]$c.Groups[3].Value) } else { break }
            }
            return @{
                Count = [int]$m.Groups[1].Value; Shown = [int]$m.Groups[2].Value
                Expand = @([int]$m.Groups[3].Value, [int]$m.Groups[4].Value); Cells = $cells
                Assoc = ($m.Groups[6].Value -eq '1')   # true: the bar shows associated words
                Gear = @($gx, $gy)                     # screen pixels of the gear, or -1,-1 when there is none
                Lang = @($lx, $ly)                     # screen pixels of the 中/英 key on the bar
            }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $null
}

function Get-PageInfo([int]$WaitMs = 3000) {
    $deadline = (Get-Date).AddMilliseconds($WaitMs)
    do {
        $lines = Get-LogLines
        for ($i = $lines.Count - 1; $i -ge 0; $i--) {
            $m = [regex]::Match($lines[$i], 'page cell0 (-?\d+) (-?\d+) cols=(\d+) cellW=(\d+) rowH=(\d+)')
            if ($m.Success) {
                return @{ X = [int]$m.Groups[1].Value; Y = [int]$m.Groups[2].Value; Cols = [int]$m.Groups[3].Value
                          CellW = [int]$m.Groups[4].Value; RowH = [int]$m.Groups[5].Value }
            }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $null
}

# Items of the expanded page (centers on the screen, columns taken), from the log written when the page opens.
# Returns @{ <index> = @(x, y, span) }. Waits until the log has a "page cell0" line newer than -After lines.
function Get-PageItems([int]$WaitMs = 3000) {
    $deadline = (Get-Date).AddMilliseconds($WaitMs)
    do {
        $lines = Get-LogLines
        $idx = -1
        for ($i = $lines.Count - 1; $i -ge 0; $i--) { if ($lines[$i] -match 'page cell0 ') { $idx = $i; break } }
        if ($idx -ge 0) {
            $items = @{}
            for ($i = $idx + 1; $i -lt $lines.Count; $i++) {
                $c = [regex]::Match($lines[$i], 'ZhuyinKeys: pitem (\d+) (-?\d+) (-?\d+) span=(\d+)$')
                if ($c.Success) { $items[[int]$c.Groups[1].Value] = @([int]$c.Groups[2].Value, [int]$c.Groups[3].Value, [int]$c.Groups[4].Value) } else { break }
            }
            if ($items.Count -gt 0) { return $items }
        }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return @{}
}

# Associated words that must follow ONE character (a context of one character), read from assoc.txt of the repo.
# Same rules as AssocTable.lookup for one character: noise tails (2+ characters, ending in a weak character,
# and the tail without it is listed too) are left out.
$script:AssocLines = $null
function Get-AssocExpected([string]$Ch) {
    if (-not $script:AssocLines) {
        $script:AssocLines = @{}
        $f = Join-Path $PSScriptRoot '..\..\app\src\main\assets\assoc.txt'
        foreach ($line in [System.IO.File]::ReadAllLines($f, [System.Text.Encoding]::UTF8)) {
            if ($line.Length -eq 0 -or $line[0] -eq '#') { continue }
            $p = $line.Split("`t")
            if ($p.Count -eq 2) { $script:AssocLines[$p[0]] = $p[1] }
        }
    }
    if (-not $script:AssocLines.ContainsKey($Ch)) { return ,@() }
    $tails = $script:AssocLines[$Ch].Split(' ')
    $set = @{}
    foreach ($t in $tails) { $set[$t] = $true }
    $weak = @('的', '在', '有', '會', '了', '也', '和')
    $out = New-Object System.Collections.ArrayList
    foreach ($t in $tails) {
        $cs = @(Split-Chars $t)
        if ($cs.Count -ge 2 -and ($weak -contains $cs[$cs.Count - 1]) -and $set.ContainsKey((($cs[0..($cs.Count - 2)]) -join ''))) { continue }
        [void]$out.Add($t)
        if ($out.Count -ge 60) { break }
    }
    return ,@($out)
}

# True when the last "page open=" line of the log says the page is open (1) or closed (0). $null: no such line.
function Get-PageOpen {
    $lines = Get-LogLines
    for ($i = $lines.Count - 1; $i -ge 0; $i--) {
        $m = [regex]::Match($lines[$i], 'ZhuyinKeys: page open=(\d)')
        if ($m.Success) { return ($m.Groups[1].Value -eq '1') }
    }
    return $null
}

# Debug log numbers of the associated words: "assoc load ms=..", "assoc lookup ms=.. words=..".
function Get-AssocLog([string]$Kind) {
    @(Get-LogLines | Where-Object { $_ -match "ZhuyinKeys: assoc $Kind " })
}

# ---- Expected candidates from the Kindle version's table (made by tools/kindle-compare.lua) ----

$script:Oracle = @{}
function Get-Expected([string]$Kb, [string]$Code) {
    if (-not $script:Oracle.ContainsKey($Kb)) {
        $map = @{}
        $f = "$script:Out\kindle-$Kb.txt"
        foreach ($line in [System.IO.File]::ReadAllLines($f, [System.Text.Encoding]::UTF8)) {
            $p = $line.Split("`t")
            if ($p.Count -eq 2) { $map[$p[0]] = $p[1].Split(' ') }
        }
        $script:Oracle[$Kb] = $map
    }
    return ,$script:Oracle[$Kb][$Code]
}

# ---- Setup ----

function Use-Keyboard([string]$Kb) {
    # Choose the keyboard on the settings page (radio button), then focus the trial box.
    Invoke-Adb shell am force-stop $script:Pkg | Out-Null
    Invoke-Adb shell am start -n "$script:Pkg/.SettingsActivity" | Out-Null
    Start-Sleep -Milliseconds 1200
    Tap-Id $(if ($Kb -eq 'hsu') { 'rb_hsu' } else { 'rb_dachen' })
    # A force-stop drops the keyboard selection, so select it again.
    Set-Ime $script:Ime
}

function Set-Ime([string]$Id) {
    Invoke-Adb shell ime enable $Id | Out-Null
    Invoke-Adb shell ime set $Id | Out-Null
}

function Get-CurrentIme { (Invoke-Adb shell settings get secure default_input_method).Trim() }

function Clear-Field([string]$Id) {
    # Select all and delete with key events; the focus must be in the field.
    Invoke-Adb shell input keyevent KEYCODE_MOVE_END | Out-Null
    Invoke-Adb shell input keycombination KEYCODE_CTRL_LEFT KEYCODE_A | Out-Null
    Invoke-Adb shell input keyevent KEYCODE_DEL | Out-Null
    Start-Sleep -Milliseconds 300
}

function Test-Alive {
    # True when the app process still runs and no crash is in the log.
    $pid1 = (Invoke-Adb shell pidof $script:Pkg)
    $crash = @(Invoke-Adb logcat -d -b crash)
    return ([bool]$pid1) -and ($crash.Count -eq 0 -or -not ($crash -match 'local.zhuyin.ime'))
}

# ---- More helpers for the full run ----

# Wait for a layout that holds the key, then tap it.
function Tap-KeyWhenShown([string]$Name, [int]$Pause = 300) {
    $map = Get-KeyMap -Expect $Name
    if (-not $map.ContainsKey($Name)) { throw "key $Name not on screen" }
    Tap-Xy $map[$Name][0] $map[$Name][1]
    Start-Sleep -Milliseconds $Pause
}

function Test-KeyboardShown {
    $d = (Invoke-Adb shell dumpsys input_method) -join "`n"
    return ($d -match 'mInputShown=true')
}

# BACK closes the keyboard. Only when it is open, or BACK would close the app.
function Hide-Keyboard {
    if (Test-KeyboardShown) {
        Invoke-Adb shell input keyevent KEYCODE_BACK | Out-Null
        Start-Sleep -Milliseconds 600
    }
}

# Tap a field of the settings page. The keyboard is closed first so it does not cover the field.
function Focus-Field([string]$Id) {
    # A system notification can pull the shade open (seen once in a full run): close it first.
    Invoke-Adb shell cmd statusbar collapse | Out-Null
    Hide-Keyboard
    # The page can be scrolled so that the field is off screen: scroll up and down until it shows.
    for ($i = 0; $i -lt 6; $i++) {
        $n = Find-Node (Get-Ui) $Id
        if ($n) {
            $c = Get-Center $n
            Tap-Xy $c[0] $c[1]
            Start-Sleep -Milliseconds 900
            return
        }
        if ($i % 2 -eq 0) { Invoke-Adb shell input swipe 540 500 540 1300 250 | Out-Null }
        else { Invoke-Adb shell input swipe 540 1300 540 500 250 | Out-Null }
        Start-Sleep -Milliseconds 500
    }
    throw "view $Id not found"
}

# Long press (no movement).
function Hold-Xy([int]$X, [int]$Y, [int]$Ms = 800) {
    Invoke-Adb shell input swipe $X $Y $X $Y $Ms | Out-Null
    Start-Sleep -Milliseconds 400
}

# Slow drag with a pause before release, so there is no fling.
function Drag-Slow([int]$X1, [int]$X2, [int]$Y, [int]$Steps = 4) {
    Invoke-Adb shell input motionevent DOWN $X1 $Y | Out-Null
    for ($i = 1; $i -le $Steps; $i++) {
        $x = [int]($X1 + ($X2 - $X1) * $i / $Steps)
        Invoke-Adb shell input motionevent MOVE $x $Y | Out-Null
    }
    Start-Sleep -Milliseconds 350
    Invoke-Adb shell input motionevent UP $X2 $Y | Out-Null
    Start-Sleep -Milliseconds 400
}

# Read a field. When the page has scrolled it out of the dump, scroll back and try again.
function Read-Field([string]$Id) {
    for ($i = 0; $i -lt 4; $i++) {
        $t = Get-FieldText $Id
        if ($null -ne $t) { return $t }
        Invoke-Adb shell input swipe 540 500 540 1100 250 | Out-Null
        Start-Sleep -Milliseconds 500
    }
    return $null
}

# ---- Raw multi-touch (needs adb root; the emulator image is google_apis, so root works) ----

# The touch screen of the main display on this emulator image (found with getevent -lp and a test tap).
$script:TouchDev = '/dev/input/event2'
$script:TouchMax = 32767

function Enable-Root {
    Invoke-Adb root | Out-Null
    for ($i = 0; $i -lt 20; $i++) {
        Start-Sleep -Milliseconds 500
        $id = (Invoke-Adb shell id) -join ' '
        if ($id -match 'uid=0') { return $true }
    }
    return $false
}

function Get-ScreenSize {
    $s = (Invoke-Adb shell wm size) -join ' '
    $m = [regex]::Match($s, 'Physical size: (\d+)x(\d+)')
    return @([int]$m.Groups[1].Value, [int]$m.Groups[2].Value)
}

# Steps: @{ Op = 'down'|'up'; Slot = 0; X = px; Y = px }. Sent with sendevent (protocol B), one script on the device.
function Send-MultiTouch([object[]]$Steps) {
    $size = Get-ScreenSize
    $lines = New-Object System.Collections.ArrayList
    [void]$lines.Add("D=$script:TouchDev")
    $tid = 200
    foreach ($s in $Steps) {
        [void]$lines.Add("sendevent `$D 3 47 $($s.Slot)")
        if ($s.Op -eq 'down') {
            $tid++
            $rx = [int]($s.X * $script:TouchMax / $size[0])
            $ry = [int]($s.Y * $script:TouchMax / $size[1])
            [void]$lines.Add("sendevent `$D 3 57 $tid")
            [void]$lines.Add("sendevent `$D 3 53 $rx")
            [void]$lines.Add("sendevent `$D 3 54 $ry")
            [void]$lines.Add("sendevent `$D 3 58 200")
        } else {
            [void]$lines.Add("sendevent `$D 3 57 -1")
        }
        [void]$lines.Add("sendevent `$D 0 0 0")
    }
    $f = "$script:Out\touch.sh"
    [System.IO.File]::WriteAllText($f, (($lines -join "`n") + "`n"), (New-Object System.Text.UTF8Encoding($false)))
    Invoke-Adb push $f /data/local/tmp/touch.sh | Out-Null
    Invoke-Adb shell sh /data/local/tmp/touch.sh | Out-Null
}

# Open the settings page. -Restart turns on the debug option "restart the input connection after each text change".
function Start-Settings([string]$Kb, [switch]$Restart) {
    Invoke-Adb shell am force-stop $script:Pkg | Out-Null
    $extra = if ($Restart) { '--ez restart_input true' } else { '' }
    Invoke-Adb shell "am start -n $script:Pkg/.SettingsActivity $extra" | Out-Null
    Start-Sleep -Milliseconds 1200
    Tap-Id $(if ($Kb -eq 'hsu') { 'rb_hsu' } else { 'rb_dachen' })
    Set-Ime $script:Ime
}

function Get-NodeText([string]$Id) {
    $n = Find-Node (Get-Ui) $Id
    if (-not $n) { return $null }
    return $n.text
}

# The activity that has the focus now, e.g. "local.zhuyin.ime/.SettingsActivity". Empty when it cannot be read.
function Get-TopActivity {
    $d = (Invoke-Adb shell dumpsys activity activities) -join "`n"
    $m = [regex]::Match($d, 'topResumedActivity=ActivityRecord\{\S+ \S+ (\S+)')
    if (-not $m.Success) { $m = [regex]::Match($d, 'mResumedActivity: ActivityRecord\{\S+ \S+ (\S+)') }
    return $m.Groups[1].Value
}

# Make the bar empty (a key and Backspace) so that the debug log is written again, then wait for a state with
# no candidates. Returns the state (Gear = screen pixels of the gear, -1,-1 when there is none).
function Get-EmptyBar([int]$WaitMs = 4000, [string]$Key = '') {
    if ($Key) {
        Tap-Key $Key
        Tap-Key 'BACKSPACE'
    }
    $deadline = (Get-Date).AddMilliseconds($WaitMs)
    do {
        $c = Get-Cands -WaitMs 500
        if ($c -and $c.Count -eq 0) { return $c }
        Start-Sleep -Milliseconds 250
    } while ((Get-Date) -lt $deadline)
    return $c
}
