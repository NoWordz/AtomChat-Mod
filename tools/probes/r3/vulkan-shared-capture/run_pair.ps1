param(
    [ValidateSet('26.2', '26.3')]
    [string] $Target = '26.3',
    [ValidateSet('odd', 'even')]
    [string] $Viewport = 'odd',
    [switch] $LegacyFallback,
    [switch] $WithoutSubmissionBatch,
    [switch] $ValidateOnly,
    [switch] $CompileOnly,
    [string] $Tag = ''
)

$ErrorActionPreference = 'Stop'
$checkout = (Resolve-Path (Join-Path $PSScriptRoot '../../../..')).Path
$worktrees = Split-Path (Split-Path $checkout)
$runs = Join-Path $checkout 'build/r3-vulkan-shared-capture/runs'
$parent = Join-Path $worktrees 'atomchat-preview-r3/AtomChat-Main'
$libRoot = Join-Path $worktrees 'atomlib-r3-vulkan-batching/AtomLib'
$profiles = 'D:/Myworld/.minecraft/versions'
$java = 'C:/Program Files/Microsoft/jdk-25.0.5.21-hotspot/bin/java.exe'
$profile = if ($Target -eq '26.3') { Join-Path $profiles '26.3-Fabric 0.19.5' } else {
    Join-Path $profiles '26.2-AtomChat-Preview-r2'
}
$number = $Target.Replace('.', '')
$chat = Join-Path $checkout "build/r3-vulkan-shared-capture/jars/AtomChat-Fabric-$Target-v1.0.0-Preview.r3.jar"
$library = if ($LegacyFallback) {
    Join-Path $parent "build/r3-input-ports/maven/com/atom/lib/atomlib-$Target-fabric/0.8.0/atomlib-$Target-fabric-0.8.0.jar"
} else {
    Join-Path $libRoot "build/r3-vulkan-shared-capture/jars/AtomLib-Fabric-$Target-v0.8.2.jar"
}
$fixture = Join-Path $parent "build/r3-native/submission-counts-$number/saves/route-world"
$launcher = Join-Path $checkout 'tools/run_r3_perf_replay.py'
$referenceMods = Join-Path $parent "build/r3-native/submission-counts-$number/mods"
$fabricApi = @(Get-ChildItem -LiteralPath $referenceMods -Filter 'fabric-api-*.jar' -File)
if ($fabricApi.Count -ne 1) { throw "Expected one verified Fabric API JAR in $referenceMods." }
if ($Viewport -eq 'odd') {
    $width = '959'
    $height = '539'
} else {
    $width = '960'
    $height = '540'
}
if (-not $Tag) {
    $variant = if ($LegacyFallback) { 'fallback' } else { 'candidate' }
    if ($WithoutSubmissionBatch) { $variant += '-unbatched' }
    $timestamp = [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss')
    $Tag = "vk$number-$Viewport-$variant-$timestamp"
}
if ($Tag -notmatch '^[a-zA-Z0-9][a-zA-Z0-9-]*$') {
    throw 'Tag must use only ASCII letters, digits and hyphens.'
}
$common = @(
    '--launcher', $launcher, '--profile', $profile, '--java', $java,
    '--chat', $chat, '--library', $library, '--fixture', $fixture, '--extra-mod', $fabricApi[0].FullName,
    '--width', $width, '--height', $height, '--scale', '2', '--timeout', '150'
)
if (!$WithoutSubmissionBatch) { $common += '--vulkan-submission-batch' }
$runner = Join-Path $PSScriptRoot 'run.py'
$baseline = "$Tag-off"
$candidate = "$Tag-on"
if ($ValidateOnly) {
    python -B $runner @common $baseline --validate-only
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    python -B $runner @common $candidate --validate-only --vulkan-shared-backdrop
    exit $LASTEXITCODE
}

if ($CompileOnly) {
    python -B $runner @common "$Tag-compile" --compile-only
    exit $LASTEXITCODE
}

Write-Output "Running isolated Vulkan correctness pair $Tag"
python -B $runner @common $baseline
if ($LASTEXITCODE -ne 0) { throw "Pixel baseline failed. Check $runs/$baseline/launcher.log." }
python -B $runner @common $candidate --vulkan-shared-backdrop
if ($LASTEXITCODE -ne 0) { throw "Pixel candidate failed. Check $runs/$candidate/launcher.log." }
$compare = Join-Path $PSScriptRoot 'compare.py'
$mode = @()
if ($LegacyFallback) { $mode += '--fallback' }
python -B $compare (Join-Path $runs $baseline) (Join-Path $runs $candidate) @mode | Tee-Object (Join-Path $runs "$Tag-comparison.json")
exit $LASTEXITCODE
