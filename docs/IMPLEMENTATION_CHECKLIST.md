# Implementation checklist

Status reflects code and tests in this repository. “Implemented” does not imply authoritative server replay validation.

| Planned feature | Status | Evidence / limit |
|---|---|---|
| Actual starter API, directions, callbacks, config audit | Implemented | `docs/STARTER_AUDIT.md`; source contracts inspected. |
| `.env` loading and process-environment precedence | Implemented | `Play.loadConfig`; `run-local.ps1 -ValidateOnly`; values withheld. |
| Legal fallback before optional work | Implemented | `AgentStrategy.chooseAction`; forced zero-budget fallback scenario. |
| Board movement and legality | Implemented | Uses official `BoardState` helpers and `Sim.State.legalMoves`; edge/blocker tests. |
| Rules simulator | Implemented locally | `Sim.java`; deterministic collision, trail, pickup, bomb, blast, and terminal tests. Server replay comparison remains pending. |
| Flood-fill and immediate mobility | Implemented | Baseline uses known and optimistic reach separately. |
| Voronoi territory | Implemented | Simultaneous BFS, equal-distance cells neutral; tie test. |
| Simultaneous-response search | Implemented, bounded | Maximin responses over up to 12 belief scenarios; depths 1 and 2. |
| Iterative deepening and budget handling | Implemented, bounded | Uses `System.nanoTime`, `turnTimeoutMs`, a 50 ms second-depth cap, and last completed-depth result. |
| Fog belief | Implemented, approximate | Expands positions, filters visible-empty/blocked cells, and tracks confidence. No per-cell last-seen timestamp or server hidden state is used. |
| Bomb defense | Implemented, approximate | Searches possible hidden countdowns 2–5 in response branches. No server replay confirmation. |
| Offensive bomb planning | Implemented, highly selective | Requires two known escape first moves and no opponent escape through optimistic unknown terrain. Route assumptions need server-game validation. |
| Endgame survival | Implemented for small separated regions | Longest simple path DFS up to 12 cells; node/deadline-capped results are never scored as exact. |
| Protocol-level local fixture | Implemented | Parses a turn using `TurnState.fromProtocol` and round-trips `Action.toProtocolMap` with `client.Json`. |
| Fogged local self-play | Implemented | 100 candidate-versus-random games, side-swapped starts and deterministic seeds. No claims of statistical significance. |
| Diagnostics | Implemented | Secret-free JSONL under ignored `logs/`, plus starter console status. |
| Multiple baseline/self-play tournament | Incomplete | Current batch compares candidate against random only; prior stable, flood-fill, and diverse opponents are not included. |
| Authoritative mock-server games and replay verification | Pending external server | No mock-server process, command, endpoint, or replay data is in the repository yet. |
| Standard-input/standard-output agent mode | Not applicable to starter | Official entry point is the starter WebSocket client; local protocol fixture tests the real serializer/parser instead. |
