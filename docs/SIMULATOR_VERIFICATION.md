# Simulator verification

`Sim.java` is a deterministic full-state rules model. The in-process arena keeps this state private and constructs `TurnState` observations with only the 5×5 visible trails/opponent; obstacles and the placed bomb remain global as described by the rule guide.

The deterministic suite covers board bounds and blockers; simultaneous same-destination collision; trail creation and persistence; start-of-turn no-move win/draw; pickup schedule, delay, center trail clearing, collection and collision destruction; all fuse lengths 2–5; post-movement blast timing; obstacle preservation; trail clearing; owner elimination; simultaneous elimination; and fog visibility.

Small separated regions are passed to `EndgameSolver`, which uses Warnsdorff-style move ordering and a node cap. The result is marked incomplete when the cap/deadline is reached; incomplete results do not affect evaluation.

The simulator has not been replay-compared with an authoritative server. The mock server and captured replay data are not available yet. The simulator tests establish behavior against the published rules, not server parity.
