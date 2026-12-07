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
if ($CompileOnly -and $Execute) { throw 'Choose one mode.' }
$checkout = (Resolve-Path (Join-Path $PSScriptRoot '../../../..')).Path
$trees = Split-Path (Split-Path $checkout)
$parent = Join-Path $trees 'atomchat-preview-r3/AtomChat-Main'
$profiles = 'D:/Myworld/.minecraft/versions'
$profile = if ($Target -eq '26.2') { Join-Path $profiles '26.2-AtomChat-Preview-r2' } else {
    Join-Path $profiles '26.3-Fabric 0.19.5'
}
$number = $Target.Replace('.', '')
$reference = Join-Path $parent "build/r3-native/submission-counts-$number"
$api = @(Get-ChildItem -LiteralPath (Join-Path $reference 'mods') -Filter 'fabric-api-*.jar' -File)
if ($api.Count -ne 1) { throw 'Expected one verified Fabric API input.' }
$libRoot = Join-Path $trees 'atomlib-r3-vulkan-region/AtomLib'
$library = if ($LegacyFallback) {
    Join-Path $parent "build/r3-input-ports/maven/com/atom/lib/atomlib-$Target-fabric/0.8.0/atomlib-$Target-fabric-0.8.0.jar"
} else {
    Join-Path $libRoot "build/r3-vulkan-retained-text-hud/jars/AtomLib-Fabric-$Target-v0.8.2.jar"
}
$width, $height = if ($Viewport -eq 'odd') { '1279', '719' } else { '1280', '720' }
$root = Join-Path $checkout 'build/r3-vulkan-retained-text-hud/runs'
$runner = Join-Path $PSScriptRoot 'run.py'
$variant = if ($LegacyFallback) { 'fallback' } else { 'candidate' }
$label = "vk$number-$Viewport-$variant-$Tag"
$chatJar = Join-Path $checkout "build/r3-vulkan-retained-text-hud/jars/AtomChat-Fabric-$Target-v1.0.0-Preview.r3.jar"
$common = @(
    '--launcher', (Join-Path $checkout 'tools/run_r3_perf_replay.py'), '--profile', $profile,
    '--java', 'C:/Program Files/Microsoft/jdk-25.0.5.21-hotspot/bin/java.exe',
    '--chat', $chatJar,
    '--library', $library, '--extra-mod', $api[0].FullName, '--fixture', (Join-Path $reference 'saves/route-world'),
    '--width', $width, '--height', $height, '--scale', '2', '--fps-limit', '60', '--timeout', '150'
)

if ($CompileOnly) {
    python -B $runner @common "$label-compile" --compile-only
    exit $LASTEXITCODE
}
if (!$Execute) {
    python -B $runner @common $label --validate-only
    exit $LASTEXITCODE
}
python -B $runner @common $label
if ($LASTEXITCODE -ne 0) { throw "Native replay failed. Check $root/$label/launcher.log." }
$flags = if ($LegacyFallback) { @('--fallback') } else { @() }
python -B (Join-Path $PSScriptRoot 'compare.py') (Join-Path $root $label) @flags |
    Tee-Object (Join-Path $root "$label-comparison.json")
exit $LASTEXITCODE
