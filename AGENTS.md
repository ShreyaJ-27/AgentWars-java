# AgentWars Java Starter — Agent Instructions

## Hard Rules
- **DO NOT modify anything inside `client/`**. All networking, JSON parsing, fog-of-war board memory, profiler, and the local viewer live in `client/` and must remain untouched.
- **Only edit `Play.java`** (and any additional helper classes you create in the default package or your own packages outside `client/`).
- **Zero external dependencies**: This project uses 100% Java 17+/21 LTS standard library (`java.net.http.WebSocket`, `com.sun.net.httpserver.HttpServer`). Do not add Maven, Gradle, or external JARs.

## Available Commands
```bash
# Compile
javac -d out Play.java client/*.java

# Run the agent (TEAM_TOKEN is required; server assigns opponent automatically)
TEAM_TOKEN=<your-team-token> java -cp out Play

# Profile agent-only CPU & memory across matches
TEAM_TOKEN=<your-team-token> java -cp out client.Profile
```

### Environment Variables
- `TEAM_TOKEN`: **Required.** Secret team slot token (`Slot A` or `Slot B`). Used for both dev/practice and championship servers; throws `IllegalArgumentException` if missing.
- `SERVER_URL`: WebSocket server URL (default: `ws://localhost:8080/ws/agent`)
- `TEAM_NAME`: Optional local display name (default: `JavaStarter`)
- `VIEWER_PORT`: Local HTTP viewer port (default: `3000`, auto-falls back to `3001, 3002...` if busy, `0` disables)

## Game & API Reference
- **Board**: 9x9 grid (`0..8` rows and cols), centre `[4, 4]`.
- **Directions**: `"N"`, `"NE"`, `"E"`, `"SE"`, `"S"`, `"SW"`, `"W"`, `"NW"` where `N` is `row - 1`, `S` is `row + 1`, `W` is `col - 1`, `E` is `col + 1`.
- **Fog of War**: Each turn you only receive `trails` and `opp` within a 5x5 window (`|r - pos.row| <= 2` and `|c - pos.col| <= 2`). `BoardState` automatically maintains a 9x9 memory map and syncs all 5x5 visible cells each turn (so bomb-cleared trails are removed from memory).
- **Actions**:
  - `Action.move(dir)` — move to an adjacent legal cell.
  - `Action.placeBomb(cd)` — place a held bomb (`hasBomb == true`) with countdown `2`, `3`, `4`, or `5` turns.
- **Helpers on `TurnState` / `BoardState`**:
  - `state.board.legalMoves(state.pos, state.opp)` -> `List<String>`
  - `state.board.isLegalMove(state.pos, dir, state.opp)` -> `boolean`
  - `BoardState.simulateMove(pos, dir)` -> `int[]` (`{row, col}`)
  - `state.board.isVisible(r, c)` -> `boolean`
  - `state.board.isBlocked(r, c)` -> `boolean`

## Hooks in `Play.java`
- `setupMatch(StartInfo start, Map<String, Object> tournamentState)`: called once at the start of each match; return a per-match state object (`matchState`).
- `onTurn(TurnState state, Object matchState, Map<String, Object> tournamentState)`: called each turn before `state.deadlineMs`; return an `Action`.
- `onMatchEnd(EndInfo end, Object matchState, Map<String, Object> tournamentState)`: called when a match finishes; update `tournamentState` here to learn across matches.
