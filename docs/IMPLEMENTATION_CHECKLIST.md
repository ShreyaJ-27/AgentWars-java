# Implementation checklist

| Feature | Status | Evidence / limit |
|---|---|---|
| Official starter API, callback and config audit | Implemented | `docs/STARTER_AUDIT.md`; latest fork source fetched and merged. |
| `.env` loading and process-environment precedence | Implemented | `Play.loadConfig`; `.env` preserved, ignored, untracked. |
| Exact action serializer, official legal movement, turn fallback | Implemented | Starter `Action` and `BoardState`; protocol fixture tests; `AgentClient` fallback. |
| Flood-fill, mobility, Voronoi and dead-end-sensitive scoring | Implemented | Current observation drives response-state metrics; 103 scenario checks. |
| Rules simulator | Implemented with scenario coverage | Movement, simultaneous collision, trails, pickup, bombs/blasts, terminal rules. No independent official replay comparison. |
| Simultaneous opponent-response search and deadline fallback | Implemented, bounded | Maximin, iterative depth 1/2, `System.nanoTime`, legal fallback. |
| Fog belief handling | Implemented, approximate | Only observation and known board memory; hidden opponent position is not read from server state. |
| Bomb tactics | Implemented, conservative | Selective forced-kill check with safe owner exits; few uses in self-play and a live loss while holding a bomb remain evidence for more tuning. |
| Endgame solver | Implemented for small separated regions | Exact longest-path result only when complete; capped DFS remains an estimate. |
| State-dependent match tie-breaking | Implemented | Fixed match ID + turn hash affects only score ties; identical observations remain reproducible. |
| Decision diagnostics | Implemented | Secret-free JSONL under `logs/` and console candidate metrics. |
| Existing viewer rendering and action feed | Implemented and browser-checked | Latest fork payload uses renderer's `knownTrails`; 81 cells, fog, metadata, replay position and 20+ action events checked in real replay. |
| Local protocol/simulator tests | Implemented and passed | 8 Play self-tests; 103 scenario/protocol/viewer checks; `AgentWarsTests`. |
| Self-play comparison | Executed vs random | Latest 100 games: 87W/6D/7L on final code, zero illegal actions/errors/timeouts; earlier 200-game run was 174W/7D/19L. Not tournament-team evidence. |
| Hosted WebSocket practice matches | Executed | Four latest matches: IDs/results in `docs/TEST_RESULTS.md`; 3W/1L across four matches, including a 25-turn loss and a final-code 19-turn win. |
| Tournament REST entry | Not exercised | Competition runs through the WebSocket SDK path in this agent. |
| Authoritative replay cross-check | Pending | No server replay export/API was available to compare simulator states. |
| Previous-stable/diverse opponent benchmark | Incomplete | Only random legal baseline is included in the current in-process harness. |
