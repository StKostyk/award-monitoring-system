<#
.SYNOPSIS
    Opens the release pull request from develop to main.

.DESCRIPTION
    Lists the pull requests merged into develop since the last merge into main, flags the changes a deploy must
    know about (migrations, Compose files, infra/, workflows, .env examples) and writes the body to
    build/release.md: Purpose, Contents, Deploy notes and Checks. The Checks section quotes build/gate-summary.txt
    when that run was made on develop. Without -DryRun the pull request is opened (or its body updated when one is
    already open); merging it deploys to the demo server through deploy-demo, so the merge stays a manual step.

.PARAMETER Summary
    Short text after "Release: develop to main with", for example "Feature 9.2 stories 9.2.10 to 9.2.12".

.PARAMETER DryRun
    Write build/release.md and print it, without opening a pull request.

.EXAMPLE
    .\tools\release.ps1 -Summary 'Feature 9.2 story 9.2.10' -DryRun
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Summary,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root

git fetch --quiet origin main develop
if ($LASTEXITCODE) { throw 'Cannot fetch main and develop' }
$commits = @(git rev-list --first-parent origin/main..origin/develop)
if (-not $commits) { throw 'develop has nothing that main lacks.' }

$merged = gh pr list --state merged --base develop --limit 200 --json number,title,mergeCommit |
    ConvertFrom-Json | Where-Object { $_.mergeCommit -and $commits -contains $_.mergeCommit.oid } |
    Sort-Object number
$lines = @($merged | ForEach-Object { "- $($_.title) (#$($_.number))" })

$watched = [ordered]@{
    'Migrations' = 'backend/src/main/resources/db/migration'
    'Compose' = 'docker-compose*.y*ml'
    'Server scripts' = 'infra'
    'Workflows' = '.github/workflows'
    'Environment examples' = '*.env.example'
}
$notes = foreach ($entry in $watched.GetEnumerator()) {
    $files = @(git diff --name-only origin/main origin/develop -- $entry.Value)
    if ($files) { "- $($entry.Key): $($files -join ', ')" }
}
if (-not $notes) {
    $notes = @('- No migration, Compose, infra/, workflow or environment change: the deploy only replaces the images.')
}

$gate = Join-Path $root 'build/gate-summary.txt'
$check = '- Gate on develop: not recorded; run .\tools\gate.ps1 on develop before the merge.'
if (Test-Path $gate) {
    $text = Get-Content $gate -Raw
    if ($text -match 'Branch:\s+develop') { $check = "- Gate on develop:`n``````n$($text.Trim())`n``````" }
}

$merged = @($merged)
$range = if ($merged) { "#$($merged[0].number) to #$($merged[-1].number)" } else { 'develop' }
$body = @(
    '## Purpose'
    "Release of ``develop`` to ``main``: $Summary reach the demo server through ``deploy-demo``."
    ''
    '## Contents'
    "Everything merged to ``develop`` from ${range}:"
    $lines
    ''
    '## Deploy notes'
    $notes
    ''
    '## Checks'
    $check
) -join "`n"
New-Item -ItemType Directory -Force (Join-Path $root 'build') | Out-Null
$bodyFile = Join-Path $root 'build/release.md'
[IO.File]::WriteAllText($bodyFile, $body + "`n", [Text.UTF8Encoding]::new($false))

$title = "Release: develop to main with $Summary"
if ($DryRun) {
    Write-Host "Title: $title"
    Write-Host $body
    return
}
$open = gh pr list --state open --base main --head develop --json number -q '.[0].number'
if ($open) {
    gh pr edit $open --title $title --body-file $bodyFile
    Write-Host "Release PR #$open updated"
} else {
    gh pr create --base main --head develop --title $title --body-file $bodyFile
}
Write-Host ("After the merge, deploy-demo deploys the tag main-<first 7 characters of the merge commit>: " +
    "git fetch origin main; 'main-' + (git rev-parse --short=7 origin/main)")
