# Content fingerprints of the changes against develop, shared by gate.ps1 and story-ship.ps1 (dot-sourced).

function Get-ChangeFingerprint([string[]]$paths) {
    $repo = Split-Path -Parent $PSScriptRoot
    $changed = @(git -C $repo diff --name-only develop -- $paths) +
        @(git -C $repo ls-files -o --exclude-standard -- $paths) |
        Where-Object { $_ } | Sort-Object -Unique
    $text = ($changed | ForEach-Object {
            if (Test-Path -LiteralPath (Join-Path $repo $_)) { "$_ $(git -C $repo hash-object -- $_)" }
            else { "$_ deleted" }
        }) -join "`n"
    $bytes = [Text.Encoding]::UTF8.GetBytes($text)
    return [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($bytes)).Substring(0, 16)
}

function Get-BackendFingerprint {
    return Get-ChangeFingerprint @('backend', 'docs/api/openapi.yml')
}

function Get-TreeFingerprint {
    return Get-ChangeFingerprint @('.', ':(exclude)docs', ':(exclude)*.md')
}
