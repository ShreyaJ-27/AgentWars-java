# Test results

## Local strategy and simulator

Verified on 2026-12-07 with the merged fork code and installed JDK 26 (sources compile as Java 17+):

- `javac -Xlint:all -d out Play.java Sim.java AgentStrategy.java EndgameSolver.java BombTactics.java AgentLog.java AgentWarsTests.java client\*.java` — passed with no warnings.
- `java -cp out Play --self-test` — 8 focused checks passed.
- `java -cp out AgentWarsTests 20` — 103 simulator, strategy, protocol, and viewer-payload checks passed; 20 self-play games completed.
- Latest full command `.\scripts\run-tests.ps1 -SelfPlayGames 100`: 87 wins, 6 draws, 7 losses vs the random legal baseline (87% wins, 93% non-loss); 0 illegal actions, strategy exceptions, timeout decisions, or unfinished matches. Average 18.700 turns; p50 62.191 ms, p95 93.650 ms, max 125.556 ms.
- 200-game batch before adding diagnostics-only candidate breakdown fields: 174 wins, 7 draws, 19 losses vs the random legal baseline (87% wins, 90.5% non-loss); 0 illegal actions, exceptions, timeout decisions, or unfinished games. Average 18.300 turns; p50 58.222 ms, p95 76.352 ms, max 122.303 ms. The breakdown fields do not alter scores or action ordering; the latest 20-game run rechecked the rebuilt code.
- Bomb rule/tactic scenarios cover forced placement, safe owner escape, rejecting opponent escape, countdowns, self-elimination, and simultaneous blast outcomes. Bomb use is selective; the 200-game random-baseline batch had 3 placements and no bomb kills.

The self-play opponent is a random legal policy. These numbers do not establish an 87% win rate against tournament teams.

## Real WebSocket practice matches

The Java client was run against the provided hosted WebSocket. The latest entry point was configured with `SERVER_URL=https://agentwars.in`; starter normalization connected to `wss://agentwars.in/ws/agent`.

| Match ID | Seat | Turns/actions | Result | Evidence |
|---|---:|---:|---|---|
| `e89ee886-065d-4cc6-91e9-25ea86f5fef0` | A | 28 | Win, `NO_MOVES` | Viewer `/state` had 28 frames. |
| `16e43783-0a3a-4354-9f36-35991d7752ee` | A | 20 | Win, `NO_MOVES` | Viewer showed all 20 turns and 20 action events. |
| `b7c87d1a-06b0-4f2d-a820-97a79886cbb9` | A | 25 | Loss, `NO_MOVES` | JSONL contained 25 decisions; viewer showed final defeat and turn-by-turn actions. |
| `d2fa8a87-52b7-4c96-bd16-d5f6894bb652` | A | 19 | Win, `NO_MOVES` | Final-code run: 19 JSONL decisions, 19 replay frames and 19 action events; no fallback. |

Across these four latest strategy matches: 3 wins, 1 loss. This is a small practice sample, not a tournament success-rate estimate. No illegal-action or timeout-strike responses appeared. The 25-turn loss used all callbacks; the subsequent final-code 19-turn win did not use fallback and measured p50 58.608 ms, p95 103.664 ms, max 108.642 ms.

The replay UI was opened and checked in the browser: an 81-cell board rendered with agent positions, trails, obstacles, and fog; the board and position changed when replay advanced; match metadata and action history were populated. Browser devtools contained errors from the earlier broken page load (before reload); after reloading the fixed page, the board rendered and replay controls worked. The live UI displays only the agent's fog-limited opponent position during turns. Full board data is available in the server's final-board result after the match.

## Logs and limits

Secret-free per-turn JSONL diagnostics are saved under ignored `logs/`. The latest real match log recorded match ID and seat, 19 decisions, legal actions, action type/direction, visible/hidden opponent state, candidate maximin scores, response means/worsts, territory, mobility, belief confidence/count, depth, elapsed time, fallback flag, selected action, and match outcome. The console prints the same decision reasoning. No token value is present in logs.

No tournament REST submission was tested. No independent official-server replay export was available for simulator-vs-server state comparison. Practice results above were actual server matches, not synthetic games.
