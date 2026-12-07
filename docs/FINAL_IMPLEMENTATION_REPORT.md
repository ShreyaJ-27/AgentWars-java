# Final implementation report

## What is implemented

- The official Java WebSocket client remains the live transport and receives the 5x5-fogged turn observations.
- `Play` loads the existing `.env` without changing it; process environment takes precedence. The official client normalizes an HTTPS root to the WebSocket route and protects the turn callback with a legal fallback.
- State-dependent strategy: known and optimistic flood-fill space, immediate mobility, known-space Voronoi, hidden-opponent belief scenarios, simultaneous maximin response evaluation, iterative deepening, match/turn-seeded tie ordering, safe legal fallback, selective forced-kill bomb tactics, and bounded exact small-region endgame solver.
- Diagnostics now report real candidate maximin score, worst/mean response, reachable space, mobility, territory difference, adverse-response count, belief, completed depth, elapsed time, fallback status, selected move, match ID/seat, and result.
- The official latest fork integration changes are merged: WebSocket URL normalization, turn-callback hardening, viewer mode/replay payload, and corrected `knownTrails` schema. The existing viewer receives structured battle-log events for each actual agent action.
- No second viewer, local mock server, or strategy-side omniscient state was added.

## Test results

See `docs/TEST_RESULTS.md` for commands, 103 scenario/protocol/viewer checks, 200-game baseline self-play, per-decision timing, and actual hosted match IDs/results. The latest four server matches were 3 wins and 1 loss; do not interpret that small sample as a reliable win-rate estimate. Latest 100-game self-play on final code was 87W/6D/7L versus a random legal opponent, not other tournament teams.

## Local practice commands

PowerShell from the repository root:

```powershell
$env:SERVER_URL = 'https://agentwars.in'
$env:MODE = 'practice'
$env:VIEWER_PORT = '3000'
.\scripts\run-local.ps1
```

The launcher compiles and reads `TEAM_TOKEN` from the existing `.env`; its secret value is not displayed. Open `http://127.0.0.1:3000/` while the agent runs. If port 3000 is unavailable, use the actual fallback URL printed at startup. Practice starts through the server lobby after joining. The browser replays stored in-memory turns at the selected spectate pace; console and JSONL logs retain the decision details.

Run local tests with:

```powershell
.\scripts\run-tests.ps1 -SelfPlayGames 100
```

## Remaining limitations

- No 200-game tournament-team comparison or meaningful opponent pool is available locally. The random-baseline self-play win rate is not a competition win rate.
- Simultaneous-response search is bounded to two plies and up to 12 plausible opponent positions. The belief model remains approximate under fog.
- Bomb use is conservative and currently emits few placements; hosted matches included a loss while holding a bomb. Improve bomb value only with additional carefully tested tactical scenarios.
- The simulator has scenario coverage, but no exported authoritative server replay was available for exact turn-by-turn cross-checking.
- Practice matchmaking currently assigns one match per lobby session in the observed protocol; restart the launcher for another practice match. Viewer replay state is process memory and is lost when that Java process is stopped; JSONL diagnostics remain on disk.

`.env` was preserved, is ignored and untracked, and contains the user's existing configuration. `client/` includes only the latest upstream starter fixes plus the minimal actual-action viewer event addition; no other official client files were changed.
