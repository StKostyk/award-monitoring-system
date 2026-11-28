<#
.SYNOPSIS
    Keeps Jira and GitHub issues for a story in step.

.DESCRIPTION
    Actions:
      status       move a story: -Jira SCRUM-nn and/or -GitHub nn, -Status Ready|InProgress|InReview|Done
      create-epic  create a Jira epic: -Summary
      create-story create a Jira story: -Summary, -Points, -Epic SCRUM-nn, optional -GitHub nn (link added to the description)
      rename       change the summary: -Summary, -Jira SCRUM-nn and/or -GitHub nn
      points       set the Jira estimate and the points cells of the story's tracker and BACKLOG rows:
                   -Jira SCRUM-nn -Points n
      set-epic     attach a story to an epic: -Jira SCRUM-nn -Epic SCRUM-nn
      describe     replace the description: -BodyFile file, -Jira SCRUM-nn and/or -GitHub nn; lines starting
                   with "- " become a bullet list in Jira, other non-empty lines paragraphs; GitHub gets the file as is;
                   optional -Points also sets the Jira estimate
      fields       print the Jira field ids used (story points, epic link)
      show         print summary, points and epic of -Jira as one JSON line (read only)

    Jira uses the REST API with an API token:
      JIRA_SITE   e.g. awardmonitoring1.atlassian.net
      JIRA_EMAIL  Atlassian account email
      JIRA_TOKEN  API token from id.atlassian.com
    GitHub uses the gh CLI (already authenticated).

.EXAMPLE
    .\tools\tracker-sync.ps1 status -Jira SCRUM-12 -GitHub 42 -Status InProgress
    .\tools\tracker-sync.ps1 describe -Jira SCRUM-21 -GitHub 43 -BodyFile story.md
    .\tools\tracker-sync.ps1 create-story -Summary "1.1.0 User domain entities and auth schema" -Points 3 -Epic SCRUM-1 -GitHub 42
#>
#Requires -Version 7

[CmdletBinding()]
param(
    [Parameter(Position = 0, Mandatory = $true)]
    [ValidateSet('status', 'create-epic', 'create-story', 'rename', 'points', 'set-epic', 'describe', 'fields', 'show')]
    [string]$Action,
    [string]$Jira,
    [int]$GitHub,
    [ValidateSet('Ready', 'InProgress', 'InReview', 'Done')]
    [string]$Status,
    [string]$Summary,
    [int]$Points,
    [string]$Epic,
    [string]$BodyFile,
    [string]$Project = 'SCRUM',
    [string]$Repo = 'StKostyk/award-monitoring-system'
)

$ErrorActionPreference = 'Stop'

foreach ($name in 'JIRA_EMAIL', 'JIRA_TOKEN', 'JIRA_SITE') {
    if (-not (Get-Item "env:$name" -ErrorAction SilentlyContinue)) {
        $value = [Environment]::GetEnvironmentVariable($name, 'User')
        if ($value) { Set-Item "env:$name" $value }
    }
}
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    $ghHome = Join-Path $env:ProgramFiles 'GitHub CLI'
    if (Test-Path (Join-Path $ghHome 'gh.exe')) { $env:PATH = "$ghHome;$env:PATH" }
}
$site = $env:JIRA_SITE
if (-not $site) { $site = 'awardmonitoring1.atlassian.net' }
$base = "https://$site/rest/api/3"

function Jira-Headers {
    if (-not $env:JIRA_EMAIL -or -not $env:JIRA_TOKEN) { throw 'JIRA_EMAIL and JIRA_TOKEN must be set' }
    $pair = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("$($env:JIRA_EMAIL):$($env:JIRA_TOKEN)"))
    return @{ Authorization = "Basic $pair"; 'Content-Type' = 'application/json'; Accept = 'application/json' }
}

function Jira-Call([string]$method, [string]$path, $body) {
    $request = @{ Uri = "$base$path"; Headers = (Jira-Headers); Method = $method }
    if ($null -ne $body) { $request.Body = $body | ConvertTo-Json -Depth 12 }
    try {
        Invoke-RestMethod @request
    } catch [System.Net.Http.HttpRequestException] {
        Start-Sleep -Seconds 3
        Invoke-RestMethod @request
    }
}
function Jira-Get([string]$path) { Jira-Call 'Get' $path $null }
function Jira-Post([string]$path, $body) { Jira-Call 'Post' $path $body }
function Jira-Put([string]$path, $body) { Jira-Call 'Put' $path $body }

function Adf([string]$text) {
    return @{ type = 'doc'; version = 1; content = @(@{ type = 'paragraph'; content = @(@{ type = 'text'; text = $text }) }) }
}

function Story-Points-Field {
    $fields = Jira-Get '/field'
    $f = $fields | Where-Object { $_.name -in @('Story point estimate', 'Story Points') } | Select-Object -First 1
    if (-not $f) { throw 'No story points field found' }
    return $f.id
}

$jiraStatus = @{ Ready = 'To Do'; InProgress = 'In Progress'; InReview = 'In Review'; Done = 'Done' }
$ghStatus = @{ Ready = 'Status: Ready'; InProgress = 'Status: In Progress'; InReview = 'Status: Needs Review'; Done = 'Status: Completed' }

switch ($Action) {
    'fields' {
        Write-Host ("story points: {0}" -f (Story-Points-Field))
    }
    'show' {
        if (-not $Jira) { throw '-Jira is required' }
        $pointsField = Story-Points-Field
        $issue = (Jira-Get "/issue/$($Jira)?fields=summary,parent,$pointsField").fields
        [pscustomobject]@{
            Summary = $issue.summary
            Points = $issue.$pointsField
            Epic = $issue.parent.key
        } | ConvertTo-Json -Compress
    }
    'status' {
        if (-not $Status) { throw '-Status is required' }
        if ($Jira) {
            $target = $jiraStatus[$Status]
            $current = (Jira-Get "/issue/$($Jira)?fields=status").fields.status.name
            if ($current -eq $target) {
                Write-Host "$Jira already $target"
            } else {
                $t = (Jira-Get "/issue/$Jira/transitions").transitions |
                    Where-Object { $_.to.name -eq $target } | Select-Object -First 1
                if (-not $t) { throw "No transition to '$target' from the current status of $Jira" }
                Jira-Post "/issue/$Jira/transitions" @{ transition = @{ id = $t.id } } | Out-Null
                Write-Host "$Jira -> $target"
            }
        }
        if ($GitHub) {
            $remove = ($ghStatus.Values | Where-Object { $_ -ne $ghStatus[$Status] }) -join ','
            & gh issue edit $GitHub --repo $Repo --add-label $ghStatus[$Status] --remove-label $remove | Out-Null
            if ($Status -eq 'Done') { & gh issue close $GitHub --repo $Repo | Out-Null }
            Write-Host "#$GitHub -> $($ghStatus[$Status])"
        }
    }
    'rename' {
        if (-not $Summary) { throw '-Summary is required' }
        if ($Jira) {
            Jira-Put "/issue/$Jira" @{ fields = @{ summary = $Summary } } | Out-Null
            Write-Host "$Jira renamed"
        }
        if ($GitHub) {
            & gh issue edit $GitHub --repo $Repo --title $Summary | Out-Null
            Write-Host "#$GitHub renamed"
        }
    }
    'points' {
        if (-not $Jira -or -not $Points) { throw '-Jira and -Points are required' }
        Jira-Put "/issue/$Jira" @{ fields = @{ (Story-Points-Field) = $Points } } | Out-Null
        Write-Host "$Jira -> $Points points"
        Push-Location (Split-Path $PSScriptRoot -Parent)
        try {
            . "$PSScriptRoot\story-common.ps1"
            Set-StoryPoints $Jira $Points
            Write-Host "$Jira rows in docs/epics and BACKLOG -> $Points points"
        } finally {
            Pop-Location
        }
    }
    'set-epic' {
        if (-not $Jira -or -not $Epic) { throw '-Jira and -Epic are required' }
        Jira-Put "/issue/$Jira" @{ fields = @{ parent = @{ key = $Epic } } } | Out-Null
        Write-Host "$Jira -> $Epic"
    }
    'describe' {
        if (-not $BodyFile -or -not (Test-Path $BodyFile)) { throw '-BodyFile must name an existing file' }
        if ($Jira) {
            $blocks = [System.Collections.Generic.List[object]]::new()
            $items = [System.Collections.Generic.List[object]]::new()
            foreach ($line in (Get-Content -Encoding UTF8 $BodyFile | Where-Object { $_.Trim() })) {
                if ($line.StartsWith('- ')) {
                    $items.Add(@{ type = 'listItem'; content = @((Adf $line.Substring(2)).content[0]) })
                } else {
                    $blocks.Add((Adf $line).content[0])
                }
            }
            if ($items.Count) { $blocks.Add(@{ type = 'bulletList'; content = $items.ToArray() }) }
            $doc = @{ type = 'doc'; version = 1; content = $blocks.ToArray() }
            $fields = @{ description = $doc }
            if ($Points) { $fields[(Story-Points-Field)] = $Points }
            $json = @{ fields = $fields } | ConvertTo-Json -Depth 20
            $headers = Jira-Headers
            $headers['Content-Type'] = 'application/json; charset=utf-8'
            Invoke-RestMethod -Uri "$base/issue/$Jira" -Headers $headers -Method Put `
                -Body ([Text.Encoding]::UTF8.GetBytes($json)) | Out-Null
            Write-Host "$Jira description updated"
        }
        if ($GitHub) {
            & gh issue edit $GitHub --repo $Repo --body-file $BodyFile | Out-Null
            Write-Host "#$GitHub body updated"
        }
    }
    'create-epic' {
        if (-not $Summary) { throw '-Summary is required' }
        $r = Jira-Post '/issue' @{ fields = @{ project = @{ key = $Project }; issuetype = @{ name = 'Epic' }; summary = $Summary } }
        Write-Output $r.key
    }
    'create-story' {
        if (-not $Summary) { throw '-Summary is required' }
        $fields = @{ project = @{ key = $Project }; issuetype = @{ name = 'Story' }; summary = $Summary }
        if ($Epic) { $fields.parent = @{ key = $Epic } }
        if ($Points) { $fields[(Story-Points-Field)] = $Points }
        if ($GitHub) { $fields.description = Adf "GitHub: https://github.com/$Repo/issues/$GitHub" }
        $r = Jira-Post '/issue' @{ fields = $fields }
        Write-Output $r.key
    }
}
