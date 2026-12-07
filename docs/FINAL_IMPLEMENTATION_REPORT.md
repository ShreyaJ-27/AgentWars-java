# Implementation report

## Implemented

- Deterministic legal fallback followed by known-space flood-fill, mobility, and Voronoi evaluation.
- `.env` loading in `Play` with process-environment precedence and no token-value diagnostics.
- Full-state deterministic simulator for the documented movement, collision, trail, pickup, bomb, blast, and terminal rules.
- Belief expansion for hidden opponent positions, with uncertainty-sensitive response scoring.
- Bounded maximin search across simultaneous action pairs, iterative depth 1/2, monotonic deadlines, and last-completed-depth fallback.
- A selective offensive bomb gate that requires multiple known owner escape routes and no opponent escape even under optimistic unknown terrain.
- Exact longest-simple-path evaluation for small separated regions; capped analyses are not treated as exact.
- JSON protocol fixture tests and fogged deterministic self-play.

## Verification summary

- Clean Java compilation and 95 local unit/scenario checks passed.
- 100 self-play games completed: W 85, D 4, L 11; illegal 0; strategy exceptions 0; internal-budget overruns 0.
- Decision-time p50 55.567 ms, p95 73.574 ms, maximum 123.045 ms.
- Simulated bomb use: 2 placements, 1 opponent elimination, no owner deaths or bomb draws.
- No authoritative server replay comparison or live mock-server match was possible before server delivery.

## Remaining limitations

- Search is bounded to two simultaneous action-pair depths and 12 opponent-position hypotheses.
- The bomb planner is deliberately selective and uses route-based escape analysis; server replay verification is still needed before relying on its tactical assumptions.
- Hidden countdown scenarios are searched, but no match has tested countdown visibility against the server.
- Self-play currently compares the candidate with a random legal baseline; it does not establish superiority to diverse agents or statistical significance.
- The official client speaks WebSocket and owns connection/reconnection. The repository has no stdin/stdout protocol entry point.
- The mock server's startup command/endpoint and replay format remain external dependencies.
- The full feature-by-feature status is recorded in `docs/IMPLEMENTATION_CHECKLIST.md`.

## Commands

From the repository root in PowerShell:

```powershell
.\scripts\build.ps1
.\scripts\run-tests.ps1 -SelfPlayGames 100
.\scripts\run-local.ps1
```

The last command is ready to connect when the mock/practice server and its supplied endpoint are available. `.env` was preserved, ignored, and untracked. No files in `client/` were modified.
