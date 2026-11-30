<#
.SYNOPSIS
    Runs the OCR benchmark on the synthetic certificate set (Feature 3.2, AC-1.5) and writes build/ocr-bench.md.

.DESCRIPTION
    Builds the engine image from ocr/Dockerfile, starts it with the limits of the Compose service (1 CPU, 768 MB,
    read-only root, tmpfs /tmp) and reads 72 synthetic certificates: 12 templates, twice each, in three conditions
    (scan, skewed scan with a stamp and noise, phone-like photo); half of the scans are two-page PDFs. The report
    gives the character error rate per condition, the time per document and the go/no-go of AC-1.5.
    Feature 3.3.1 added a fourth condition, scans skewed by 5, 10 or 15 degrees (96 documents), and the comparison
    of an engine without and with OCR_PREPROCESS (deskew and contrast) against the go/no-go of its AC-1.4.
    Runs outside the gate (about 15 minutes per engine). Needs Docker.

.PARAMETER Preprocess
    Compare (default) reads the set with OCR_PREPROCESS off, then on, and adds the comparison; Off or On reads it
    once with that setting. With -Fields or -Private and no -Preprocess, the set is read once with the engine
    default (On), so the field figures match what the application receives.

.PARAMETER Export
    Also writes sample inputs (scan, stamped scan, photo, scanned PDF, text-layer PDF, a decompression bomb header)
    to this directory, for the manual verification of Feature 3.2.

.PARAMETER Private
    Also reads every PNG, JPEG, WEBP and PDF file of this directory and writes only aggregates (count, outcome per
    format and source, time, confidence) to build/ocr-bench-private.md. No file name or text is written anywhere;
    keep the directory outside the repository.

.PARAMETER Fields
    Also scores the field extraction of the backend (AC-3.5): the engine answers go to build/ocr-bench-readings.json
    (and readings.json in the -Private directory), then the backend's FieldBench appends the share of documents with
    field accuracy of at least 0.9 per condition and the exact-match rate per field to build/ocr-bench.md (and the
    same aggregates of the private files, scored against truth.json there, to build/ocr-bench-private.md).

.EXAMPLE
    .\tools\ocr-bench.ps1
    .\tools\ocr-bench.ps1 -Export build\ocr-samples
    .\tools\ocr-bench.ps1 -Private D:\Secrets\ocr-samples -Fields
#>
[CmdletBinding()]
param(
    [ValidateSet('Compare', 'Off', 'On')]
    [string]$Preprocess = 'Compare',
    [string]$Export,
    [string]$Private,
    [switch]$Fields
)

$root = Split-Path -Parent $PSScriptRoot
$mvnw = Join-Path $root 'backend\mvnw.cmd'
$log = Join-Path $root 'build\ocr-bench.log'
New-Item -ItemType Directory -Force (Join-Path $root 'build') | Out-Null

docker info --format '{{.ServerVersion}}' *> $null
if ($LASTEXITCODE -ne 0) { throw 'Docker is not running; the benchmark starts the engine container.' }
if ($Private) {
    $fullPrivate = (Resolve-Path $Private).Path
    if ($fullPrivate.StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'The private samples must stay outside the repository.'
    }
}

if (($Fields -or $Private) -and -not $PSBoundParameters.ContainsKey('Preprocess')) { $Preprocess = 'On' }
$properties = @('-Pbench', '-Dtest=NoUnit', '-Dsurefire.failIfNoSpecifiedTests=false',
    "-Docr.bench.preprocess=$($Preprocess.ToLowerInvariant())")
if ($Export) { $properties += "-Docr.bench.export=$([IO.Path]::GetFullPath((Join-Path (Get-Location) $Export)))" }
if ($Private) { $properties += "-Docr.bench.private=$fullPrivate" }
if ($Fields) { $properties += '-Docr.bench.fields=true' }

$start = Get-Date
Write-Host "$(Get-Date -Format 'HH:mm:ss') OCR benchmark (log: build\ocr-bench.log)..."
& $mvnw -o -f (Join-Path $root 'ocr\pom.xml') @properties verify *> $log
$ok = $LASTEXITCODE -eq 0
if ($ok -and $Fields) {
    Write-Host "$(Get-Date -Format 'HH:mm:ss') field accuracy (log: build\field-bench.log)..."
    $bench = @('-Dtest=FieldBench', '-Dsurefire.failIfNoSpecifiedTests=false', '-Djacoco.skip=true')
    if ($Private) { $bench += "-Dfield.bench.private=$fullPrivate" }
    & $mvnw -o -f (Join-Path $root 'backend\pom.xml') @bench test *> (Join-Path $root 'build\field-bench.log')
    $ok = $LASTEXITCODE -eq 0
    if ($Private) { Remove-Item (Join-Path $fullPrivate 'readings.json') -ErrorAction SilentlyContinue }
}
Write-Host ("$(Get-Date -Format 'HH:mm:ss') {0} in {1:N0} min" -f $(if ($ok) { 'done' } else { 'FAILED' }),
    ((Get-Date) - $start).TotalMinutes)
$report = Join-Path $root 'build\ocr-bench.md'
if (Test-Path $report) { Get-Content $report -Encoding utf8 }
if ($Private -and (Test-Path (Join-Path $root 'build\ocr-bench-private.md'))) {
    Get-Content (Join-Path $root 'build\ocr-bench-private.md') -Encoding utf8
}
if (-not $ok) {
    Select-String -Path $log -Pattern '^\[ERROR\]' | Select-Object -First 10 | ForEach-Object { $_.Line }
    exit 1
}
