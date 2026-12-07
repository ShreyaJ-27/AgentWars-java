# Local setup

## Prerequisites

- Windows PowerShell.
- JDK 17 or later with both `java` and `javac` on `PATH`.
- The repository's existing `.env` containing `TEAM_TOKEN` and the intended endpoint configuration.
- A running AgentWars practice/mock server for a live match. No server is bundled in this repository.

## Build and local checks

From the repository root:

```powershell
.\scripts\build.ps1
.\scripts\run-tests.ps1 -SelfPlayGames 100
.\scripts\run-local.ps1 -ValidateOnly
```

The test command runs the basic strategy checks, deterministic simulator/protocol scenarios, then fogged candidate-versus-random self-play. It does not need `.env` or a server. `-ValidateOnly` checks `.env` and compiles without attempting a server connection.

## Start the agent

From the repository root, after the mock/practice endpoint is running:

```powershell
.\scripts\run-local.ps1
```

The launcher validates the required variable name/presence without displaying its value, compiles, and starts the official WebSocket client. Java also supports a direct launch after compilation:

```powershell
java -cp out Play
```

The agent reads `.env` itself when started from the repository root. If using a different working directory, run the PowerShell launcher so it resolves and changes to the repository root first.

The starter client prints connection, lobby, match, and result status to the console. `Play` writes secret-free JSONL diagnostics to `logs/agent-<timestamp>.jsonl`; the startup message reports the path. If `VIEWER_PORT` is nonzero, the README documents the viewer at `http://127.0.0.1:3000/`; if that port is busy, the viewer chooses the next available port. The exact fallback port is printed by the viewer startup.

## Server-dependent actions

The repository does not contain a mock-server process or its command. Use the server command and endpoint supplied with the mock-server package; do not assume a command or change `SERVER_URL` to an unverified address. Once it is available, start that server first, then launch the agent. A successful local self-play run is not a WebSocket integration test.
