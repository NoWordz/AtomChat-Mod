param(
    [ValidateSet('26.2','26.3')]
    [Parameter(Mandatory)]
    [string] $Target,
    [ValidateSet('odd','even')]
    [string] $Viewport = 'odd',
    [switch] $LegacyFallback,
    [switch] $CompileOnly,
    [switch] $Execute,
    [ValidatePattern('^[a-zA-Z0-9][a-zA-Z0-9-]*$')]
    [string] $Tag = ([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss'))
)

$ErrorActionPreference = 'Stop'
if ($CompileOnly -and $Execute) { throw 'Choose compile-only or native execution.' }
$checkout = (Resolve-Path (Join-Path $PSScriptRoot '../../../..')).Path
$trees = Split-Path (Split-Path $checkout)
$parent = Join-Path $trees 'atomchat-preview-r3/AtomChat-Main'
$libRoot = Join-Path $trees 'atomlib-r3-vulkan-region/AtomLib'
$profiles = 'D:/Myworld/.minecraft/versions'
$profile = if ($Target -eq '26.2') { Join-Path $profiles '26.2-AtomChat-Preview-r2' } else {
    Join-Path $profiles '26.3-Fabric 0.19.5'
}
$number = $Target.Replace('.', '')
$reference = Join-Path $parent "build/r3-native/submission-counts-$number"
$api = @(Get-ChildItem -LiteralPath (Join-Path $reference 'mods') -Filter 'fabric-api-*.jar' -File)
if ($api.Count -ne 1) { throw 'Expected one verified Fabric API input.' }
$library = if ($LegacyFallback) {
    Join-Path $parent "build/r3-input-ports/maven/com/atom/lib/atomlib-$Target-fabric/0.8.0/atomlib-$Target-fabric-0.8.0.jar"
} else {
    $release = Get-Content -LiteralPath (Join-Path $libRoot 'build/r3-vulkan-region/handoff.json') -Raw | ConvertFrom-Json
    $entries = @($release.targets | Where-Object {$_.minecraft -eq $Target})
    if ($entries.Count -ne 1) { throw "Expected one AtomLib candidate for $Target." }
    $entry = $entries[0]
    if ((Get-FileHash -LiteralPath $entry.jar -Algorithm SHA256).Hash -ne $entry.sha256) {
        throw "AtomLib candidate hash differs for $Target."
    }
    $entry.jar
}
$width, $height = if ($Viewport -eq 'odd') { '1279', '719' } else { '1280', '720' }
$root = Join-Path $checkout 'build/r3-vulkan-region/runs'
$runner = Join-Path $PSScriptRoot 'run.py'
$variant = if ($LegacyFallback) { 'fallback' } else { 'candidate' }
$base = "vk$number-$Viewport-$variant-$Tag"
$common = @(
    '--launcher', (Join-Path $checkout 'tools/run_r3_perf_replay.py'), '--profile', $profile,
    '--java', 'C:/Program Files/Microsoft/jdk-25.0.5.21-hotspot/bin/java.exe',
    '--chat', (Join-Path $checkout "build/r3-vulkan-region/final-jars/AtomChat-Fabric-$Target-v1.0.0-Preview.r3.jar"),
    '--library', $library, '--extra-mod', $api[0].FullName, '--fixture', (Join-Path $reference 'saves/route-world'),
    '--width', $width, '--height', $height, '--scale', '3', '--fps-limit', '60', '--timeout', '150'
)

if ($CompileOnly) {
    python -B $runner @common "$base-compile" --compile-only
    exit $LASTEXITCODE
}
if (!$Execute) {
    python -B $runner @common "$base-off" --validate-only
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    python -B $runner @common "$base-on" --validate-only --region
    exit $LASTEXITCODE
}

python -B $runner @common "$base-off"
if ($LASTEXITCODE -ne 0) { throw "Baseline failed. Check $root/$base-off/launcher.log." }
python -B $runner @common "$base-on" --region
if ($LASTEXITCODE -ne 0) { throw "Candidate failed. Check $root/$base-on/launcher.log." }
$flags = if ($LegacyFallback) { @('--fallback') } else { @() }
python -B (Join-Path $PSScriptRoot 'compare.py') (Join-Path $root "$base-off") (Join-Path $root "$base-on") @flags |
    Tee-Object (Join-Path $root "$base-comparison.json")
exit $LASTEXITCODE
