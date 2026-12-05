<#
.SYNOPSIS
    Builds the labelled set of the recognition models (Feature 3.4, story 3.4.2): build/ml/synthetic.csv or the real
    set inside a private directory.

.DESCRIPTION
    -Synthetic generates certificates from 45 templates (five issuer kinds, three layouts, three font sets, one and two
    pages), issuers from ocr/src/test/resources/dataset/issuers.txt and dates in four formats, under seven conditions
    (scan, stamped scan, photo, skewed scan, blur, low JPEG quality, uneven light). The engine image reads them with
    OCR_PREPROCESS on, as in Compose (ocr MlDataset, -Workers engines in parallel, 1 CPU each); the backend extractor
    finds the fields and adds the reading features (backend DatasetRows); ml/dataset.py labels every found field
    and writes build/ml/synthetic.csv, then prints the not-found and wrong shares per condition.
    The readings are appended to build/ml/synthetic-readings.jsonl, so an interrupted run resumes where it stopped.
    About 9 s per document and engine: 3000 documents take about 4 hours with two workers.

    -Private reads every file under P1 ... Pn of a directory outside the repository the same way; readings, rows,
    logs and real.csv stay in <dir>/ml. The first run ends by asking for the labelling tool (python ml/label.py
    <dir>), which shows the fields read; once truth.json exists, a new run writes <dir>/ml/real.csv and only counts
    to build/ml/real-summary.md. Needs Docker and Python 3.12 or later.

.PARAMETER Synthetic
    Builds the synthetic set.

.PARAMETER Count
    Number of synthetic certificates (default 3000).

.PARAMETER Workers
    Engine containers read in parallel (default 2; each takes 1 CPU and 768 MB).

.PARAMETER Private
    Directory with the private certificates in P1 ... Pn; must lie outside the repository.

.EXAMPLE
    .\tools\ml-dataset.ps1 -Synthetic -Count 200
    .\tools\ml-dataset.ps1 -Private D:\Secrets\awards
#>
[CmdletBinding()]
param(
    [switch]$Synthetic,
    [int]$Count = 3000,
    [ValidateRange(1, 8)]
    [int]$Workers = 2,
    [string]$Private
)

$root = Split-Path -Parent $PSScriptRoot
$mvnw = Join-Path $root 'backend\mvnw.cmd'
$python = (Get-Command python -ErrorAction SilentlyContinue).Source
if (-not ($Synthetic -xor [bool]$Private)) { throw 'Give either -Synthetic or -Private <dir>.' }
if (-not $python) { throw 'Python 3.12 or later is needed (python on PATH).' }
docker info --format '{{.ServerVersion}}' *> $null
if ($LASTEXITCODE -ne 0) { throw 'Docker is not running; the dataset run starts the engine containers.' }

if ($Private) {
    if (-not (Test-Path -LiteralPath $Private -PathType Container)) {
        throw "The private directory $Private does not exist or is not a directory."
    }
    $dir = (Resolve-Path -LiteralPath $Private).Path
    $inside = $dir.TrimEnd('\') + '\'
    if ($inside.StartsWith($root.TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw 'The private directory must stay outside the repository.'
    }
    $out = Join-Path $dir 'ml'
    $readings = Join-Path $out 'readings.jsonl'
    $rows = Join-Path $out 'rows.jsonl'
    $engine = @("-Dml.private=$dir")
} else {
    $out = Join-Path $root 'build\ml'
    $readings = Join-Path $out 'synthetic-readings.jsonl'
    $rows = Join-Path $out 'synthetic-rows.jsonl'
    $engine = @("-Dml.out=$out", "-Dml.count=$Count")
}
New-Item -ItemType Directory -Force $out | Out-Null
$ocrLog = Join-Path $out 'dataset-ocr.log'
$rowsLog = Join-Path $out 'dataset-rows.log'

$start = Get-Date
Write-Host "$(Get-Date -Format 'HH:mm:ss') reading with the engine ($Workers workers; log $ocrLog)..."
$properties = @('-Pbench', '-Dtest=NoUnit', '-Dsurefire.failIfNoSpecifiedTests=false',
    '-Dfailsafe.includes=**/MlDataset.java', "-Dml.workers=$Workers") + $engine
& $mvnw -o -f (Join-Path $root 'ocr\pom.xml') @properties verify *> $ocrLog
if ($LASTEXITCODE -ne 0) {
    Select-String -Path $ocrLog -Pattern '^\[ERROR\]|^Dataset: (?!skipped )' | Select-Object -First 10 |
        ForEach-Object { $_.Line }
    exit 1
}
if ($Private) {
    Get-Content -LiteralPath (Join-Path $out 'skipped.txt') -Encoding utf8
}
Select-String -Path $ocrLog -Pattern '^Dataset: \d+ read' | Select-Object -Last 1 | ForEach-Object { $_.Line }

Write-Host "$(Get-Date -Format 'HH:mm:ss') extracting the fields (log $rowsLog)..."
$extract = @('-Dtest=DatasetRows', '-Dsurefire.failIfNoSpecifiedTests=false', '-Djacoco.skip=true',
    "-Dml.readings=$readings", "-Dml.rows=$rows")
& $mvnw -o -f (Join-Path $root 'backend\pom.xml') @extract test *> $rowsLog
if ($LASTEXITCODE -ne 0) {
    Select-String -Path $rowsLog -Pattern '^\[ERROR\]' | Select-Object -First 10 | ForEach-Object { $_.Line }
    exit 1
}

if ($Private) {
    if (-not (Test-Path -LiteralPath (Join-Path $dir 'truth.json'))) {
        Write-Host "Fields read. Label the documents with: python ml\label.py `"$dir`", then run this again."
        exit 0
    }
    & $python (Join-Path $root 'ml\dataset.py') private --dir $dir
} else {
    & $python (Join-Path $root 'ml\dataset.py') synthetic --rows $rows --out (Join-Path $out 'synthetic.csv')
}
$ok = $LASTEXITCODE -eq 0
Write-Host ("$(Get-Date -Format 'HH:mm:ss') {0} in {1:N0} min" -f $(if ($ok) { 'done' } else { 'FAILED' }),
    ((Get-Date) - $start).TotalMinutes)
if (-not $ok) { exit 1 }
