# Local practice setup

## Prerequisites

- Windows PowerShell and JDK 17 or later (`java` and `javac` on `PATH`).
- The existing repository `.env` with `TEAM_TOKEN`. The value is not printed or modified.
- Network access to the deployed AgentWars service. No separate mock-server executable is included or required for the supplied hosted service.

## Build and local checks

From the repository root:

```powershell
.\scripts\build.ps1
.\scripts\run-tests.ps1 -SelfPlayGames 100
.\scripts\run-local.ps1 -ValidateOnly
```

The test command compiles the project, runs focused self-tests and simulator/protocol/viewer checks, then plays fogged self-play against random, mobility, territory, visible-chaser, and pickup/bomb baselines. It does not need .env or a server. `-ValidateOnly` checks .env and compiles without connecting.

## Start a hosted practice match

Set the server root and practice mode in the current PowerShell session, preserving `.env` and letting Java load its existing token:

```powershell
$env:SERVER_URL = 'https://agentwars.in'
$env:MODE = 'practice'
$env:VIEWER_PORT = '3000'
.\scripts\run-local.ps1
```

The starter normalizes the HTTPS root to `wss://agentwars.in/ws/agent`. It compiles, joins the practice lobby and plays the assigned match. Do not run `javac` alone when you expect a server match; that only compiles.

Open the local in-process viewer at `http://127.0.0.1:3000/` while the agent runs. If the port is occupied, use the fallback port printed at startup. The viewer replays actual protocol observations/actions at its spectate pace and shows the fog-limited board. The viewer remains available after `lobby_done` until you press Ctrl+C in the agent terminal. Its in-memory replay is lost when stopped; JSONL logs remain under `logs/`.

## Logs and stop/restart

The console prints every decision with candidate scores, response estimates, territory, mobility, depth, time, fallback status, and chosen action. Secret-free structured logs are written to `logs/agent-<timestamp>.jsonl`; the directory is Git-ignored. To stop the viewer/process, press Ctrl+C. Set the same three process variables and run the launcher again for another practice lobby session.

The web board only includes opponent coordinates actually visible under the 5x5 observation. `opp=hidden` is reflected as fog; the final server board can be revealed after the match.
