# Starter audit

## Repository and runtime

- Zero-dependency Java starter, no Maven/Gradle build file, no checked-in server executable or local server startup command.
- `Play.main` is the entry point. `AgentClient.run` owns WebSocket transport, lobby protocol, reconnect handling, callbacks, and the bundled local viewer.
- JDK 26 compiled the Java 17+ sources in this workspace.
- The latest `ShreyaJ-27/AgentWars-java` main commit was fetched and merged: `7fc0eee` (viewer payload/schema, URL normalization, and turn callback hardening).

## Protocol contracts verified in source

- `start` -> `StartInfo.fromProtocol` -> `setupMatch`.
- `turn` -> `TurnState.fromProtocol` and `BoardState.syncTurn` -> callback -> exactly one serialized `Action` per callback, with a legal fallback if the callback throws/returns null.
- `end` -> `EndInfo.fromProtocol` -> `onMatchEnd`.
- `lobby_done` ends the network session; the embedded viewer remains alive until Ctrl+C.
- Action maps: move uses `op=act`, `t`, `move`; bomb uses `op=act`, `t`, `act=BOMB`, `cd`.
- Directions are `N, NE, E, SE, S, SW, W, NW`; north decrements row, east increments column. Coordinates are `[row,column]` on a 9x9 board.
- `TurnState.opp` is null when hidden. Trails/opponent are limited to the 5x5 window; `BoardState` retains observation memory. Strategy decisions consume only this observation and memory.
- `turnTimeoutMs` comes from start metadata; deadline allocation uses local `System.nanoTime`. Parsed `deadlineMs` has no documented clock origin and is not mixed into this budget.
- Official rules guide is preferred over the starter JavaDoc where blast obstacle behavior conflicts: obstacles persist; trails clear.

## Configuration and live endpoint

- `Play` parses `.env` itself and process variables override file values. Required `TEAM_TOKEN` is validated without printing it.
- `AgentClient` normalizes a hosted HTTPS root to WSS and appends `/ws/agent` when absent. Verified connection used `https://agentwars.in` -> `wss://agentwars.in/ws/agent` in practice mode.
- The environment file remains unchanged, ignored and untracked. `.env.example` contains placeholders.
- PowerShell `run-local.ps1` compiles and starts the official client. The direct `javac` command only compiles; it does not connect or start a match. For the hosted service, use `docs/LOCAL_SETUP.md` to set `SERVER_URL` and `MODE` in process environment without overwriting `.env`.

## Viewer and logs

- Existing UI is served at `http://127.0.0.1:<VIEWER_PORT>/`; if the port is busy, startup prints a higher port.
- Latest upstream viewer contract uses `frames`, `knownTrails`, `endInfo`, and event objects `{ts,type,message}`. The browser renderer previously errored at `frame.knownTrails.map(...)` when the producer sent only `trails`; this caused the blank board. The battle log was empty because producer events were strings while the UI reads event fields. Upstream now fixes the schema; our pipeline also appends one actual selected-action event per received turn.
- The browser was verified against real replays: 81 grid cells, fog, trail/obstacle positions, HUD, current action, and turn action events. Hidden current opponent locations remain null until visible.
- JSONL diagnostics under ignored `logs/` contain per-match IDs, seat, positions/visibility, legal moves, candidate response scores and component estimates, depth, time, selected action, fallback and result. Token values are never logged.

## Test and service limits

- Self-play, protocol fixtures, viewer-state contract and simulator scenarios run locally.
- Actual hosted WebSocket practice matches were completed; see `docs/TEST_RESULTS.md` for match IDs and real outcomes.
- No local server executable/command exists in the repository. No independent replay export was available for simulator-vs-server turn comparison. The tournament REST route was not exercised; this agent uses the official WebSocket practice client.

## Repository safety

- No `.env` values were displayed or added to version control; `.env` remains ignored/untracked.
- Latest upstream starter files were merged. The only additional local `client/` change records the actual selected action in the existing viewer battle log; no replacement viewer/server was created.
