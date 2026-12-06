# AgentWars Java Starter

Zero-dependency Java 17+/21 LTS starter kit for **AgentWars** (Isolation Arena).

> **Important:** **DO NOT modify `client/`**. Implement your agent strategy in [`Play.java`](Play.java).

## Requirements
- **Java 17 or 21 LTS** (no Maven, no Gradle, 100% Java standard library).

## Available Commands

```bash
# 1. Compile
javac -d out Play.java client/*.java

# 2. Run your agent (TEAM_TOKEN is required)
TEAM_TOKEN=<your-team-token> java -cp out Play

# 3. Run against a specific server URL
TEAM_TOKEN=<your-team-token> SERVER_URL=ws://<host>:8080/ws/agent java -cp out Play

# 4. Profile agent-only setupMatch / onTurn / onMatchEnd CPU & memory cost
TEAM_TOKEN=<your-team-token> java -cp out client.Profile
```

## Configuration (Environment Variables)
| Variable | Default | Description |
|---|---|---|
| `TEAM_TOKEN` | *(required)* | Secret team slot token (`Slot A` or `Slot B`). Client exits with an error if missing. |
| `SERVER_URL` | `ws://localhost:8080/ws/agent` | AgentWars WebSocket endpoint |
| `TEAM_NAME` | `JavaStarter` | Optional local display name |
| `VIEWER_PORT` | `3000` | Localhost viewer port (`3000`, falls back to `3001, 3002...` if busy; `0` disables) |

## Localhost Live Viewer
When `VIEWER_PORT` is non-zero, `LocalViewer` starts an offline HTTP + SSE viewer at `http://127.0.0.1:3000/` (or the next free port) showing:
- 9x9 arena grid with bright 5x5 fog-of-war vision box and dimmed memory cells
- Obstacles, trails, bomb pickup, placed bomb countdown, and agents
- Turn scrubber, match HUD, and live event log

## Project Structure
- `Play.java` — **Your agent code** (`setupMatch`, `onTurn`, `onMatchEnd`)
- `client/` — **DO NOT modify**:
  - `Json.java` — Zero-dependency JSON parser/serializer
  - `Action.java` — `Action.move(direction)` and `Action.placeBomb(countdown)`
  - `StartInfo.java`, `TurnState.java`, `EndInfo.java` — Protocol data types
  - `BoardState.java` — 9x9 fog-of-war memory & move legality helpers
  - `LocalViewer.java` & `viewer.html` — Offline localhost viewer (`HttpServer` + SSE)
  - `Profile.java` — Agent-only CPU & memory profiler (`client.Profile`)
  - `AgentClient.java` — `java.net.http.WebSocket` client with auto-reconnect and unified `lobby_join`
