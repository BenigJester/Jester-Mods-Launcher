[CmdletBinding()]
param(
    [ValidatePattern('^[A-Za-z0-9_.:-]{1,128}$')][string]$Serial,
    [ValidateSet('com.moodtools.hub.nonroot', 'com.moodtools.hub.nonroot.debug')]
    [string]$PackageName = 'com.moodtools.hub.nonroot',
    [ValidateRange(0, 9999)][int]$UserId = 0,
    [ValidateRange(15, 600)][int]$DurationSeconds = 240,
    [ValidateRange(5, 60)][int]$IntervalSeconds = 15,
    [string]$OutputDirectory
)

# Dot-source for parser tests; doing so never contacts a phone or creates files.
function ConvertTo-JesterBinderSnapshot {
    param([string]$Text, [int]$TargetUid)
    $result = [ordered]@{ status = 'unavailable'; targetUidCount = $null; globalInterfaces = @() }
    if ($Text -match '(?i)permission denial|permission denied') {
        $result.status = 'permission_denied'
        return [pscustomobject]$result
    }
    if ($Text -notmatch 'ACTIVITY MANAGER BINDER PROXY STATE') { return [pscustomobject]$result }
    $result.status = 'target_not_listed'
    $seenInterfaces = @{}
    $allow = @('android.app.IServiceConnection', 'android.content.IIntentReceiver',
        'android.media.IPlayer', 'android.media.IAudioFocusDispatcher',
        'android.media.IAudioPolicyCallback', 'android.media.IRecordingConfigDispatcher',
        'android.net.INetworkActivityListener', 'android.hardware.display.IDisplayManagerCallback',
        'android.view.IWindow', 'android.view.IWindowSessionCallback',
        'android.os.IRemoteCallback', 'android.app.IApplicationThread')
    foreach ($line in ($Text -split '\r?\n')) {
        if ($line -match '^\s*UID\s+(\d+),\s*binder count\s*=\s*(\d+)(?:,|\s*$)') {
            if ([long]$Matches[1] -eq $TargetUid) {
                $result.status = 'available'
                $result.targetUidCount = [long]$Matches[2]
            }
        } elseif ($line -match '^\s*#\d+:\s+([A-Za-z0-9_.$]+)\s+x(\d+)\s*$' -and
            $allow -ccontains $Matches[1] -and -not $seenInterfaces.ContainsKey($Matches[1])) {
            $seenInterfaces[$Matches[1]] = $true
            $result.globalInterfaces += [pscustomobject]@{ name = $Matches[1]; count = [long]$Matches[2] }
        }
    }
    return [pscustomobject]$result
}

function ConvertTo-JesterProcessSnapshot {
    param([string]$Text, [int]$TargetUid, [string]$LauncherPackage)
    $escaped = [regex]::Escape($LauncherPackage)
    foreach ($line in ($Text -split '\r?\n')) {
        if ($line -notmatch '^\s*(\d+|u\d+_a\d+)\s+(\d+)\s+(\S+)\s*$') { continue }
        $uidText = $Matches[1]; $processId = [long]$Matches[2]; $name = $Matches[3]
        $numericUid = if ($uidText -match '^u(\d+)_a(\d+)$') {
            [long]$Matches[1] * 100000 + 10000 + [long]$Matches[2]
        } else { [long]$uidText }
        if ($numericUid -ne $TargetUid) { continue }
        # No arbitrary process names are exported, including renamed guests/shared-UID apps.
        $role = if ($name -ceq $LauncherPackage) { 'launcher' }
            elseif ($name -match "^${escaped}:p[0-9]+$") { 'guest_slot' }
            elseif ($name -match "^${escaped}:(black_box|server)$") { 'compatibility_service' }
            else { 'other_same_uid_process' }
        [pscustomobject]@{ pid = $processId; role = $role }
    }
}

function Invoke-JesterReadOnlyAdb {
    param([string]$AdbPath, [string[]]$AdbTarget, [string[]]$CommandArguments)
    $info = New-Object System.Diagnostics.ProcessStartInfo
    $info.FileName = $AdbPath
    $info.Arguments = ((@($AdbTarget) + $CommandArguments) | ForEach-Object { '"' + $_ + '"' }) -join ' '
    $info.UseShellExecute = $false
    $info.CreateNoWindow = $true
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $process = [System.Diagnostics.Process]::Start($info)
    try {
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        if (-not $process.WaitForExit(8000)) {
            $process.Kill()
            $process.WaitForExit()
            return [pscustomobject]@{ status = 'timeout'; text = '' }
        }
        $text = $stdout.GetAwaiter().GetResult()
        # Never print/save raw command errors or dumps (they can name unrelated apps).
        $null = $stderr.GetAwaiter().GetResult()
        if ($process.ExitCode -ne 0) { return [pscustomobject]@{ status = 'command_failed'; text = '' } }
        if ($text.Length -gt 2MB) { return [pscustomobject]@{ status = 'output_too_large'; text = '' } }
        return [pscustomobject]@{ status = 'ok'; text = $text }
    } finally { $process.Dispose() }
}

function Start-JesterConnectionCapture {
    $ErrorActionPreference = 'Stop'
    $adbCommand = Get-Command adb.exe -ErrorAction SilentlyContinue
    $adbPath = if ($adbCommand) { $adbCommand.Source } else {
        Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
    }
    if (-not (Test-Path -LiteralPath $adbPath -PathType Leaf)) { throw 'Install Android Platform Tools first (adb.exe).' }
    $target = if ($Serial) { @('-s', $Serial) } else { @() }
    $package = Invoke-JesterReadOnlyAdb -AdbPath $adbPath -AdbTarget $target -CommandArguments @('shell', 'cmd', 'package', 'list', 'packages', '-U', '--user', "$UserId", $PackageName)
    $packageMatch = [regex]::Match($package.text,
        '(?m)^package:' + [regex]::Escape($PackageName) + '\s+uid:(\d+)\s*\r?$')
    if ($package.status -ne 'ok' -or -not $packageMatch.Success) {
        throw 'Cannot find the launcher on one authorized phone. Check USB debugging, the installed package, and -Serial if multiple phones are connected.'
    }
    $targetUid = [int]$packageMatch.Groups[1].Value
    if ($targetUid % 100000 -lt 10000 -or [math]::Floor($targetUid / 100000) -ne $UserId) {
        throw 'Refusing to capture a system UID or a different Android user.'
    }
    if (-not $OutputDirectory) {
        $OutputDirectory = Join-Path ([IO.Path]::GetTempPath()) ('Jester-connection-check-' + [guid]::NewGuid().ToString('N'))
    }
    $null = New-Item -ItemType Directory -Path $OutputDirectory -Force
    $output = Join-Path (Resolve-Path -LiteralPath $OutputDirectory).Path ('Jester-connections-' + [guid]::NewGuid().ToString('N') + '.jsonl')
    $stream = [IO.File]::Open($output, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::Read)
    $writer = New-Object IO.StreamWriter($stream, (New-Object Text.UTF8Encoding($false)))
    $watch = [Diagnostics.Stopwatch]::StartNew()
    try {
        $writer.WriteLine((@{ schema = 1; package = $PackageName; targetUid = $targetUid;
            notes = 'Read-only capture. targetUidCount covers all launcher UID processes. globalInterfaces are system-wide context, NOT attributed to this launcher. Missing values are unavailable, not zero. No raw dumps/logcat or arbitrary process names retained.' } | ConvertTo-Json -Compress))
        $writer.Flush()
        Write-Host 'Now open the affected game through Jester Mods and play until it closes. Keep the phone connected.'
        Write-Host "Saving a filtered report to: $output"
        # At most 121 samples; no raw output files, settings changes, forced GC, or automatic game launch.
        for ($sample = 0; $sample -le 120; $sample++) {
            $dump = Invoke-JesterReadOnlyAdb -AdbPath $adbPath -AdbTarget $target -CommandArguments @('shell', 'dumpsys', '-t', '5', 'activity', 'binder-proxies')
            $binder = ConvertTo-JesterBinderSnapshot $dump.text $targetUid
            $processes = Invoke-JesterReadOnlyAdb -AdbPath $adbPath -AdbTarget $target -CommandArguments @('shell', 'ps', '-A', '-o', 'UID,PID,NAME')
            $entry = [ordered]@{ utc = [DateTime]::UtcNow.ToString('o'); elapsedMs = $watch.ElapsedMilliseconds;
                binderCommand = $dump.status; binder = $binder; processCommand = $processes.status;
                processes = @(ConvertTo-JesterProcessSnapshot $processes.text $targetUid $PackageName | Select-Object -First 64) }
            $writer.WriteLine(($entry | ConvertTo-Json -Depth 6 -Compress))
            $writer.Flush()
            Write-Host ("Sample {0}: connection count = {1} ({2})" -f $sample, $binder.targetUidCount, $binder.status)
            if ($watch.Elapsed.TotalSeconds -ge $DurationSeconds) { break }
            Start-Sleep -Seconds ([math]::Min($IntervalSeconds, [math]::Max(1, [math]::Ceiling($DurationSeconds - $watch.Elapsed.TotalSeconds))))
        }
    } finally { $writer.Dispose(); $watch.Stop() }
    Write-Host "Done. Share this report together with the game's normal Diagnostics report: $output"
}

if ($MyInvocation.InvocationName -ne '.') { Start-JesterConnectionCapture }
