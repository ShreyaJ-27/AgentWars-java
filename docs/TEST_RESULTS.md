# Test results

Latest local verification (2026-12-07):

- `.\scripts\run-tests.ps1 -SelfPlayGames 100` — passed.
- Compilation — passed with the installed JDK 26 runtime and starter sources.
- `java -cp out Play --self-test` — passed 8 focused checks.
- `java -cp out AgentWarsTests 100` — passed 95 deterministic scenario checks and completed 100 self-play games.
- Self-play: 85 wins, 5 draws, 10 losses; 0 illegal actions; 0 strategy exceptions; 0 timeout decisions; 0 unfinished games; average 18.230 turns.
- Decision time: p50 56.325 ms, p95 71.913 ms, maximum 82.558 ms.
- Bomb outcomes: 3 placements, 1 simulated opponent elimination, 0 owner eliminations, 0 bomb draws.
- Protocol fixture: parsed an official-shape turn, chose a legal action and serialized the action using the starter protocol.

Hosted practice WebSocket verification:

- Connected to `wss://agentwars.in/ws/agent`, joined the practice lobby and completed match `035324e6-6399-4c5b-9a05-924ab217007a` as Seat A.
- Result: Seat A won by `NO_MOVES` at turn 22. The server sent `lobby_done`.
- The local viewer served the real replay at `http://127.0.0.1:3000/`; `/state` contained 22 frames and the final board. Viewer state remains available after the agent receives `lobby_done` until the process is stopped with Ctrl+C.
- Diagnostics are in the ignored `logs/` directory. No credentials are included in the report.
- During play, hidden opponent position is null outside the agent's 5x5 vision; the observation frames retain only last-known position/memory. Full final board is post-match viewer data.

Not verified: authoritative replay comparison against independent server state and repeated hosted matches. One real hosted practice match was completed; tournament REST integration was not exercised because the agent uses the official WebSocket SDK path for practice.
