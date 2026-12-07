import client.Action;
import client.BoardState;
import client.StartInfo;
import client.TurnState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Belief-aware, bounded simultaneous-response strategy used by the protocol callback. */
public final class AgentStrategy {
    private static final int MAX_BELIEF_SCENARIOS = 12;
    private static long strategyExceptions;

    private AgentStrategy() {}

    public static synchronized long strategyExceptionCount() { return strategyExceptions; }

    public static final class MatchMemory {
        final long turnTimeoutMs;
        final long matchSeed;
        final boolean[][] belief = new boolean[9][9];
        int lastUpdateTurn;
        int lastObservedTurn;
        int lastSeenRow;
        int lastSeenCol;

        public MatchMemory(StartInfo start) {
            turnTimeoutMs = start.turnTimeoutMs;
            matchSeed = start.matchId == null ? 0L : start.matchId.hashCode() * 0x9E3779B97F4A7C15L;
            if (start.oppStart != null) {
                lastSeenRow = start.oppStart[0]; lastSeenCol = start.oppStart[1];
                belief[lastSeenRow][lastSeenCol] = true;
            }
        }

        void update(TurnState state) {
            if (state.opp != null && valid(state.opp[0], state.opp[1])) {
                clear(belief);
                belief[state.opp[0]][state.opp[1]] = true;
                lastSeenRow = state.opp[0]; lastSeenCol = state.opp[1];
                lastObservedTurn = state.t;
                lastUpdateTurn = state.t;
                return;
            }
            int steps = Math.max(0, state.t - lastUpdateTurn);
            if (lastUpdateTurn == 0 && state.t <= 1) steps = 0;
            for (int step = 0; step < steps; step++) expand(state.board, state.pos);

            // A null opponent means every cell in this turn's vision is confirmed not to contain it.
            for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
                if (state.board.isVisible(r, c) || state.board.isBlocked(r, c)
                        || (state.pos != null && state.pos[0] == r && state.pos[1] == c)) belief[r][c] = false;
            }
            if (empty(belief)) {
                // Contradictory stale memory: retain uncertainty over unseen traversable cells.
                for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
                    if (!state.board.isVisible(r, c) && !state.board.isBlocked(r, c)
                            && (state.pos == null || state.pos[0] != r || state.pos[1] != c)) belief[r][c] = true;
                }
            }
            lastUpdateTurn = state.t;
        }

        private void expand(BoardState board, int[] ourPos) {
            boolean[][] next = new boolean[9][9];
            for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (belief[r][c]) {
                // Staying is retained as a possibility because the hidden opponent may have a bomb.
                if (!board.isBlocked(r, c)) next[r][c] = true;
                for (String direction : BoardState.DIRECTIONS) {
                    int[] p = BoardState.simulateMove(new int[] {r, c}, direction);
                    if (board.inBounds(p[0], p[1]) && !board.isBlocked(p[0], p[1])
                            && (ourPos == null || p[0] != ourPos[0] || p[1] != ourPos[1])) next[p[0]][p[1]] = true;
                }
            }
            clear(belief);
            for (int r = 0; r < 9; r++) System.arraycopy(next[r], 0, belief[r], 0, 9);
        }

        List<int[]> positions() {
            List<int[]> result = new ArrayList<>();
            for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (belief[r][c]) result.add(new int[] {r, c});
            result.sort(Comparator.comparingInt((int[] p) -> Math.abs(p[0] - 4) + Math.abs(p[1] - 4))
                .thenComparingInt(p -> p[0] * 9 + p[1]));
            if (result.size() > MAX_BELIEF_SCENARIOS) return new ArrayList<>(result.subList(0, MAX_BELIEF_SCENARIOS));
            return result;
        }

        double confidence() {
            int count = 0;
            for (boolean[] row : belief) for (boolean cell : row) if (cell) count++;
            int hiddenAge = Math.max(0, lastUpdateTurn - lastObservedTurn);
            return 1.0 / (1.0 + Math.log(Math.max(1, count)) + 0.2 * hiddenAge);
        }

        private static boolean valid(int r, int c) { return r >= 0 && r < 9 && c >= 0 && c < 9; }
        private static void clear(boolean[][] cells) { for (boolean[] row : cells) java.util.Arrays.fill(row, false); }
        private static boolean empty(boolean[][] cells) { for (boolean[] row : cells) for (boolean cell : row) if (cell) return false; return true; }
    }

    public static Action chooseAction(TurnState state, MatchMemory memory) {
        return chooseDecision(state, memory).action;
    }

    /** Test hook: a nonnegative override caps the optional search cutoff in milliseconds. */
    static Action chooseAction(TurnState state, MatchMemory memory, long budgetOverrideMs) {
        return chooseDecision(state, memory, budgetOverrideMs).action;
    }

    public static final class Decision {
        public final Action action;
        public final java.util.Map<String, Integer> candidateScores;
        public final java.util.Map<String, java.util.Map<String, Object>> candidateAnalysis;
        public final int completedDepth;
        public final int beliefCount;
        public final double beliefConfidence;
        public final boolean fallback;
        public final String reason;
        public final double elapsedMs;

        Decision(Action action, java.util.Map<String, Integer> scores,
                java.util.Map<String, java.util.Map<String, Object>> analysis, int depth, int beliefCount,
                double beliefConfidence, boolean fallback, String reason, long elapsedNanos) {
            this.action = action;
            this.candidateScores = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(scores));
            java.util.Map<String, java.util.Map<String, Object>> copied = new java.util.LinkedHashMap<>();
            analysis.forEach((key, value) -> copied.put(key,
                java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(value))));
            this.candidateAnalysis = java.util.Collections.unmodifiableMap(copied);
            this.completedDepth = depth;
            this.beliefCount = beliefCount;
            this.beliefConfidence = beliefConfidence;
            this.fallback = fallback;
            this.reason = reason;
            this.elapsedMs = elapsedNanos / 1_000_000.0;
        }
    }

    public static Decision chooseDecision(TurnState state, MatchMemory memory) {
        return chooseDecision(state, memory, -1L);
    }

    private static Decision chooseDecision(TurnState state, MatchMemory memory, long budgetOverrideMs) {
        Action fallback = legalFallback(state);
        if (fallback == null) throw new IllegalStateException("No legal move exists; the server should have ended the match");
        long startNs = System.nanoTime();
        long hardMs = memory == null || memory.turnTimeoutMs <= 0
            ? 500L : Math.min(1500L, memory.turnTimeoutMs / 2L);
        if (hardMs < 1) hardMs = 1;
        long softMs = Math.min(1000L, hardMs * 4L / 5L);
        if (budgetOverrideMs >= 0) softMs = Math.min(softMs, budgetOverrideMs);
        long softDeadline = startNs + softMs * 1_000_000L;
        try {
            if (memory != null) memory.update(state);
            Action tacticalBomb = BombTactics.forcedKill(state,
                Math.min(softDeadline, System.nanoTime() + 15_000_000L));
            if (tacticalBomb != null) return makeDecision(tacticalBomb, java.util.Map.of(), 0, memory,
                false, "forced_kill", startNs);
            List<int[]> hypotheses = memory == null ? new ArrayList<>() : memory.positions();
            if (state.opp != null) hypotheses = List.of(state.opp.clone());
            if (hypotheses.isEmpty()) return makeDecision(Play.chooseAction(state), java.util.Map.of(), 0,
                memory, true, "no_opponent_belief", startNs);
            double riskWeight = state.opp != null ? 0.60
                : 0.60 + 0.35 * (1.0 - (memory == null ? 0.0 : memory.confidence()));
            List<String> legal = state.board.legalMoves(state.pos, state.opp);
            long tieSeed = (memory == null ? 0L : memory.matchSeed) ^ (0xD1B54A32D192ED03L * state.t);
            SearchPass shallow = search(state, hypotheses, legal, softDeadline, false, riskWeight, tieSeed);
            if (!shallow.complete) return makeDecision(fallback, java.util.Map.of(), 0, memory,
                true, "deadline_before_depth_1", startNs);
            Action best = shallow.action;
            if (System.nanoTime() >= softDeadline) return makeDecision(best, shallow.scores, shallow.analysis, 1, memory,
                false, "maximin_depth_1", startNs);

            // Deepen by one complete simultaneous action pair. An interrupted iteration is discarded.
            long deepDeadline = Math.min(softDeadline, System.nanoTime() + 50_000_000L);
            SearchPass deeper = search(state, hypotheses, legal, deepDeadline, true, riskWeight, tieSeed);
            return deeper.complete
                ? makeDecision(deeper.action, deeper.scores, deeper.analysis, 2, memory, false, "maximin_depth_2", startNs)
                : makeDecision(best, shallow.scores, shallow.analysis, 1, memory, false, "last_completed_depth_1", startNs);
        } catch (RuntimeException ex) {
            synchronized (AgentStrategy.class) { strategyExceptions++; }
            System.err.println("[Agent] Search error; using legal fallback (" + ex.getClass().getSimpleName() + ")");
            return makeDecision(fallback, java.util.Map.of(), 0, memory, true,
                "strategy_exception_" + ex.getClass().getSimpleName(), startNs);
        }
    }

    private static Decision makeDecision(Action action, java.util.Map<String, Integer> scores, int depth,
            MatchMemory memory, boolean fallback, String reason, long startNs) {
        return makeDecision(action, scores, java.util.Map.of(), depth, memory, fallback, reason, startNs);
    }

    private static Decision makeDecision(Action action, java.util.Map<String, Integer> scores,
            java.util.Map<String, java.util.Map<String, Object>> analysis, int depth, MatchMemory memory,
            boolean fallback, String reason, long startNs) {
        return new Decision(action, scores, analysis, depth, memory == null ? 0 : memory.positions().size(),
            memory == null ? 0.0 : memory.confidence(), fallback, reason, System.nanoTime() - startNs);
    }

    private static final class SearchPass {
        final Action action;
        final boolean complete;
        final java.util.Map<String, Integer> scores;
        final java.util.Map<String, java.util.Map<String, Object>> analysis;
        SearchPass(Action action, boolean complete, java.util.Map<String, Integer> scores,
                java.util.Map<String, java.util.Map<String, Object>> analysis) {
            this.action = action; this.complete = complete; this.scores = scores; this.analysis = analysis;
        }
    }

    private static SearchPass search(TurnState observation, List<int[]> hypotheses, List<String> legal,
            long deadline, boolean deepen, double riskWeight, long tieSeed) {
        Action bestAction = legal.isEmpty() ? null : Action.move(legal.get(0));
        int bestValue = Integer.MIN_VALUE;
        java.util.Map<String, Integer> scores = new java.util.LinkedHashMap<>();
        java.util.Map<String, java.util.Map<String, Object>> analysis = new java.util.LinkedHashMap<>();
        List<String> ordered = new ArrayList<>(legal);
        ordered.sort((a, b) -> Long.compareUnsigned(tieRank(tieSeed, a), tieRank(tieSeed, b)));
        for (String direction : ordered) {
            if (System.nanoTime() >= deadline) return new SearchPass(bestAction, false, scores, analysis);
            int worst = Integer.MAX_VALUE;
            long total = 0;
            int samples = 0;
            int adverseResponses = 0;
            long ourSpaceTotal = 0, opponentSpaceTotal = 0, ourMobilityTotal = 0;
            long opponentMobilityTotal = 0, territoryTotal = 0;
            for (int[] opponent : hypotheses) {
                if (opponent[0] == observation.pos[0] && opponent[1] == observation.pos[1]) continue;
                for (Sim.State root : simulationStates(observation, opponent)) {
                    List<String> replies = root.legalMoves(1);
                    if (replies.isEmpty()) {
                        int value = 100_000;
                        worst = Math.min(worst, value); total += value; samples++;
                        continue;
                    }
                    for (String reply : replies) {
                        if (System.nanoTime() >= deadline) return new SearchPass(bestAction, false, scores, analysis);
                        Sim.Step step;
                        try {
                            step = Sim.resolveTurn(root, Action.move(direction), Action.move(reply));
                        } catch (IllegalArgumentException invalidHypothesis) {
                            continue;
                        }
                        int value;
                        if (deepen && step.state.winner == Sim.ONGOING) {
                            Continuation continuation = continuation(step.state, 0, deadline);
                            if (!continuation.complete) return new SearchPass(bestAction, false, scores, analysis);
                            value = continuation.value;
                        } else {
                            value = evaluate(step.state, 0, deadline);
                        }
                        worst = Math.min(worst, value);
                        total += value;
                        samples++;
                        if (value < 0) adverseResponses++;
                        ourSpaceTotal += reachable(step.state, 0);
                        opponentSpaceTotal += reachable(step.state, 1);
                        ourMobilityTotal += step.state.legalMoves(0).size();
                        opponentMobilityTotal += step.state.legalMoves(1).size();
                        territoryTotal += territory(step.state, 0);
                    }
                }
            }
            if (samples == 0) continue;
            int mean = (int) (total / samples);
            int robust = (int) (riskWeight * worst + (1.0 - riskWeight) * mean);
            scores.put(direction, robust);
            java.util.Map<String, Object> metrics = new java.util.LinkedHashMap<>();
            metrics.put("maximinScore", robust);
            metrics.put("worstResponseScore", worst);
            metrics.put("meanResponseScore", mean);
            metrics.put("responseCount", samples);
            metrics.put("adverseResponseCount", adverseResponses);
            if (samples > 0) {
                metrics.put("ourReachableSpace", (double) ourSpaceTotal / samples);
                metrics.put("opponentReachableSpace", (double) opponentSpaceTotal / samples);
                metrics.put("ourImmediateMobility", (double) ourMobilityTotal / samples);
                metrics.put("opponentImmediateMobility", (double) opponentMobilityTotal / samples);
                metrics.put("voronoiTerritoryDifference", (double) territoryTotal / samples);
            }
            analysis.put(direction, metrics);
            if (robust > bestValue) { bestValue = robust; bestAction = Action.move(direction); }
        }
        return new SearchPass(bestAction, true, scores, analysis);
    }

    private static long tieRank(long seed, String direction) {
        long z = seed ^ (0x9E3779B97F4A7C15L * direction.hashCode());
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static final class Continuation {
        final int value;
        final boolean complete;
        Continuation(int value, boolean complete) { this.value = value; this.complete = complete; }
    }

    private static Continuation continuation(Sim.State afterPair, int ourPlayer, long deadline) {
        Sim.State start = Sim.prepareTurn(afterPair);
        if (start.winner != Sim.ONGOING) return new Continuation(evaluate(start, ourPlayer, deadline), true);
        List<String> ours = start.legalMoves(ourPlayer), theirs = start.legalMoves(1 - ourPlayer);
        if (ours.isEmpty() || theirs.isEmpty()) return new Continuation(evaluate(start, ourPlayer, deadline), true);
        int best = Integer.MIN_VALUE;
        for (String ourMove : ours) {
            int worst = Integer.MAX_VALUE;
            for (String theirMove : theirs) {
                if (System.nanoTime() >= deadline) return new Continuation(0, false);
                Action a = ourPlayer == 0 ? Action.move(ourMove) : Action.move(theirMove);
                Action b = ourPlayer == 0 ? Action.move(theirMove) : Action.move(ourMove);
                Sim.Step child = Sim.resolveTurn(start, a, b);
                worst = Math.min(worst, evaluate(child.state, ourPlayer, deadline));
            }
            best = Math.max(best, worst);
        }
        return new Continuation(best, true);
    }

    private static Action legalFallback(TurnState state) {
        List<String> moves = state.board.legalMoves(state.pos, state.opp);
        return moves.isEmpty() ? null : Action.move(moves.get(0));
    }

    private static List<Sim.State> simulationStates(TurnState observation, int[] opponent) {
        boolean[][] obstacles = new boolean[9][9];
        boolean[][] trails = new boolean[9][9];
        for (int[] p : observation.board.getAllObstacles()) obstacles[p[0]][p[1]] = true;
        for (int[] p : observation.board.getAllKnownTrails()) trails[p[0]][p[1]] = true;
        Sim.State result = new Sim.State(observation.t, observation.pos, opponent, obstacles, 13);
        for (int r = 0; r < 9; r++) System.arraycopy(trails[r], 0, result.trails[r], 0, 9);
        result.hasBomb[0] = observation.hasBomb;
        result.pickupAppeared = true; // Unobserved appearance timing is unknown; never invent a spawn in search.
        result.pickupAvailable = observation.pickup;
        result.pickupDestroyed = !observation.pickup;
        if (observation.placed == null || observation.placed.pos == null) return List.of(result);
        List<Sim.State> possibilities = new ArrayList<>();
        for (int countdown : possibleBombCountdowns(observation.t, observation.placed.pt, observation.placed.cd)) {
            Sim.State possibility = result.copy();
            possibility.bomb = new Sim.Bomb(-1, observation.placed.pos[0], observation.placed.pos[1],
                observation.placed.pt, countdown);
            possibilities.add(possibility);
        }
        return possibilities;
    }

    static int[] possibleBombCountdowns(int turn, int placementTurn, Integer visibleCountdown) {
        if (visibleCountdown != null) {
            if (visibleCountdown < 2 || visibleCountdown > 5) return new int[0];
            return new int[] {visibleCountdown};
        }
        int first = Math.max(2, turn - placementTurn);
        if (first > 5) return new int[0];
        int[] values = new int[6 - first];
        for (int i = 0; i < values.length; i++) values[i] = first + i;
        return values;
    }

    private static int evaluate(Sim.State s, int ourPlayer, long deadline) {
        int other = 1 - ourPlayer;
        if (s.winner == ourPlayer) return 100_000;
        if (s.winner == other) return -100_000;
        if (s.winner == Sim.DRAW) return 0;
        int mine = reachable(s, ourPlayer), theirs = reachable(s, other);
        int myMoves = s.legalMoves(ourPlayer).size(), theirMoves = s.legalMoves(other).size();
        int territory = territory(s, ourPlayer);
        int value = 8 * (mine - theirs) + 5 * (myMoves - theirMoves) + 2 * territory;
        if (mine <= 12 && theirs <= 12) {
            EndgameSolver.Result endgame = EndgameSolver.analyze(s, ourPlayer, 12, 1024, deadline);
            // Only completed exact searches affect play; a capped DFS remains an estimate, not a proof.
            if (endgame != null && endgame.exact) value += 20 * endgame.differential();
        }
        return value;
    }

    private static int reachable(Sim.State s, int player) {
        boolean[][] seen = new boolean[s.size][s.size];
        int[] queue = new int[s.size * s.size];
        int head = 0, tail = 0, r0 = s.pos[player][0], c0 = s.pos[player][1];
        queue[tail++] = r0 * s.size + c0; seen[r0][c0] = true;
        while (head < tail) {
            int cell = queue[head++], r = cell / s.size, c = cell % s.size;
            for (String d : BoardState.DIRECTIONS) {
                int[] delta = BoardState.delta(d); int nr = r + delta[0], nc = c + delta[1];
                if (!s.inBounds(nr, nc) || seen[nr][nc] || s.blocked(nr, nc)
                        || (nr == s.pos[1 - player][0] && nc == s.pos[1 - player][1])) continue;
                seen[nr][nc] = true; queue[tail++] = nr * s.size + nc;
            }
        }
        return tail;
    }

    private static int territory(Sim.State s, int ourPlayer) {
        int n = s.size * s.size;
        int[][] dist = {new int[n], new int[n]};
        java.util.Arrays.fill(dist[0], -1); java.util.Arrays.fill(dist[1], -1);
        for (int p = 0; p < 2; p++) {
            int[] q = new int[n]; int head = 0, tail = 0;
            int start = s.pos[p][0] * s.size + s.pos[p][1]; dist[p][start] = 0; q[tail++] = start;
            while (head < tail) {
                int cell = q[head++], r = cell / s.size, c = cell % s.size;
                for (String d : BoardState.DIRECTIONS) {
                    int[] delta = BoardState.delta(d); int nr = r + delta[0], nc = c + delta[1];
                    if (!s.inBounds(nr, nc) || s.blocked(nr, nc)
                            || (nr == s.pos[0][0] && nc == s.pos[0][1])
                            || (nr == s.pos[1][0] && nc == s.pos[1][1])) continue;
                    int next = nr * s.size + nc;
                    if (dist[p][next] >= 0) continue;
                    dist[p][next] = dist[p][cell] + 1; q[tail++] = next;
                }
            }
        }
        int score = 0;
        for (int i = 0; i < n; i++) {
            int a = dist[ourPlayer][i], b = dist[1 - ourPlayer][i];
            if (a >= 0 && (b < 0 || a < b)) score++;
            else if (b >= 0 && (a < 0 || b < a)) score--;
        }
        return score;
    }
}
