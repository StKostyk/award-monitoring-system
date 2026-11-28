<#
.SYNOPSIS
    Runs SQL against the demo database through tools/demo-ssh.ps1.

.DESCRIPTION
    Pipes the statement (or the file given with -File) into psql inside award-postgres on the demo server, with
    the database and user of that container. Output is unaligned, one row per line, columns separated by " | ".

.PARAMETER Sql
    Statement(s) to run.

.PARAMETER File
    Local .sql file to run instead of -Sql.

.EXAMPLE
    .\tools\demo-db.ps1 'select count(*) from awards'
    .\tools\demo-db.ps1 -File build/research/research-baseline.sql
#>
[CmdletBinding()]
param(
    [Parameter(Position = 0)][string]$Sql,
    [string]$File
)

$ErrorActionPreference = 'Stop'
if ($File) { $Sql = [IO.File]::ReadAllText((Resolve-Path $File)) }
if (-not $Sql) { throw 'Pass a statement or -File.' }

$encoded = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($Sql))
$psql = 'psql -v ON_ERROR_STOP=1 -AtX -F " | " -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
& "$PSScriptRoot\demo-ssh.ps1" "echo $encoded | base64 -d | docker exec -i award-postgres sh -c '$psql'"
exit $LASTEXITCODE
