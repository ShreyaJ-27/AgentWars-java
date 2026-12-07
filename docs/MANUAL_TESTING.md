# Manual practice testing

1. Open `D:\hackathons\AgentWars\AgentWars-java` in PowerShell.
2. Check Java:

   ```powershell
   java -version
   javac -version
   ```

   JDK 17+ is required (this workspace was verified with JDK 26).

3. Check configuration presence without printing values:

   ```powershell
   Test-Path .env
   Select-String -Path .env -Pattern '^\s*(export\s+)?TEAM_TOKEN\s*=\s*\S' | ForEach-Object { 'TEAM_TOKEN is present' }
   ```

4. Run automated tests when wanted:

   ```powershell
   .\scripts\run-tests.ps1 -SelfPlayGames 100
   ```

5. In the same terminal, point the agent at the deployed server. The existing `.env` token is loaded by `Play`; these process variables only select endpoint/mode/viewer port:

   ```powershell
   $env:SERVER_URL = 'https://agentwars.in'
   $env:MODE = 'practice'
   $env:VIEWER_PORT = '3000'
   .\scripts\run-local.ps1
   ```

   Expected safe startup includes build success, a diagnostics path under `logs/`, a viewer URL, `Connecting to wss://agentwars.in/ws/agent`, lobby status, and match-start information. The token is never printed.

6. Open `http://127.0.0.1:3000/` in the browser. Keep it open to follow live turns. After match end, use PREV/NEXT/scrubber/LATEST to inspect the recorded frames and action log. Set the pace to INSTANT to jump to the latest frame.
7. Watch the same terminal for one `[Decision]` line per turn, including legal moves, candidate maximin scores, reachable area, mobility, Voronoi differential, response risk, depth, elapsed time, and selected action. Match outcomes and WebSocket errors are also printed.
8. Inspect `logs/agent-<timestamp>.jsonl` for machine-readable per-turn data; no credentials are stored there.
9. Press Ctrl+C to stop. The viewer is hosted by the Java process and ends with it. Start another lobby session by setting the three environment variables again and rerunning `.\scripts\run-local.ps1`.
10. Distinguish connection failures (before `[Match] Started`, inspect endpoint/network/token validity without sharing the token) from turn failures (server error code and turn in the console; inspect the matching JSONL entry).

## Current verification

Four latest hosted practice matches completed: three wins and one loss; one match was Seat A loss by `NO_MOVES` after 25 decisions. The latest 100-game local comparison against random legal play achieved 87% wins and 6% draws. Neither result proves an 85% success rate against tournament teams. See `docs/TEST_RESULTS.md` for all match IDs and timing.

## Manual acceptance checklist

- [ ] Java version is 17 or newer.
- [ ] `.env` is detected.
- [ ] Required configuration is valid without printing its value.
- [ ] Agent compiles.
- [ ] Agent connects to `wss://agentwars.in/ws/agent`.
- [ ] Match starts.
- [ ] Agent makes a decision each requested turn.
- [ ] Match completes.
- [ ] Local viewer shows board, fog, trails, match info and action events.
- [ ] JSONL logs are created and contain no secrets.
- [ ] I can stop and restart the process.
- [ ] I can launch another practice match session.
