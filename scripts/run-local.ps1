[CmdletBinding()]
param(
    [switch]$ValidateOnly,
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$AgentArgs
)

$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $repoRoot
try {
    $envPath = Join-Path $repoRoot '.env'
    if (-not (Test-Path -LiteralPath $envPath -PathType Leaf)) {
        throw '.env is missing. Copy .env.example to .env and set the required TEAM_TOKEN.'
    }

    $teamTokenFromFile = $false
    foreach ($line in Get-Content -LiteralPath $envPath) {
        if ($line -match '^\s*(?:export\s+)?TEAM_TOKEN\s*=\s*(.*?)\s*$') {
            $tokenValue = $Matches[1]
            if (($tokenValue.StartsWith('"') -and $tokenValue.EndsWith('"')) -or
                ($tokenValue.StartsWith("'") -and $tokenValue.EndsWith("'"))) {
                $tokenValue = $tokenValue.Substring(1, $tokenValue.Length - 2)
            }
            $teamTokenFromFile = -not [string]::IsNullOrWhiteSpace($tokenValue)
            break
        }
    }
    if (-not $teamTokenFromFile -and [string]::IsNullOrWhiteSpace($env:TEAM_TOKEN)) {
        throw 'TEAM_TOKEN is required in .env or the process environment; its value was not displayed.'
    }

    & (Join-Path $PSScriptRoot 'build.ps1')
    if ($LASTEXITCODE -ne 0) { return }

    if ($ValidateOnly) {
        Write-Host '[AgentWars] Configuration presence validated; agent was not started.'
        return
    }

    Write-Host '[AgentWars] Configuration detected; secret values withheld.'
    Write-Host '[AgentWars] Starting the official WebSocket agent client.'
    & java -cp out Play @AgentArgs
    return
} finally {
    Pop-Location
}
