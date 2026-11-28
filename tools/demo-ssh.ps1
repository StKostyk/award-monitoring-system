<#
.SYNOPSIS
    Runs one shell command on the demo server as root, in /opt/award.

.DESCRIPTION
    Signs in with the admin key of the runbook (DEMO_DEPLOYMENT §3) and runs the command through sudo -n sh, so
    compose commands work as written in the runbook. The command travels base64-encoded, so quotes, $ and pipes
    reach the server unchanged. The host comes from -DemoHost or DEMO_HOST, the key and known_hosts from
    -SecretsDir or AWARD_DEMO_SECRETS. Git's ssh is preferred: the Windows OpenSSH client refuses a key file
    whose ACL lets other users read it.

.PARAMETER Command
    Shell command to run on the server.

.PARAMETER DemoHost
    Public address of the server (default: DEMO_HOST).

.PARAMETER SecretsDir
    Folder with admin_ed25519 and known_hosts (default: AWARD_DEMO_SECRETS, else D:/Secrets/award-demo).

.EXAMPLE
    .\tools\demo-ssh.ps1 'docker compose ps --format "{{.Name}} {{.Status}}"'
    .\tools\demo-ssh.ps1 'docker start award-frontend'
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory, Position = 0)][string]$Command,
    [string]$DemoHost = $env:DEMO_HOST,
    [string]$SecretsDir = $(if ($env:AWARD_DEMO_SECRETS) { $env:AWARD_DEMO_SECRETS } else { 'D:/Secrets/award-demo' })
)

$ErrorActionPreference = 'Stop'
if (-not $DemoHost) { throw 'Set DEMO_HOST (or pass -DemoHost) to the address of the demo server.' }
$key = Join-Path $SecretsDir 'admin_ed25519'
$knownHosts = Join-Path $SecretsDir 'known_hosts'
if (-not (Test-Path $key)) { throw "No admin key at $key" }

$encoded = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes("cd /opt/award && $Command"))
$git = Get-Command git -ErrorAction SilentlyContinue
$gitSsh = if ($git) { Join-Path (Split-Path (Split-Path $git.Source)) 'usr\bin\ssh.exe' }
$ssh = if ($gitSsh -and (Test-Path $gitSsh)) { $gitSsh } else { 'ssh' }
& $ssh -i $key -o "UserKnownHostsFile=$knownHosts" -o BatchMode=yes "ubuntu@$DemoHost" `
    "echo $encoded | base64 -d | sudo -n sh"
exit $LASTEXITCODE
