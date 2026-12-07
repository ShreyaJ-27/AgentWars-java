# Final implementation report

## What is implemented

- The official Java WebSocket client remains the live transport and receives the 5x5-fogged turn observations.
- `Play` loads the existing `.env` without changing it; process environment takes precedence. The official client normalizes an HTTPS root to the WebSocket route and protects the turn callback with a legal fallback.
- State-dependent strategy: flood-fill space, mobility, known-space Voronoi, topology-diverse hidden-opponent samples, observed movement priors, simultaneous maximin search, regret-matching mixed root policy when the opponent is visible, match/turn seeded action sampling, next-step exit potential, pickup race/value, selective bomb escape/forced-kill logic, and exact small-region endgame search with transposition and reachability bounds.
- Diagnostics now report real candidate maximin score, worst/mean response, reachable space, mobility, territory difference, adverse-response count, belief, completed depth, elapsed time, fallback status, selected move, match ID/seat, and result.
- The official latest fork integration changes are merged: WebSocket URL normalization, turn-callback hardening, viewer mode/replay payload, and corrected `knownTrails` schema. The existing viewer receives structured battle-log events for each actual agent action.
- No second viewer, local mock server, or strategy-side omniscient state was added.

## Test results

See docs/TEST_RESULTS.md for the default 100-game league, the fresh 8675309 layout-seed 100-game test, 117 checks, timing, and hosted-match limits. Fresh-seed result: 63W/8D/29L versus five scripted baselines, not tournament teams. The targeted territory run after the exit-scoring fix was 26W/4D/10L over only 40 games.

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

The configured 3-second server timeout results in a 600 ms soft decision budget, leaving substantial response margin. The final local league run measured p95 92.342 ms and maximum 121.377 ms.

## Remaining limitations

- No tournament-team agents are available locally. The five-policy self-play league is a synthetic baseline benchmark, not competition evidence.
- Simultaneous-response search is bounded to two plies and up to 12 sampled hidden-opponent positions. The belief and observed-direction model remain approximate under fog. The visible-opponent root matrix uses 160 regret-matching iterations.
- Bomb use remains conservative and emitted few placements in self-play; the tactical module mainly accepts forced kills with checked owner escape. Broader bomb planning still needs tactical scenario coverage.
- The simulator has scenario coverage, but no exported authoritative server replay was available for exact turn-by-turn cross-checking.
- Practice matchmaking currently assigns one match per lobby session in the observed protocol; restart the launcher for another practice match. Viewer replay state is process memory and is lost when that Java process is stopped; JSONL diagnostics remain on disk.

`.env` was preserved, is ignored and untracked, and contains the user's existing configuration. `client/` includes only the latest upstream starter fixes plus the minimal actual-action viewer event addition; no other official client files were changed.
