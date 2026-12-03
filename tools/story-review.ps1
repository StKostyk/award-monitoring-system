<#
.SYNOPSIS
    Prepares the review of a story: the diff against the base, a review brief with the acceptance criteria and the
    reviewer that the changed paths call for.

.DESCRIPTION
    Writes build/<key>.diff (committed, staged, unstaged and new files against the merge base with -Base) and
    build/<key>-review.md (absolute diff path, the PRD section of the story, the checklist and the finding limit). Prints
    "security-reviewer" with the paths that trigger it (auth/, authz/, gdpr/, config/*Security*, config/*Authorization*,
    db/migration/, @PreAuthorize, document upload and storage code, access rules such as *Rule.java, *Guard(s).java
    and the delegation, role-assignment, decision and correction rules, Public*Controller classes and route
    strings containing /public) or "code-review" otherwise.
    Without -Base the base is the base of the branch's open pull request, else the most recent local feature branch
    that HEAD contains and develop does not (a stacked story), else develop.
    The local base branch is first fast-forwarded to origin (when it is not checked out and has no local commits of
    its own), so merged stories do not reappear in the diff.
    Do not run it while gate.ps1 or e2e.ps1 is running: git leaves a stale index.lock.

.EXAMPLE
    .\tools\story-review.ps1 SCRUM-49
#>
#Requires -Version 7

[CmdletBinding()]
param(
    [Parameter(Position = 0, Mandatory = $true)]
    [ValidatePattern('^[A-Z]+-\d+$')]
    [string]$Key,
    [string]$Base
)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
. "$PSScriptRoot\story-common.ps1"

if (-not $Base) {
    $Base = gh pr view --json baseRefName --jq .baseRefName 2>$null
    if ($LASTEXITCODE -or -not $Base) {
        $current = git branch --show-current
        git fetch --quiet origin develop 2>$null
        $Base = git for-each-ref --sort=-committerdate --format='%(refname:short)' refs/heads/feature/ |
            Where-Object { $_ -ne $current } |
            Where-Object { git merge-base --is-ancestor $_ HEAD; -not $LASTEXITCODE } |
            Where-Object { git merge-base --is-ancestor $_ origin/develop; [bool]$LASTEXITCODE } |
            Select-Object -First 1
        if (-not $Base) { $Base = 'develop' }
    }
    if ($Base -ne 'develop') { Write-Host "Base:    $Base (stacked; pass -Base to override)" }
}

$name = $Key.ToLowerInvariant()
$null = New-Item -ItemType Directory -Force build
$diffPath = "build/$name.diff"
$briefPath = "build/$name-review.md"
$exclude = @(':!frontend/package-lock.json', ':!*.png', ':!*.jpg')

git fetch --quiet origin $Base 2>$null
if (-not $LASTEXITCODE -and (git rev-parse --abbrev-ref HEAD) -ne $Base) {
    git show-ref --verify --quiet "refs/heads/$Base"
    $missing = [bool]$LASTEXITCODE
    git merge-base --is-ancestor $Base "origin/$Base" 2>$null
    if ($missing -or -not $LASTEXITCODE) {
        git update-ref "refs/heads/$Base" "origin/$Base"
    }
}
foreach ($gone in @(git ls-files --deleted)) {
    git cat-file -e "HEAD:$gone" 2>$null
    if ($LASTEXITCODE) {
        git rm -q --cached -- $gone
        Write-Host "Index:   dropped the intent-to-add entry of deleted $gone"
    }
}
git add -N -- .
foreach ($new in @(git diff --name-only --diff-filter=A HEAD)) {
    if ((Test-Path $new) -and (Get-Item $new).Length -eq 0) { Write-Warning "New file $new is empty" }
}
$diff = git diff --merge-base $Base -- . @exclude
if ($LASTEXITCODE) { throw "Cannot diff against $Base" }
[IO.File]::WriteAllText((Join-Path $root $diffPath), (($diff -join "`n") + "`n"), $Utf8)
$files = git diff --merge-base $Base --name-only -- . @exclude

$triggers = @($files | Where-Object {
    $_ -match '/(auth|authz|gdpr)/|/config/[^/]*(Security|Authorization)[^/]*$|db/migration/|/document/|[Uu]pload|[Ss]torage'
})
$triggers += @($files | Where-Object {
    $_ -match '^backend/src/main/.*/[^/]*(Rule|Guards?|(Delegation|RoleAssignment|Decision|Correction)Rules)\.java$'
} | ForEach-Object { "$_ (access rule)" })
$triggers += @(git diff --merge-base $Base -G '@PreAuthorize' --name-only -- '*.java' |
    ForEach-Object { "$_ (@PreAuthorize)" })
$triggers += @($files | Where-Object { $_ -match '/Public[^/]*Controller\.java$' } |
    ForEach-Object { "$_ (public controller)" })
$triggers += @(git diff --merge-base $Base -G '"[^"]*/public[/"]' --name-only -- 'backend/src/main/*.java' |
    Where-Object { $_ -notmatch '/Public[^/]*Controller\.java$' } | ForEach-Object { "$_ (public route)" })
$reviewer = if ($triggers) { 'security-reviewer' } else { 'code-review' }

$prd = Get-PrdSection $Key
$brief = @(
    "# Review $Key",
    '',
    "Diff: $((Join-Path $root $diffPath) -replace '\\', '/') ($($files.Count) files, base $Base)",
    '',
    '## Acceptance criteria',
    ''
) + $(if ($prd) { $prd.Lines } else { '(no PRD section found)' }) + @(
    '',
    '## Checklist',
    '',
    '- OWASP A01 broken access control: every endpoint guarded, object-level checks, 404 over 403 where the PRD says so',
    '- OWASP A02 cryptographic failures: secrets, tokens, personal data in logs or responses',
    '- OWASP A03 injection: SQL/JPQL built from input, unescaped output, file names and content types',
    '- OWASP A07 identification and authentication: session, token and account state checks',
    '- Concurrency and transactions where the ACs name conflicts',
    '',
    'Report at most 8 findings of severity medium or higher, each with file:line, the failure scenario and a fix.',
    'No style findings: Checkstyle, PMD and SpotBugs cover them.'
)
[IO.File]::WriteAllText((Join-Path $root $briefPath), (($brief -join "`n") + "`n"), $Utf8)

Write-Host "Diff:     $diffPath ($($files.Count) files)"
Write-Host "Brief:    $briefPath"
Write-Host "Reviewer: $reviewer"
$triggers | Select-Object -First 10 | ForEach-Object { Write-Host "  $_" }
