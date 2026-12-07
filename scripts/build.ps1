[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $repoRoot
try {
    $javacCommand = Get-Command javac -ErrorAction Stop
    $javaCommand = Get-Command java -ErrorAction Stop
    $savedErrorActionPreference = $ErrorActionPreference
    try {
        # Windows PowerShell 5 promotes native stderr records to errors when the
        # preference is Stop; `java -version` writes its normal banner to stderr.
        $ErrorActionPreference = 'Continue'
        $javacVersion = (& $javacCommand.Source -version 2>&1 | Out-String).Trim()
        $javaVersion = (& $javaCommand.Source -version 2>&1 | Out-String).Trim()
    } finally {
        $ErrorActionPreference = $savedErrorActionPreference
    }
    $versionText = "$javacVersion`n$javaVersion"
    $majorMatch = [regex]::Match($versionText, '(?m)(?:javac|version)\s+"?(\d+)')
    if (-not $majorMatch.Success -or [int]$majorMatch.Groups[1].Value -lt 17) {
        throw 'JDK 17 or later is required.'
    }

    New-Item -ItemType Directory -Force -Path (Join-Path $repoRoot 'out') | Out-Null
    $savedErrorActionPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & $javacCommand.Source -d out Play.java Sim.java AgentStrategy.java EndgameSolver.java BombTactics.java AgentLog.java AgentWarsTests.java client/*.java
        $compileExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $savedErrorActionPreference
    }
    if ($compileExitCode -ne 0) { throw "Compilation failed with exit code $compileExitCode." }
    if ($LASTEXITCODE -ne 0) { throw "Compilation failed with exit code $LASTEXITCODE." }
    Write-Host "[Build] Compilation succeeded with JDK $($majorMatch.Groups[1].Value)."
} finally {
    Pop-Location
}
