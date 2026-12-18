# Emulator test A2b only (dachen), N times: tap an associated word three times (slow), then type 你 + space,
# tap the first associated word three times in ONE adb shell (quick taps), type 好 + space, and compare the text.
# Mirrors the A2b part of run.ps1. Quick taps 40-300 ms apart used to lose the second tap (double-tap detection, fixed in 0.5.2).
# Uses only adb, always with -s <serial> (see lib.ps1). Needs the debug APK installed on the emulator.
#   -Load N   start N busy loops (yes) on the emulator during the runs, so the taps are slower; they are removed at the end.
#   -TapX 0   tap the center of the first associated cell. -TapX 40: tap x = 40 px (old scripts, 235ab40).
# Results: <OutDir>\<Tag>\results.txt, and a log per run (run-N.log for a failure, pass-N.log for a pass).
param([int]$Runs = 20, [int]$TapX = 0, [int]$Load = 0, [string]$Tag = 'a2b', [string]$OutDir = '')
. (Join-Path $PSScriptRoot 'lib.ps1')
if (-not $OutDir) { $OutDir = Join-Path $script:Out 'a2b' }
Set-Deadline 3000
New-Item -ItemType Directory -Force "$OutDir\$Tag" | Out-Null
$resFile = "$OutDir\$Tag\results.txt"
Set-Content -Path $resFile -Value "# A2b only, tag=$Tag TapX=$TapX runs=$Runs $(Get-Date -Format s)" -Encoding UTF8

$Ni = @('ㄋ', 'ㄧ', 'ˇ'); $Hao = @('ㄏ', 'ㄠ', 'ˇ')
$haoChar = '好'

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
function Send-Taps([object[]]$Points) {
    $lines = foreach ($p in $Points) { "input tap $($p[0]) $($p[1])" }
    $f = "$OutDir\assoc-fast.sh"
    [System.IO.File]::WriteAllText($f, (($lines -join "`n") + "`n"), (New-Object System.Text.UTF8Encoding($false)))
    Invoke-Adb push $f /data/local/tmp/assoc-fast.sh | Out-Null
    Invoke-Adb shell sh /data/local/tmp/assoc-fast.sh | Out-Null
}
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
function Start-Field([string]$Id) {
    Focus-Field $Id
    [void](Get-KeyMap -Expect $Ni[0])
    Clear-Field $Id
}

# Busy loops on the emulator. The script runs on the device; every stream is redirected, or "adb shell" never returns.
function Start-Load([int]$N) {
    if ($N -le 0) { return }
    $f = Join-Path ([System.IO.Path]::GetTempPath()) 'zy-load.sh'
    $text = "i=0`nwhile [ `$i -lt $N ]; do nohup yes > /dev/null 2>&1 < /dev/null &`ni=`$((i+1))`ndone`n"
    [System.IO.File]::WriteAllText($f, $text, (New-Object System.Text.UTF8Encoding($false)))
    Invoke-Adb push $f /data/local/tmp/zy-load.sh | Out-Null
    Remove-Item $f -ErrorAction SilentlyContinue
    Start-Process adb -ArgumentList '-s', $script:Serial, 'shell', 'sh /data/local/tmp/zy-load.sh' -WindowStyle Hidden -Wait
    $n = @((Invoke-Adb shell ps -A) | Where-Object { $_ -match ' yes\s*$' }).Count
    Write-Host "Start-Load: $n busy loops running"
}
function Stop-Load {
    Invoke-Adb shell pkill yes | Out-Null
    Invoke-Adb shell rm -f /data/local/tmp/zy-load.sh | Out-Null
    $n = @((Invoke-Adb shell ps -A) | Where-Object { $_ -match ' yes\s*$' }).Count
    Write-Host "Stop-Load: $n busy loops left"
}

$learnOff = Disable-Learning
Reset-Lang
Use-Keyboard 'dachen'
$null = $learnOff
$pass = 0; $fail = 0
Start-Load $Load
try {
    for ($n = 1; $n -le $Runs; $n++) {
        try {
            Start-Field 'trial'
            Tap-Keys $Ni
            Tap-Key 'SPACE'
            $c0 = Wait-Assoc $true
            $y0 = $c0.Cells[0][1]
            $texts = Tap-FirstWord 3
            $three = $texts[2]
            Start-Field 'trial'
            $map = Get-KeyMap
            $x0 = if ($TapX -gt 0) { $TapX } else { [int]$c0.Cells[0][0] }
            $fast = @()
            foreach ($k in $Ni) { $fast += ,$map[$k] }
            $fast += ,$map['SPACE']
            for ($i = 0; $i -lt 3; $i++) { $fast += ,@($x0, $y0) }
            foreach ($k in $Hao) { $fast += ,$map[$k] }
            $fast += ,$map['SPACE']
            Clear-Log
            Send-Taps $fast
            Start-Sleep -Milliseconds 1000
            $got = Read-Field 'trial'
            $exp = $three + $haoChar
            if ($got -ceq $exp) { $pass++; $st = 'PASS' } else { $fail++; $st = 'FAIL' }
            $logName = if ($st -eq 'FAIL') { "run-$n.log" } else { "pass-$n.log" }
            @(Invoke-Adb logcat -d -s ZhuyinKeys:D AndroidRuntime:E) | Set-Content -Path "$OutDir\$Tag\$logName" -Encoding UTF8
            $line = "run $n $st got='$got' expected='$exp' x0=$x0 y0=$y0 slow3='$three'"
        } catch {
            $fail++
            $line = "run $n ERROR $($_.Exception.Message)"
        }
        Add-Content -Path $resFile -Value $line -Encoding UTF8
        Write-Host $line
    }
} finally {
    Add-Content -Path $resFile -Value "TOTAL pass=$pass fail=$fail of $Runs" -Encoding UTF8
    Write-Host "TOTAL pass=$pass fail=$fail of $Runs"
    if ($Load -gt 0) { Stop-Load }
    Restore-Learning
}
