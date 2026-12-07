# Troubleshooting

## JDK or compilation errors

- Run `java -version` and `javac -version`; install JDK 17 or later if either is missing or older.
- From the repository root run `.\scripts\build.ps1`.
- Confirm the official `client/` files remain present; do not patch them to fix strategy errors.

## Missing configuration

- Run `Test-Path .env` and the key-presence check in `MANUAL_TESTING.md`.
- `TEAM_TOKEN` is required. The launcher names a missing key but never prints its value.
- Process environment variables override `.env`; a blank process variable does not replace a nonblank file value.

## Cannot connect

- The Java starter defaults to `ws://localhost:8080/ws/agent` unless configured otherwise.
- Confirm the mock server is running and use the endpoint provided with that server. This repository has no server startup procedure.
- A rejected token is a server authentication/configuration issue; do not put the token in bug reports.

## Viewer unavailable

- The viewer defaults to port 3000 and automatically tries higher ports if occupied. Use the port announced by the client.
- Set `VIEWER_PORT=0` to disable the viewer.

## Match/action issues

- Server errors include a code/message on the client console. Record those and the turn number, excluding credentials.
- `AgentStrategy` retains a legal fallback if its bounded search is interrupted or encounters a runtime exception.
- If the callback is invoked with no legal move, the official rules say the server should have ended the match; there is no pass action in the starter protocol.
- Run `.\scripts\run-tests.ps1 -SelfPlayGames 100` for local deterministic regression and self-play.
