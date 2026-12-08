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
$library = if ($LegacyFallback) {
    Join-Path $parent "build/r3-input-ports/maven/com/atom/lib/atomlib-$Target-fabric/0.8.0/atomlib-$Target-fabric-0.8.0.jar"
} else {
    $handoff = Get-Content -LiteralPath (Join-Path $checkout 'build/r3-vulkan-retained-ink/handoff.json') -Raw | ConvertFrom-Json
    $entries = @($handoff.corrected_artifacts | Where-Object {$_.target -eq $Target})
    if ($entries.Count -ne 1) { throw "No verified retained reservation fix for $Target." }
    $entry = $entries[0]
    if ((Get-FileHash -LiteralPath $entry.atomlib.path -Algorithm SHA256).Hash -ne $entry.atomlib.sha256) {
        throw "The corrected AtomLib JAR differs from the pinned build for $Target."
    }
    $entry.atomlib.path
}
$width, $height = if ($Viewport -eq 'odd') { '1279', '719' } else { '1280', '720' }
$root = Join-Path $checkout 'build/r3-vulkan-retained-ink/runs'
$runner = Join-Path $PSScriptRoot 'run.py'
$variant = if ($LegacyFallback) { 'fallback' } else { 'candidate' }
$label = "vk$number-$Viewport-$variant-$Tag"
$chatJar = Join-Path $checkout "build/r3-vulkan-retained-ink/jars/AtomChat-Fabric-$Target-v1.0.0-Preview.r3.jar"
$fixedChat = (Get-Content -LiteralPath (Join-Path $checkout 'build/r3-vulkan-retained-ink/handoff.json') -Raw | ConvertFrom-Json).artifacts |
    Where-Object {$_.target -eq $Target}
if ((Get-FileHash -LiteralPath $chatJar -Algorithm SHA256).Hash -ne $fixedChat.chat.sha256) {
    throw "The AtomChat consumer JAR differs from the pinned build for $Target."
}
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
