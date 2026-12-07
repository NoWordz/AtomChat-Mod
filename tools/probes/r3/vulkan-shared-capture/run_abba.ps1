param(
    [ValidateSet('26.2', '26.3')]
    [Parameter(Mandatory)]
    [string] $Target,
    [ValidatePattern('^[a-zA-Z0-9][a-zA-Z0-9-]*$')]
    [string] $Tag = ([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss')),
    [switch] $Attribution,
    [switch] $ValidateOnly
)

$ErrorActionPreference = 'Stop'
$checkout = (Resolve-Path (Join-Path $PSScriptRoot '../../../..')).Path
$worktrees = Split-Path (Split-Path $checkout)
$parent = Join-Path $worktrees 'atomchat-preview-r3/AtomChat-Main'
$libraryRoot = Join-Path $worktrees 'atomlib-r3-vulkan-batching/AtomLib/build/r3-vulkan-shared-capture/jars'
$javaRoot = 'C:/Program Files/Microsoft/jdk-25.0.5.21-hotspot/bin'
$profiles = 'D:/Myworld/.minecraft/versions'
$profile = if ($Target -eq '26.2') { Join-Path $profiles '26.2-AtomChat-Preview-r2' } else {
    Join-Path $profiles '26.3-Fabric 0.19.5'
}
$number = $Target.Replace('.', '')
$fixtureRun = Join-Path $parent "build/r3-native/submission-counts-$number"
$api = @(Get-ChildItem -LiteralPath (Join-Path $fixtureRun 'mods') -File -Filter 'fabric-api-*.jar')
if ($api.Count -ne 1) { throw 'Expected a single verified Fabric API JAR' }
$series = if ($Attribution) { 'attribution' } else { 'abba' }
$out = Join-Path $checkout "build/r3-vulkan-shared-capture/$series/$Target/$Tag"
$launcher = Join-Path $checkout 'tools/run_r3_perf_replay.py'
$summarizer = Join-Path $checkout 'tools/summarize_r3_perf_replay.py'
$common = @(
    '--profile', $profile, '--java', "$javaRoot/java.exe", '--backend', 'vulkan',
    '--chat', (Join-Path $checkout "build/r3-vulkan-shared-capture/jars/AtomChat-Fabric-$Target-v1.0.0-Preview.r3.jar"),
    '--library', (Join-Path $libraryRoot "AtomLib-Fabric-$Target-v0.8.2.jar"),
    '--extra-mod', $api[0].FullName, '--fixture', (Join-Path $fixtureRun 'saves/route-world'),
    '--modern-probe', '--width', '1280', '--height', '720', '--scale', '3',
    '--fps-limit', '260', '--timeout', '180', '--out', $out, '--component-timing-only'
)

$trials = if ($Attribution) {
    @('off-1', 'shared-1', 'combined-1', 'batch-1', 'batch-2', 'combined-2', 'shared-2', 'off-2')
} else {
    @('off-1', 'on-1', 'on-2', 'off-2')
}
foreach ($trial in $trials) {
    $mode = @()
    if ($trial -match '^(on|shared|combined)-') { $mode += '--vulkan-shared-backdrop' }
    if ($trial -match '^(batch|combined)-') { $mode += '--vulkan-submission-batch' }
    if ($ValidateOnly) { $mode += '--validate-only' }
    Write-Output ("{0:o} {1} {2}" -f [DateTimeOffset]::Now, $Target, $trial)
    python -B $launcher $trial @common @mode
    if ($LASTEXITCODE -ne 0) { throw "Replay failed for $Target $trial at $out." }

    if (!$ValidateOnly -and !$Attribution -and $trial -in @('on-1', 'off-2')) {
        $pair = $trial.Split('-')[1]
        python -B $summarizer "$out/off-$pair" "$out/on-$pair" --compare-shared-backdrop --jfr "$javaRoot/jfr.exe" --out "$out/pair-$pair.json"
        if ($LASTEXITCODE -ne 0) { throw "Replay pair $pair failed input comparison at $out." }
        Write-Output "Verified $Target pair $pair at $out/pair-$pair.json"
    }
}

if (!$ValidateOnly -and $Attribution) {
    $paths = @($trials | ForEach-Object { Join-Path $out $_ })
    python -B $summarizer @paths --compare-vulkan-attribution --jfr "$javaRoot/jfr.exe" --out "$out/attribution.json"
    if ($LASTEXITCODE -ne 0) { throw "Vulkan attribution failed input comparison at $out." }
}
