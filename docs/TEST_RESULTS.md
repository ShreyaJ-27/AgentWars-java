# Test results

## Local strategy and simulator

Verified on 2026-12-07 with the merged fork code and installed JDK 26 (sources compile as Java 17+):

- `javac -Xlint:all -d out Play.java Sim.java AgentStrategy.java EndgameSolver.java BombTactics.java AgentLog.java AgentWarsTests.java client\*.java` — passed with no warnings.
- `java -cp out Play --self-test` — 8 focused checks passed.
- java -cp out AgentWarsTests 20: 117 simulator, strategy, protocol, viewer, belief, mixed-policy and pickup evaluation checks passed; 20 league games completed.
- Final 100-game league: 66 wins, 8 draws, 26 losses across five policies; zero illegal actions, exceptions, timeouts, or unfinished games. Average 19.760 turns; decision p50 60.710 ms, p95 92.342 ms, max 121.377 ms; 95% Wilson win interval 56.3-74.5%.
- Fresh layout-seed test (`java -cp out AgentWarsTests 100 8675309`): 63W/8D/29L; zero illegal actions, exceptions, timeouts, or unfinished matches. Average 19.130 turns; p50 63.266 ms, p95 92.570 ms, max 153.142 ms; 95% Wilson win interval 53.2-71.8%.
- Targeted follow-up after adding next-step exit scoring: `java -cp out AgentWarsTests 40 20261209 2` (policy 2 = territory) yielded 26W/4D/10L; zero illegal actions/errors/timeouts; p95 98.449 ms, max 153.511 ms. All 10 losses were NO_MOVES. This small 40-game run is encouraging but not conclusive.
- Fresh-seed policy breakdown (20 each): random 15W/1D/4L; mobility 15W/1D/4L; territory 9W/2D/9L; visible chaser 11W/3D/6L; pickup/bomb 13W/1D/6L. This shifts the weakest scripted matchup, showing sensitivity to opponent policy.
- By policy (20 games each): random 15W/2D/3L; mobility 11W/1D/8L; territory 15W/1D/4L; visible chaser 17W/0D/3L; pickup/bomb 8W/4D/8L.
- Earlier 500-game league run on the pre-regret-matching and pre-stronger-bomb-valuation variant: 314W/45D/141L; p50 61.125 ms, p95 97.270 ms, max 234.625 ms; zero illegal actions, exceptions, timeouts, or unfinished games. This is a prior strategy revision; final code has the separate 100-game test above.
- Bomb scenarios cover forced placement, safe owner escape, rejecting opponent escape, countdowns, self-elimination, and simultaneous blast outcomes. The final 100-game run had 6 bomb placements and no bomb kills; bomb planning remains conservative.

The league policies are simple hand-written baselines, not tournament teams. These results are regression benchmarks, not evidence of tournament win rate.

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
