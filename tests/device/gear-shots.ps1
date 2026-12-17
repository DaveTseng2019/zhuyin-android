# Screenshots of the gear on the empty candidate bar: light, dark and density 480 (the A52s setting).
# Each shot is saved whole and cropped around the bar (shots\gear-*-bar.png, enlarged 2x) to look at by hand.
# The density and the dark mode are put back at the end, also after an error. Only adb with -s <serial> (see lib.ps1).
# Usage: powershell -File tests\device\gear-shots.ps1 [-AppendTo <result.txt>]
param(
    [string]$AppendTo = '',
    [int]$TimeoutSeconds = 600
)

. "$PSScriptRoot\lib.ps1"
Add-Type -AssemblyName System.Drawing
Set-Deadline $TimeoutSeconds
Start-Result "$script:Out\result-gear-shots.txt"

$S = @{ Ni = @('ㄋ', 'ㄧ', 'ˇ') }

# Show an empty bar in the trial box and save the whole shot and a crop around the bar.
function Show-Gear([string]$Name) {
    Focus-Field 'trial'
    [void](Get-KeyMap -Expect $S.Ni[0])
    Clear-Field 'trial'
    $c = Get-EmptyBar -Key $S.Ni[0]
    Start-Sleep -Milliseconds 600
    $p = Save-Shot $Name
    if ($c -and $c.Gear[0] -gt 0) {
        $img = [System.Drawing.Bitmap]::FromFile($p)
        try {
            $dens = [int]([regex]::Match(((Invoke-Adb shell wm density) -join ' '), '(\d+)\s*$').Groups[1].Value)
            if ($dens -le 0) { $dens = 420 }
            $barH = [int](52 * $dens / 160)
            $x = 0
            $y = [math]::Max(0, $c.Gear[1] - [int]($barH * 0.8))
            $w = [math]::Min($img.Width, [int](420 * $dens / 160))
            $h = [math]::Min($img.Height - $y, [int]($barH * 1.6))
            $crop = New-Object System.Drawing.Bitmap ($w * 2), ($h * 2)
            $g = [System.Drawing.Graphics]::FromImage($crop)
            $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::NearestNeighbor
            $g.DrawImage($img, (New-Object System.Drawing.Rectangle 0, 0, ($w * 2), ($h * 2)), (New-Object System.Drawing.Rectangle $x, $y, $w, $h), [System.Drawing.GraphicsUnit]::Pixel)
            $g.Dispose()
            $crop.Save("$script:Out\shots\$Name-bar.png", [System.Drawing.Imaging.ImageFormat]::Png)
            $crop.Dispose()
        } finally { $img.Dispose() }
    }
    return @{ State = $c; Path = $p }
}

try {
    Clear-Log
    Use-Keyboard 'dachen'

    $r = Show-Gear 'gear-light'
    Assert-True 'gshots/1 候選列空白有齒輪（淺色）' ($r.State -and $r.State.Count -eq 0 -and $r.State.Gear[0] -gt 0) "gear=$($r.State.Gear -join ',') $($r.Path)"

    Invoke-Adb shell cmd uimode night yes | Out-Null
    Start-Sleep -Milliseconds 1500
    $r = Show-Gear 'gear-dark'
    Assert-True 'gshots/2 候選列空白有齒輪（深色）' ($r.State -and $r.State.Count -eq 0 -and $r.State.Gear[0] -gt 0) "gear=$($r.State.Gear -join ',') $($r.Path)"
    Invoke-Adb shell cmd uimode night no | Out-Null
    Start-Sleep -Milliseconds 1500

    Invoke-Adb shell wm density 480 | Out-Null
    Start-Sleep -Milliseconds 2500
    Use-Keyboard 'dachen'
    $r = Show-Gear 'gear-d480'
    Assert-True 'gshots/3 候選列空白有齒輪（density 480）' ($r.State -and $r.State.Count -eq 0 -and $r.State.Gear[0] -gt 0) "gear=$($r.State.Gear -join ',') $($r.Path)"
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
        $text = "`r`n--- gear-shots.ps1 ---`r`n" + ($script:Results -join "`r`n") + "`r`n"
        [System.IO.File]::AppendAllText($AppendTo, $text, (New-Object System.Text.UTF8Encoding($false)))
    }
    Write-Host "TOTAL pass=$pass fail=$fail"
}
