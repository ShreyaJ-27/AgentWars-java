# Starter audit

## Repository and runtime

- The repository is a zero-dependency Java starter. There is no Maven or Gradle build file and no checked-in mock server, test framework, or server-start command.
- `README.md` documents JDK 17 or 21 and the direct compile command `javac -d out Play.java client/*.java`.
- The installed runtime during this audit was JDK 26; it compiled the Java 17-compatible sources.
- `Play.main` is the application entry point. `AgentClient.run` connects to a WebSocket endpoint and owns reconnect, protocol I/O, and viewer startup. The starter does not define a standard-input/standard-output agent protocol.

## Callback and protocol contracts

- Match start: `start` message parsed by `StartInfo.fromProtocol`, then `setupMatch(StartInfo, Map<String,Object>)`.
- Turn: `turn` message parsed by `TurnState.fromProtocol`, then the callback returns `client.Action`.
- Match end: `end` parsed by `EndInfo.fromProtocol`, then `onMatchEnd(EndInfo, Object, Map<String,Object>)`.
- Actions serialize through `Action.toProtocolMap(t)`: moves use `op=act`, `t`, and `move`; bombs use `op=act`, `t`, `act=BOMB`, and `cd`.
- Directions are `N, NE, E, SE, S, SW, W, NW`, in that order. North decrements row; east increments column.
- Coordinates are integer `[row, column]` pairs. The board is 9×9.
- `TurnState.opp` may be null when the opponent is hidden. `BoardState` retains known obstacles, trails, visibility, and last observed opponent position.
- `TurnState.deadlineMs` is parsed as a `long`, but the starter does not document its clock origin or units. The strategy does not compare it with `System.nanoTime()`.
- `StartInfo.turnTimeoutMs` and `maxStrikes` are parsed from start metadata. The strategy derives its internal compute budget from `turnTimeoutMs` and uses monotonic elapsed time.
- If a player has no normal legal move, the published game rules end the match before an action is needed. `Action` has no pass or terminal-action variant.
- The attached official rules guide says blasts clear trails but preserve fixed obstacles. `client.Action`'s JavaDoc says obstacles are destroyed; this conflict is resolved in favor of the official guide, without editing `client/`.

## Environment and local tools

- `AgentClient` reads `SERVER_URL`, `MODE`, `TEAM_NAME`, `TEAM_TOKEN`, and `VIEWER_PORT` only from process environment when using its convenience overload. `Play` now loads `.env` and passes those values to the explicit overload; process environment values take precedence.
- `TEAM_TOKEN` is required. Defaults are `ws://localhost:8080/ws/agent`, `practice`, `JavaStarter`, and viewer port `3000`.
- README confirms the local viewer at `http://127.0.0.1:3000/` with automatic fallback ports; port `0` disables it.
- `AgentLog` now writes local secret-free JSONL decision and match records under `logs/`; this directory is Git-ignored.
- `client.Profile` is an agent-only profiler, but it needs a running match source to profile callbacks.
- No server replay data or mock-server startup instructions were present in the repository. Live connection, completed server matches, and authoritative replay comparison remain pending server delivery.

## Working tree

The official `client/` sources were not changed. `.env` was already ignored and untracked and was preserved. `.env.example` contains placeholders only.
