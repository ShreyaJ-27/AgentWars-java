# Manual testing

1. Open `D:\hackathons\AgentWars\AgentWars-java` in PowerShell or your IDE.
2. Check the JDK without showing configuration values:

   ```powershell
   java -version
   javac -version
   ```

   JDK 17 or later is required.

3. Check only that the protected config file and required key are present:

   ```powershell
   Test-Path .env
   Select-String -Path .env -Pattern '^\s*(export\s+)?TEAM_TOKEN\s*=\s*\S' | ForEach-Object { 'TEAM_TOKEN is present' }
   ```

   Do not use `Get-Content .env` in a shared terminal or screenshot.

4. Start the mock server using the exact command and endpoint supplied with its package. No server command is included in this repository yet.
5. Build and run local tests:

   ```powershell
   .\scripts\run-tests.ps1 -SelfPlayGames 100
   ```

   To validate `.env` and compile without connecting, run `.\scripts\run-local.ps1 -ValidateOnly`.

6. Start the agent:

   ```powershell
   .\scripts\run-local.ps1
   ```

   Expected safe startup is a compilation success, a diagnostics path under `logs/`, then the official client's connection/lobby messages. Connection success and match completion can only be confirmed when the server is running.

7. Start a practice match using the server's supplied UI/workflow. Watch the console for `Started`, turn/action progress, and `Ended`. The local viewer, when enabled, is documented at `http://127.0.0.1:3000/` or the fallback port printed at startup.
8. Inspect console status lines and the secret-free `logs/agent-<timestamp>.jsonl` file. It records match starts/ends and per-turn actions/timing, never credentials. Do not capture or share token values.
9. Stop with `Ctrl+C`. Restart with `.\scripts\run-local.ps1`; once the server is ready, repeat the server's match-start workflow for another match. Recompilation is performed by the launcher.
10. If connection fails before a match starts, check the server process, supplied endpoint, and network. If a match starts and an action is rejected, retain the nonsecret server error code/message and the turn number for diagnosis.

## Current evidence

The Java protocol fixture, simulator scenarios, and local self-play have been exercised. A live server connection, actual match, and viewer event flow have not been tested in this workspace because the mock server is not yet available.

## Manual acceptance checklist

- [ ] Java version is correct.
- [ ] `.env` is detected.
- [ ] Required configuration is valid.
- [ ] Agent compiles.
- [ ] Agent connects to mock server.
- [ ] Match starts.
- [ ] Agent makes legal moves.
- [ ] Match completes.
- [ ] Logs are created.
- [ ] No secrets appear in logs.
- [ ] I can stop and restart the agent.
- [ ] I can run another match without rebuilding manually if appropriate.
