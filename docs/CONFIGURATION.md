# Configuration

`Play.main` reads `.env` from the repository working directory. Values in the process environment override values in `.env`. The loader accepts `KEY=value`, optional `export KEY=value`, and single- or double-quoted values; it does not print loaded values.

| Key | Required | Default | Purpose |
|---|---:|---|---|
| `TEAM_TOKEN` | Yes | none | Authenticates the team slot. Keep private. |
| `SERVER_URL` | No | `ws://localhost:8080/ws/agent` | Official WebSocket endpoint. |
| `TEAM_NAME` | No | `JavaStarter` | Display name. |
| `VIEWER_PORT` | No | `3000` | Local viewer port; `0` disables it. |
| `MODE` | No | `practice` | Starter client mode. |

Copy `.env.example` to `.env` only if setting up a new checkout. This repository already has a user-provided `.env`; the launcher preserves it. The `.env` file is ignored by Git. Do not paste token values into commands or reports.

The PowerShell launcher checks for a nonempty required token without displaying it, compiles, then starts `Play`. The Java loader performs the actual parsing and environment precedence. The starter currently writes client status messages to the console and uses WebSocket protocol I/O; it does not define a JSON-lines stdin/stdout mode.
