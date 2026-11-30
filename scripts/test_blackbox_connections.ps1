$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'collect-blackbox-connections.ps1')
function Assert-True([bool]$Value, [string]$Message) { if (-not $Value) { throw $Message } }
$fixture = @'
ACTIVITY MANAGER BINDER PROXY STATE (dumpsys activity binder-proxies)
Top proxy interface names held by SYSTEM
    #1: android.media.IPlayer x6050
    #2: private.account.Token x9000
    #3: android.content.IIntentReceiver x42
 Counts of Binder Proxies held by SYSTEM
    UID 10478, binder count = 6100, package(s)= com.moodtools.hub.nonroot;
    UID 10479, binder count = 123, package(s)= unrelated.private.app;
'@
$parsed = ConvertTo-JesterBinderSnapshot $fixture 10478
Assert-True ($parsed.status -eq 'available' -and $parsed.targetUidCount -eq 6100) 'Wrong UID count'
Assert-True ($parsed.globalInterfaces.Count -eq 2) 'Non-allowlisted interface retained'
$repeated = ConvertTo-JesterBinderSnapshot ($fixture + ("`n    #4: android.media.IPlayer x6050" * 1000)) 10478
Assert-True ($repeated.globalInterfaces.Count -eq 2) 'Repeated interfaces must not expand the report'
$text = $parsed | ConvertTo-Json -Depth 5 -Compress
Assert-True ($text -notmatch 'private|10479|unrelated') 'Unrelated/private data exported'
$absent = ConvertTo-JesterBinderSnapshot $fixture 10999
Assert-True ($absent.status -eq 'target_not_listed' -and $null -eq $absent.targetUidCount) 'Absent UID must not become zero'
$denied = ConvertTo-JesterBinderSnapshot 'Permission Denial: private app' 10478
Assert-True ($denied.status -eq 'permission_denied' -and $null -eq $denied.targetUidCount) 'Permission refusal misclassified'
$unknown = ConvertTo-JesterBinderSnapshot 'OEM unsupported output private-token' 10478
Assert-True ($unknown.status -eq 'unavailable') 'Unsupported output must stay unavailable'
$zero = ConvertTo-JesterBinderSnapshot ($fixture -replace 'binder count = 6100', 'binder count = 0') 10478
Assert-True ($zero.status -eq 'available' -and $zero.targetUidCount -eq 0) 'Explicit zero not preserved'
$processFixture = @'
UID PID NAME
10478 101 com.moodtools.hub.nonroot
u0_a478 102 com.moodtools.hub.nonroot:p3
10478 103 com.moodtools.hub.nonroot:black_box
10478 104 private-renamed-guest
10479 105 unrelated.private.app
u1_a478 106 wrong-profile
'@
$processes = @(ConvertTo-JesterProcessSnapshot $processFixture 10478 'com.moodtools.hub.nonroot')
Assert-True ($processes.Count -eq 4) 'Shared UID process filtering failed'
Assert-True ($processes[1].role -eq 'guest_slot' -and $processes[3].role -eq 'other_same_uid_process') 'Process roles incorrect'
Assert-True (($processes | ConvertTo-Json -Compress) -notmatch 'private|wrong-profile|105|106') 'Raw process names or unrelated processes retained'
$source = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'collect-blackbox-connections.ps1') -Raw
Assert-True ($source.Contains("'activity', 'binder-proxies')")) 'Missing system-side dump'
Assert-True (-not $source.Contains("'binder-proxies', `"`$targetUid`"")) 'Do not use UID-specific dump: Android forces GC there'
Assert-True (-not ($source -match "'logcat'|'force-stop'|'setprop'|'su'|'install'")) 'Unexpected mutating/raw-log command'
$powershellPath = (Get-Process -Id $PID).Path
$success = Invoke-JesterReadOnlyAdb -AdbPath $powershellPath -AdbTarget @() -CommandArguments @('-NoProfile', '-Command', '[Console]::WriteLine(123)')
Assert-True ($success.status -eq 'ok' -and $success.text.Trim() -eq '123') 'Native process wrapper failed'
$failure = Invoke-JesterReadOnlyAdb -AdbPath $powershellPath -AdbTarget @() -CommandArguments @('-NoProfile', '-Command', '[Console]::Error.WriteLine(456); exit 2')
Assert-True ($failure.status -eq 'command_failed' -and $failure.text -eq '') 'Command errors must not expose raw output'
Write-Host 'PASS: parser privacy, UID isolation, unsupported/zero handling, and read-only command checks.'
