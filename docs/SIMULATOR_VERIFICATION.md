# Simulator verification

`Sim.java` is a deterministic full-state model based on the published 9×9 Isolation Arena rules. The local arena builds separate fogged `TurnState` instances, so agents do not receive the simulator's hidden state.

Coverage includes legal movement and bounds, simultaneous collisions, trail creation/persistence, pickup timing/collection/destruction, bomb placement/countdowns/blasts, obstacle preservation, trail clearing, owner elimination, simultaneous elimination, no-move terminal outcomes, and 5×5 visibility. The current harness passed 103 deterministic simulator, strategy, protocol and viewer payload checks.

A hosted WebSocket service is available and practice matches have been played. However, no authoritative exported per-turn replay was available to compare every simulator state against the server. Scenario tests establish behavior against the written rules; they do not prove exact server parity.
