<#
.SYNOPSIS
    Ships a story: checks the last gate run, marks the tracker rows, commits, pushes, opens the pull request and
    moves Jira and GitHub to In Review.

.DESCRIPTION
    Refuses to ship when build/gate-summary.txt is missing, belongs to another branch or does not report PASS
    (-GateFrom <branch>: a stacked story ships on the passing gate of a branch that contains it, checked with
    git merge-base --is-ancestor)
    for the backend and the frontend (-SkipGate for documentation-only changes: nothing under backend/, and
    openapi.yml only gains operations marked "x-status: planned" with their schemas). A skipped backend counts as
    passed while the branch changes nothing under backend/ or docs/api/openapi.yml compared with -Base.
    -CiGate runs .\tools\gate.ps1 -StaticOnly instead of reading the last full gate run: the CI run of the pull
    request is the full gate and e2e, and the pull request is merged only when it is green. When the branch changes a
    shipped model (backend resources ocr/ or duplicates/, ml/kind.py, ml/study_export.py), -CiGate also runs the
    backend unit suite, whose model tests the static checks do not reach. The tracker row of the story
    under docs/epics becomes "In review" and its BACKLOG row "👀 In review (<sprint>)"; -Changelog adds one
    bullet at the top of the -ChangelogSection (default Added) under CHANGELOG.md [Unreleased]. All of these are
    part of the commit. On a branch that was never pushed, local commits since -Base (the backend commit of a
    split story) are folded into this one commit. The pull request targets -Base (default develop) with the title "<KEY>: <Title>" and the
    body file; a leading "<KEY>:" in -Title is dropped. Without a key (a chore or docs branch) no tracker row,
    Jira or GitHub item is touched and the title stays as given. A rerun after a failed push or pull request
    continues: the commit is skipped when the tree is clean and HEAD already carries -Commit, the pull request
    when one is open for the branch.

.EXAMPLE
    .\tools\story-ship.ps1 SCRUM-49 -Title "Reviewer queue with claim and hand-over" `
        -Commit "feat(reviews): add the reviewer queue" -BodyFile build/pr-scrum-49.md `
        -Changelog "Reviewer queue «На розгляді» ..."
    .\tools\story-ship.ps1 -Title "chore(tools): tooling fixes" -Commit "chore(tools): fix the story scripts" `
        -BodyFile build/pr-tools.md -SkipGate
#>
#Requires -Version 7

[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [ValidatePattern('^([A-Z]+-\d+)?$')]
    [string]$Key,
    [Parameter(Mandatory = $true)]
    [string]$Title,
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^(feat|fix|docs|style|refactor|test|chore)\([a-z0-9-]+\): ')]
    [string]$Commit,
    [string]$CommitBody,
    [Parameter(Mandatory = $true)]
    [string]$BodyFile,
    [string]$Base = 'develop',
    [string]$Changelog,
    [ValidateSet('Added', 'Changed', 'Fixed', 'Removed', 'Security')]
    [string]$ChangelogSection = 'Added',
    [switch]$SkipGate,
    [switch]$CiGate,
    [string]$GateFrom,
    [switch]$NoTracker
)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
. "$PSScriptRoot\story-common.ps1"

function Get-RemovedLineNumbers([string[]]$Diff) {
    foreach ($line in $Diff) {
        if ($line -match '^@@ -(\d+)(?:,(\d+))? ') {
            $start = [int]$Matches[1]
            $count = if ($null -ne $Matches[2]) { [int]$Matches[2] } else { 1 }
            for ($i = 0; $i -lt $count; $i++) { $start + $i }
        }
    }
}

function Test-PlannedOperationLine([string[]]$Spec, [int]$LineNumber) {
    $operation = -1
    for ($i = $LineNumber - 1; $i -ge 0; $i--) {
        if ($Spec[$i] -match '^ {4}(get|put|post|patch|delete|head|options):\s*$') { $operation = $i; break }
        if ($Spec[$i] -match '^ {0,3}\S') { return $false }
    }
    if ($operation -lt 0) { return $false }
    for ($i = $operation + 1; $i -lt $Spec.Count -and $Spec[$i] -notmatch '^ {0,4}\S'; $i++) {
        if ($Spec[$i] -match '^ {6}x-status:\s*planned\s*$') { return $true }
    }
    return $false
}

$branch = git branch --show-current
if ($Key -and $branch -notmatch [regex]::Escape($Key)) { throw "Branch $branch does not belong to $Key" }
if ($Key) { $Title = $Title -replace "^\s*$([regex]::Escape($Key))\s*:\s*", '' }
$prTitle = if ($Key) { "${Key}: $Title" } else { $Title }
if (-not (Test-Path $BodyFile)) { throw "No pull request body at $BodyFile" }
if ($Base -ne 'develop') {
    $basePr = gh pr list --state all --head $Base --json number,state,baseRefName --limit 1 2>$null | ConvertFrom-Json
    if ($basePr -and $basePr[0].state -eq 'MERGED') {
        Write-Host "Base $Base was merged (PR #$($basePr[0].number)); the pull request targets develop."
        $Base = 'develop'
    } elseif ($basePr -and $basePr[0].state -eq 'OPEN') {
        Write-Host "Stacked: $Base is still open as PR #$($basePr[0].number) into $($basePr[0].baseRefName)"
    }
}
git fetch --quiet origin $Base 2>$null
git show-ref --verify --quiet "refs/remotes/origin/$Base"
$baseRef = if ($LASTEXITCODE) { $Base } else { "origin/$Base" }

if ($SkipGate) {
    if (@(git diff --name-only --merge-base "origin/$Base" -- backend).Count) {
        throw '-SkipGate is for documentation-only changes; this branch changes backend/.'
    }
    $rawDiff = @(git diff --unified=0 --merge-base "origin/$Base" -- docs/api/openapi.yml)
    $apiDiff = @($rawDiff | Where-Object { $_ -match '^[+-](?![+-]{2} )' })
    $baseSpec = @(git show "$(git merge-base HEAD "origin/$Base"):docs/api/openapi.yml")
    $removedOutsidePlanned = @(Get-RemovedLineNumbers $rawDiff | Where-Object {
        $baseSpec[$_ - 1] -match '\S' -and -not (Test-PlannedOperationLine $baseSpec $_)
    })
    $removedStatus = @($apiDiff | Where-Object { $_ -match '^-\s+x-status:' })
    $added = @($apiDiff | Where-Object { $_ -match '^\+' })
    $operations = @($added | Where-Object { $_ -match '^\+ {4}(get|put|post|patch|delete|head|options):\s*$' })
    $planned = @($added | Where-Object { $_ -match '^\+\s+x-status:\s*planned\s*$' })
    $otherStatus = @($added | Where-Object { $_ -match '^\+\s+x-status:' -and $_ -notmatch 'planned' })
    if ($removedOutsidePlanned.Count -or $removedStatus.Count -or $otherStatus.Count -or
            $operations.Count -ne $planned.Count) {
        throw ('-SkipGate is for documentation-only changes; openapi.yml may only gain operations marked ' +
            '"x-status: planned" (and their schemas) or change the text of such operations.')
    }
}
if ($CiGate) {
    & (Join-Path $PSScriptRoot 'gate.ps1') -StaticOnly
    if ($LASTEXITCODE) { throw 'The static gate failed; fix it before shipping.' }
    $models = @(git diff --name-only --merge-base $baseRef -- backend/src/main/resources/ocr `
            backend/src/main/resources/duplicates ml/kind.py ml/study_export.py)
    if ($models.Count) {
        Write-Host "Models:  $($models -join ', ') changed; running the backend unit suite"
        $log = Join-Path $root 'build/ship-unit.log'
        & (Join-Path $root 'backend/mvnw.cmd') -o -q -f (Join-Path $root 'backend/pom.xml') test *> $log
        if ($LASTEXITCODE) { throw "The backend unit suite failed with the changed models; see $log" }
    }
} elseif (-not $SkipGate) {
    $summary = Join-Path $root 'build/gate-summary.txt'
    if (-not (Test-Path $summary)) { throw 'No gate run found; run .\tools\gate.ps1 first.' }
    $text = Get-Content $summary -Raw
    $gated = if ($GateFrom) { $GateFrom } else { $branch }
    if ($text -notmatch "Branch:\s+$([regex]::Escape($gated))") { throw 'The last gate run belongs to another branch.' }
    if ($GateFrom) {
        git merge-base --is-ancestor HEAD $GateFrom
        if ($LASTEXITCODE) { throw "$GateFrom does not contain $branch; the gate run does not cover it." }
    }
    if ($text -notmatch 'Backend:\s+(PASS|SKIPPED)' -or $text -match '(OCR|ML):\s+FAIL' -or
            $text -notmatch 'Frontend:.*lint PASS, tests PASS.*, prod build PASS') {
        throw "The last gate run did not pass:`n$text"
    }
    if (-not $GateFrom -and $text -match 'Tree:\s+(\w+)(.*)') {
        $tree, $note = $Matches[1], $Matches[2]
        if ($note -match 'changed') { throw 'Files changed during the last gate run; run .\tools\gate.ps1 again.' }
        . "$PSScriptRoot\fingerprint.ps1"
        if ($tree -ne (Get-TreeFingerprint)) {
            throw 'Code changed after the last gate run (outside docs/ and *.md); run .\tools\gate.ps1 again.'
        }
    }
    $backendChanged = @(git diff --name-only $baseRef -- backend docs/api/openapi.yml) +
        @(git status --porcelain -- backend docs/api/openapi.yml)
    if ($text -match 'Backend:\s+SKIPPED' -and ($backendChanged | Where-Object { $_ })) {
        throw 'The last gate run skipped the backend, but the branch now changes it; run .\tools\gate.ps1 again.'
    }
    $ocrChanged = @(git diff --name-only $baseRef -- ocr) + @(git status --porcelain -- ocr)
    if ($text -notmatch 'OCR:\s+PASS' -and ($ocrChanged | Where-Object { $_ })) {
        throw 'The branch changes ocr/, but the last gate run did not pass the ocr verify; run .\tools\gate.ps1 again.'
    }
}

$issue = 0
if ($Key) {
    $row = Find-StoryRow $Key
    if ($row) { $issue = $row.Issue }
    $null = Set-TrackerStatus $Key 'In review'
    $null = Set-BacklogStatus $Key 'In review'
}
if ($Changelog) { Add-ChangelogLine $ChangelogSection $Changelog }

Remove-StaleGitLock
$resumed = -not (git status --porcelain) -and (git log -1 --format=%s) -eq $Commit
if ($resumed) {
    Write-Host "Commit:  already made ($Commit); continuing with push and pull request"
} else {
    git rev-parse --abbrev-ref --symbolic-full-name '@{upstream}' *> $null
    $pushed = -not $LASTEXITCODE
    $mergeBase = git merge-base HEAD $baseRef
    $local = @(git rev-list "$mergeBase..HEAD")
    if (-not $pushed -and $local.Count) {
        Write-Host "Squash:  $($local.Count) local commit(s) since $Base folded into the story commit"
        Write-Host "Old tip: $(git rev-parse --short HEAD) (for git rebase --onto of the branches above)"
        git reset -q --soft $mergeBase
        if ($LASTEXITCODE) { throw 'Squashing the local commits failed.' }
    }
    $caches = @(git ls-files --others --exclude-standard | Where-Object {
        $_ -match '(^|/)(__pycache__|\.pytest_cache|\.ipynb_checkpoints|node_modules|\.mypy_cache)/|\.(pyc|pyo|class)$'
    })
    if ($caches.Count) {
        throw "Untracked caches would be committed; delete them or add them to .gitignore:`n$($caches -join "`n")"
    }
    git add -A
    if ($CommitBody) { git commit -q -m $Commit -m $CommitBody } else { git commit -q -m $Commit }
    if ($LASTEXITCODE) { throw 'Commit failed (hook or nothing to commit).' }
}
git push -u origin $branch
if ($LASTEXITCODE) { throw 'Push failed; is the SSH key loaded?' }
if ($Base -ne 'develop') {
    git ls-remote --exit-code --heads origin $Base *> $null
    if ($LASTEXITCODE) {
        Write-Host "Base $Base no longer exists on origin; the pull request targets develop."
        $Base = 'develop'
    }
}
$url = gh pr view $branch --json url,state -q 'select(.state == "OPEN") | .url' 2>$null
if ($url) {
    Write-Host 'PR:      already open for this branch'
} else {
    $url = gh pr create --base $Base --head $branch --title $prTitle --body-file $BodyFile
    if ($LASTEXITCODE) { throw 'Pull request was not created; run the same command again to resume.' }
}

if ($Key -and -not $NoTracker) {
    if ($issue) {
        Invoke-TrackerSync status -Jira $Key -GitHub $issue -Status InReview
    } else {
        Invoke-TrackerSync status -Jira $Key -Status InReview
    }
}
Write-Host "PR: $url"
