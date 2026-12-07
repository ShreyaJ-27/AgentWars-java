# Implementation checklist

| Feature | Status | Evidence / limit |
|---|---|---|
| Official starter API, callback and config audit | Implemented | `docs/STARTER_AUDIT.md`; latest fork source fetched and merged. |
| `.env` loading and process-environment precedence | Implemented | `Play.loadConfig`; `.env` preserved, ignored, untracked. |
| Exact action serializer, official legal movement, turn fallback | Implemented | Starter `Action` and `BoardState`; protocol fixture tests; `AgentClient` fallback. |
| Flood-fill, mobility, Voronoi and dead-end-sensitive scoring | Implemented | Current observation drives response-state metrics; 117 simulator, strategy, protocol, belief, mixed-policy and pickup checks. |
| Rules simulator | Implemented with scenario coverage | Movement, simultaneous collision, trails, pickup, bombs/blasts, terminal rules. No independent official replay comparison. |
| Simultaneous opponent-response search and deadline fallback | Implemented, bounded | Maximin iterative depth 1/2 plus 160-iteration regret-matching root policy when the opponent is visible; seeded action draw; 600 ms soft budget for 3 s server timeout. |
| Fog belief handling | Implemented, approximate | Only observation and known board memory; hidden opponent position is not read from server state. |
| Bomb tactics | Implemented, conservative | Selective forced-kill check with safe owner exits; few uses in self-play and a live loss while holding a bomb remain evidence for more tuning. |
| Endgame solver | Implemented for small separated regions | Exact longest-path result only when complete; capped DFS remains an estimate. |
| State-dependent match tie-breaking | Implemented | Fixed match ID + turn hash affects only score ties; identical observations remain reproducible. |
| Decision diagnostics | Implemented | Secret-free JSONL under `logs/` and console candidate metrics. |
| Existing viewer rendering and action feed | Implemented and browser-checked | Latest fork payload uses renderer's `knownTrails`; 81 cells, fog, metadata, replay position and 20+ action events checked in real replay. |
| Local protocol/simulator tests | Implemented and passed | 8 Play self-tests; 117 scenario, protocol, viewer, belief, matrix, and pickup checks; 20-game smoke batch and 100-game final league. |
| Self-play comparison | Initial opponent league executed | Final 100 games: 66W/8D/26L across five scripted policies; zero illegal actions, errors, or timeouts; p95 92.342 ms, max 121.377 ms. 500 games were run on an earlier strategy revision; tournament teams remain untested. |
| Hosted WebSocket practice matches | Executed | Four latest matches: IDs/results in `docs/TEST_RESULTS.md`; 3W/1L across four matches, including a 25-turn loss and a final-code 19-turn win. |
| Tournament REST entry | Not exercised | Competition runs through the WebSocket SDK path in this agent. |
| Authoritative replay cross-check | Pending | No server replay export/API was available to compare simulator states. |
| Previous-stable and learned strong-opponent benchmark | Incomplete | Five scripted baselines are included; no prior binary champion or tournament-team agents are locally available. |
