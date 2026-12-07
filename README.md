# AgentWars Java Agent

Zero-dependency AgentWars Isolation Arena client and state-aware Java agent. Requires JDK 17+; this workspace was compiled with JDK 26.

## Start a practice match against the hosted service (Windows PowerShell)

From the repository root:

```powershell
$env:SERVER_URL = 'https://agentwars.in'
$env:MODE = 'practice'
$env:VIEWER_PORT = '3000'
.\scripts\run-local.ps1
```

`Play` loads `TEAM_TOKEN` from the existing `.env`; do not print or commit that file. The official client normalizes the HTTPS root to `wss://agentwars.in/ws/agent`. Open the local replay/viewer at `http://127.0.0.1:3000/` (or the fallback URL printed if the port is taken). The viewer shows only fog-legitimate turn observations and the post-match final board when revealed.

**Compiling alone does not start a server or a match.** The raw default `SERVER_URL` is `ws://localhost:8080/ws/agent`; set the process variable above when using the supplied hosted practice server. The existing environment file is preserved, and explicit process variables take precedence over it.

## Build and tests

```powershell
.\scripts\build.ps1
.\scripts\run-tests.ps1 -SelfPlayGames 100
```

`AgentWarsTests` exercises the simulator, protocol, fogged observations, strategy and viewer payload, then runs self-play against random, mobility, territory, visible-chaser, and pickup/bomb baselines. These scripted opponents are not tournament-team benchmarks. For a new reproducible board-layout batch after building, run `java -cp out AgentWarsTests 100 8675309`; the second argument is the seed.

## Diagnostics

Each callback prints the actual legal moves, candidate maximin score and response/territory/mobility analysis, search depth, elapsed time, fallback status and action to the terminal. JSONL session diagnostics are written to ignored `logs/agent-<timestamp>.jsonl`. Secrets are not logged.

## Strategy source

- `Play.java` — official callbacks, configuration loader, integration and legal baseline.
- `AgentStrategy.java` — belief-aware, simultaneous response search and match-specific tie ordering.
- `Sim.java`, `BombTactics.java`, `EndgameSolver.java` — simulator and tactical/endgame modules.
- `AgentWarsTests.java` — zero-dependency scenario, protocol, viewer and self-play harness.
- `client/` — official starter SDK and existing local viewer. Latest upstream integration fixes are included; only the real action-event addition in `LocalViewer` is local to this agent work.

See `docs/LOCAL_SETUP.md`, `docs/MANUAL_TESTING.md`, and `docs/TROUBLESHOOTING.md` for the complete workflow.
