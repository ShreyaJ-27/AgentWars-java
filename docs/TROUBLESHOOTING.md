# Troubleshooting

## JDK or compilation errors

- Run `java -version` and `javac -version`; JDK 17 or newer is required.
- From the repository root run `.\scripts\build.ps1`.

## Missing configuration

- Use `Test-Path .env` and the key-presence check in `docs/MANUAL_TESTING.md`.
- `TEAM_TOKEN` is required. The launcher reports only its variable name if missing; it never prints the value.
- Process environment variables override `.env`.

## Cannot connect or the client sits in the lobby

- For the supplied hosted service, set `$env:SERVER_URL = 'https://agentwars.in'` and `$env:MODE = 'practice'` before `.\scripts\run-local.ps1`.
- The client prints the normalized WebSocket path `wss://agentwars.in/ws/agent` without token details.
- Confirm network access and inspect nonsecret server error code/messages. Do not paste or screenshot `.env`.
- The server assigns the practice opponent after `lobby_join`; there is no local mock-server command in this repository.

## Viewer unavailable or blank

- Open the exact viewer URL printed at startup; if 3000 is busy it may use a higher port.
- The local viewer is hosted by the agent process and remains alive after `lobby_done` until Ctrl+C. If it is stopped, relaunch the agent.
- Refresh after a new launch so the page reconnects to the new process's `/state` and `/events`.
- During play, hidden opponent positions are intentionally omitted outside the 5x5 vision window.

## Match or action problems

- Console decision lines and `logs/agent-<timestamp>.jsonl` show observations, legal candidates, scores, depth, timing, fallback status, chosen action and outcome.
- `AgentStrategy` keeps a legal fallback before bounded search; if optional search aborts it returns the last completed depth.
- Run `.\scripts\run-tests.ps1 -SelfPlayGames 100` for simulator, protocol, viewer-payload and self-play checks.
