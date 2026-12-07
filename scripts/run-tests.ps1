[CmdletBinding()]
param(
    [ValidateRange(1, 10000)]
    [int]$SelfPlayGames = 100
)

$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $repoRoot
try {
    & (Join-Path $PSScriptRoot 'build.ps1')
    if ($LASTEXITCODE -ne 0) { return }
    & java -cp out Play --self-test
    if ($LASTEXITCODE -ne 0) { return }
    & java -cp out AgentWarsTests $SelfPlayGames
    return
} finally {
    Pop-Location
}
