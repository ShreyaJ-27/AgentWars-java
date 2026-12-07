import client.Action;
import client.BoardState;
import client.StartInfo;
import client.TurnState;
import java.util.ArrayList;
import java.util.List;

/** Belief-aware, bounded simultaneous-response strategy used by the protocol callback. */
public final class AgentStrategy {
    private static final int MAX_BELIEF_SCENARIOS = 12;
    private static final int BOMB_RESOURCE_VALUE = 40;
    private static final int[][] MOVE_DELTA = {{-1,0},{-1,1},{0,1},{1,1},{1,0},{1,-1},{0,-1},{-1,-1}};
    private static long strategyExceptions;

    private AgentStrategy() {}

    public static synchronized long strategyExceptionCount() { return strategyExceptions; }

    public static final class MatchMemory {
        final long turnTimeoutMs;
        final long matchSeed;
        final boolean[][] belief = new boolean[9][9];
        final int[] observedMoveCounts = new int[BoardState.DIRECTIONS.size()];
        int observedMoves;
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
                if (lastObservedTurn + 1 == state.t) {
                    int dr = state.opp[0] - lastSeenRow, dc = state.opp[1] - lastSeenCol;
                    for (int i = 0; i < BoardState.DIRECTIONS.size(); i++) {
                        int[] delta = BoardState.delta(BoardState.DIRECTIONS.get(i));
                        if (delta[0] == dr && delta[1] == dc) {
                            observedMoveCounts[i]++;
                            observedMoves++;
                            break;
                        }
                    }
                }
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
            result.sort((a, b) -> Integer.compare(a[0] * 9 + a[1], b[0] * 9 + b[1]));
            return result;
        }

        /** Retains threat and topology diversity instead of selecting hidden positions near board center. */
        List<int[]> scenarioPositions(int[] ourPos, BoardState board) {
            List<int[]> candidates = positions();
            if (candidates.size() <= MAX_BELIEF_SCENARIOS) return candidates;
            List<int[]> selected = new ArrayList<>(MAX_BELIEF_SCENARIOS);
            for (int i = 0; i < 4 && selected.size() < MAX_BELIEF_SCENARIOS; i++)
                addExtremum(candidates, selected, p -> manhattan(p, ourPos), false); // nearest threats
            addExtremum(candidates, selected, p -> manhattan(p, ourPos), true);  // distant uncertainty
            if (valid(lastSeenRow, lastSeenCol) && belief[lastSeenRow][lastSeenCol])
                addCandidate(candidates, selected, lastSeenRow, lastSeenCol);
            for (int i = 0; i < 3 && selected.size() < MAX_BELIEF_SCENARIOS; i++) {
                int[] best = null; int bestScore = Integer.MIN_VALUE;
                for (int[] p : candidates) if (!contains(selected, p)) {
                    int moves = 0;
                    for (String d : BoardState.DIRECTIONS) {
                        int[] delta = BoardState.delta(d); int r = p[0] + delta[0], c = p[1] + delta[1];
                        if (board.inBounds(r, c) && !board.isBlocked(r, c)
                                && (ourPos == null || r != ourPos[0] || c != ourPos[1])) moves++;
                    }
                    int score = moves * 100 - Math.abs(p[0] - ourPos[0]) - Math.abs(p[1] - ourPos[1]);
                    if (score > bestScore) { best = p; bestScore = score; }
                }
                if (best != null) selected.add(best);
            }
            // Farthest-point sampling preserves separated corridors and distinct regions.
            while (selected.size() < MAX_BELIEF_SCENARIOS && selected.size() < candidates.size()) {
                int[] best = null; int bestDistance = -1;
                for (int[] p : candidates) if (!contains(selected, p)) {
                    int nearest = Integer.MAX_VALUE;
                    for (int[] q : selected) nearest = Math.min(nearest, squaredDistance(p, q));
                    if (nearest > bestDistance || (nearest == bestDistance
                            && (best == null || p[0] * 9 + p[1] < best[0] * 9 + best[1]))) {
                        best = p; bestDistance = nearest;
                    }
                }
                if (best == null) break;
                selected.add(best);
            }
            return selected;
        }

        double opponentMoveModelStrength() {
            return observedMoves < 3 ? 0.0 : Math.min(0.35, observedMoves / (observedMoves + 12.0) * 0.35);
        }

        double replyProbability(String direction, List<String> legalReplies) {
            if (legalReplies.isEmpty()) return 0.0;
            double strength = opponentMoveModelStrength();
            int dirIndex = -1;
            for (int i = 0; i < BoardState.DIRECTIONS.size(); i++)
                if (BoardState.DIRECTIONS.get(i).equals(direction)) { dirIndex = i; break; }
            int count = dirIndex < 0 ? 0 : observedMoveCounts[dirIndex];
            int legalObserved = 0;
            for (String reply : legalReplies) {
                for (int i = 0; i < BoardState.DIRECTIONS.size(); i++)
                    if (BoardState.DIRECTIONS.get(i).equals(reply)) legalObserved += observedMoveCounts[i];
            }
            double learned = (count + 1.0) / (legalObserved + legalReplies.size());
            return (1.0 - strength) / legalReplies.size() + strength * learned;
        }

        private static int manhattan(int[] p, int[] q) {
            return q == null ? 0 : Math.abs(p[0] - q[0]) + Math.abs(p[1] - q[1]);
        }
        private static int squaredDistance(int[] a, int[] b) {
            int dr = a[0] - b[0], dc = a[1] - b[1]; return dr * dr + dc * dc;
        }
        private static boolean contains(List<int[]> list, int[] p) {
            for (int[] q : list) if (q[0] == p[0] && q[1] == p[1]) return true;
            return false;
        }
        private static void addCandidate(List<int[]> candidates, List<int[]> selected, int r, int c) {
            for (int[] p : candidates) if (p[0] == r && p[1] == c && !contains(selected, p)) { selected.add(p); return; }
        }
        private static void addExtremum(List<int[]> candidates, List<int[]> selected,
                java.util.function.ToIntFunction<int[]> score, boolean max) {
            int[] best = null; int value = max ? Integer.MIN_VALUE : Integer.MAX_VALUE;
            for (int[] p : candidates) {
                int next = score.applyAsInt(p);
                if ((max ? next > value : next < value) && !contains(selected, p)) { best = p; value = next; }
            }
            if (best != null) selected.add(best);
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
            ? 450L : Math.min(900L, Math.max(1L, memory.turnTimeoutMs / 3L));
        if (hardMs < 1) hardMs = 1;
        long softMs = Math.min(600L, hardMs * 2L / 3L);
        if (budgetOverrideMs >= 0) softMs = Math.min(softMs, budgetOverrideMs);
        long softDeadline = startNs + softMs * 1_000_000L;
        try {
            if (memory != null) memory.update(state);
            Action tacticalBomb = BombTactics.forcedKill(state,
                Math.min(softDeadline, System.nanoTime() + 15_000_000L));
            if (tacticalBomb != null) return makeDecision(tacticalBomb, java.util.Map.of(), 0, memory,
                false, "forced_kill", startNs);
            List<int[]> hypotheses = memory == null ? new ArrayList<>() : memory.scenarioPositions(state.pos, state.board);
            if (state.opp != null) hypotheses = List.of(state.opp.clone());
            if (hypotheses.isEmpty()) return makeDecision(Play.chooseAction(state), java.util.Map.of(), 0,
                memory, true, "no_opponent_belief", startNs);
            double riskWeight = state.opp != null ? 0.60
                : 0.60 + 0.35 * (1.0 - (memory == null ? 0.0 : memory.confidence()));
            List<String> legal = state.board.legalMoves(state.pos, state.opp);
            long tieSeed = (memory == null ? 0L : memory.matchSeed) ^ (0xD1B54A32D192ED03L * state.t);
            SearchPass shallow = search(state, hypotheses, legal, softDeadline, false, riskWeight, tieSeed, memory);
            if (!shallow.complete) return makeDecision(fallback, java.util.Map.of(), 0, memory,
                true, "deadline_before_depth_1", startNs);
            Action best = mixedNearBest(shallow.scores, shallow.action, tieSeed);
            if (System.nanoTime() >= softDeadline) return makeDecision(best, shallow.scores, shallow.analysis, 1, memory,
                false, "maximin_depth_1", startNs);

            // Deepen by one complete simultaneous action pair. An interrupted iteration is discarded.
            long deepDeadline = Math.min(softDeadline, System.nanoTime() + 50_000_000L);
            SearchPass deeper = search(state, hypotheses, legal, deepDeadline, true, riskWeight, tieSeed, memory);
            SearchPass completed = deeper.complete ? deeper : shallow;
            Action selected = deeper.complete ? mixedNearBest(deeper.scores, deeper.action, tieSeed) : best;
            String reason = deeper.complete ? "maximin_depth_2" : "last_completed_depth_1";
            if (state.opp != null) {
                RootGame rootGame = rootEquilibrium(state, legal, softDeadline);
                if (rootGame != null) {
                    double[] policy = rootGame.equilibrium;
                    if (memory != null && memory.opponentMoveModelStrength() > 0.0) {
                        double[] opponentPrior = new double[rootGame.replies.size()];
                        for (int j = 0; j < opponentPrior.length; j++)
                            opponentPrior[j] = memory.replyProbability(rootGame.replies.get(j), rootGame.replies);
                        policy = blendEmpiricalBestResponse(policy, rootGame.payoff, opponentPrior,
                            memory.opponentMoveModelStrength() * 0.5);
                    }
                    selected = sampleMixed(legal, policy, tieSeed);
                    reason = "simultaneous_regret_matching_depth_" + (deeper.complete ? 2 : 1);
                }
            }
            return makeDecision(selected, completed.scores, completed.analysis, deeper.complete ? 2 : 1,
                memory, false, reason, startNs);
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
            long deadline, boolean deepen, double riskWeight, long tieSeed, MatchMemory memory) {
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
            double modeledTotal = 0.0;
            int modeledStates = 0;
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
                        modeledTotal += value; modeledStates++;
                        continue;
                    }
                    double stateExpected = 0.0;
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
                        stateExpected += value * (memory == null ? 1.0 / replies.size()
                            : memory.replyProbability(reply, replies));
                        if (value < 0) adverseResponses++;
                        ourSpaceTotal += reachable(step.state, 0);
                        opponentSpaceTotal += reachable(step.state, 1);
                        ourMobilityTotal += step.state.legalMoves(0).size();
                        opponentMobilityTotal += step.state.legalMoves(1).size();
                        territoryTotal += territory(step.state, 0);
                    }
                    modeledTotal += stateExpected;
                    modeledStates++;
                }
            }
            if (samples == 0) continue;
            int mean = (int) (modeledStates == 0 ? total / samples : modeledTotal / modeledStates);
            int robust = (int) (riskWeight * worst + (1.0 - riskWeight) * mean);
            scores.put(direction, robust);
            java.util.Map<String, Object> metrics = new java.util.LinkedHashMap<>();
            metrics.put("maximinScore", robust);
            metrics.put("worstResponseScore", worst);
            metrics.put("meanResponseScore", mean);
            metrics.put("observedOpponentMoves", memory == null ? 0 : memory.observedMoves);
            metrics.put("opponentModelStrength", memory == null ? 0.0 : memory.opponentMoveModelStrength());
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

    /** Seeded mixture among near-equal robust moves reduces deterministic exploitability without sacrificing much value. */
    static Action mixedNearBest(java.util.Map<String, Integer> scores, Action fallback, long seed) {
        if (scores.size() < 2) return fallback;
        int best = Integer.MIN_VALUE;
        for (int value : scores.values()) best = Math.max(best, value);
        int margin = Math.max(12, (int) (Math.abs((long) best) * 0.02));
        List<String> candidates = new ArrayList<>();
        double total = 0.0;
        for (var entry : scores.entrySet()) if (entry.getValue() >= best - margin) {
            candidates.add(entry.getKey());
            total += Math.exp((entry.getValue() - (double) best) / 16.0);
        }
        if (candidates.size() < 2) return fallback;
        long mixedSeed = seed ^ 0xA0761D6478BD642FL;
        mixedSeed = (mixedSeed ^ (mixedSeed >>> 30)) * 0xBF58476D1CE4E5B9L;
        mixedSeed = (mixedSeed ^ (mixedSeed >>> 27)) * 0x94D049BB133111EBL;
        mixedSeed ^= mixedSeed >>> 31;
        double draw = ((mixedSeed >>> 11) * 0x1.0p-53) * total;
        for (String candidate : candidates) {
            draw -= Math.exp((scores.get(candidate) - (double) best) / 16.0);
            if (draw < 0.0) return Action.move(candidate);
        }
        return Action.move(candidates.get(candidates.size() - 1));
    }

    /** Approximate equilibrium for the observed simultaneous root game; null means deadline or invalid matrix. */
    private static final class RootGame {
        final double[][] payoff;
        final double[] equilibrium;
        final List<String> replies;
        RootGame(double[][] payoff, double[] equilibrium, List<String> replies) {
            this.payoff = payoff; this.equilibrium = equilibrium; this.replies = replies;
        }
    }

    private static RootGame rootEquilibrium(TurnState observation, List<String> ownMoves, long deadline) {
        if (observation.opp == null || ownMoves.isEmpty()) return null;
        List<String> replies = rootReplies(observation);
        if (replies.isEmpty()) return null;
        List<Sim.State> roots = simulationStates(observation, observation.opp);
        double[][] sums = new double[ownMoves.size()][replies.size()];
        int[][] counts = new int[ownMoves.size()][replies.size()];
        for (Sim.State root : roots) {
            for (int i = 0; i < ownMoves.size(); i++) for (int j = 0; j < replies.size(); j++) {
                if (System.nanoTime() >= deadline) return null;
                Sim.Step step;
                try {
                    step = Sim.resolveTurn(root, Action.move(ownMoves.get(i)), Action.move(replies.get(j)));
                } catch (IllegalArgumentException unavailable) {
                    continue;
                }
                sums[i][j] += evaluate(step.state, 0, deadline);
                counts[i][j]++;
            }
        }
        double[][] payoff = new double[ownMoves.size()][replies.size()];
        for (int i = 0; i < ownMoves.size(); i++) for (int j = 0; j < replies.size(); j++) {
            if (counts[i][j] == 0) return null;
            payoff[i][j] = sums[i][j] / counts[i][j];
        }
        return new RootGame(payoff, solveZeroSum(payoff, 160), replies);
    }

    private static List<String> rootReplies(TurnState state) {
        return simulationStates(state, state.opp).get(0).legalMoves(1);
    }

    /** Regret matching over a small zero-sum payoff matrix; returns the time-average row policy. */
    static double[] solveZeroSum(double[][] payoff, int iterations) {
        if (payoff.length == 0 || payoff[0].length == 0 || iterations <= 0) return new double[0];
        int rows = payoff.length, cols = payoff[0].length;
        for (double[] row : payoff) if (row.length != cols) throw new IllegalArgumentException("ragged payoff matrix");
        double[] rowRegret = new double[rows], colRegret = new double[cols];
        double[] rowAverage = new double[rows], colAverage = new double[cols];
        for (int step = 0; step < iterations; step++) {
            double[] rowPolicy = regretPolicy(rowRegret), colPolicy = regretPolicy(colRegret);
            double[] rowUtility = new double[rows], colUtility = new double[cols];
            for (int i = 0; i < rows; i++) for (int j = 0; j < cols; j++) {
                rowUtility[i] += payoff[i][j] * colPolicy[j];
                colUtility[j] -= payoff[i][j] * rowPolicy[i];
            }
            double expectedRow = 0.0, expectedCol = 0.0;
            for (int i = 0; i < rows; i++) expectedRow += rowPolicy[i] * rowUtility[i];
            for (int j = 0; j < cols; j++) expectedCol += colPolicy[j] * colUtility[j];
            for (int i = 0; i < rows; i++) { rowRegret[i] += rowUtility[i] - expectedRow; rowAverage[i] += rowPolicy[i]; }
            for (int j = 0; j < cols; j++) { colRegret[j] += colUtility[j] - expectedCol; colAverage[j] += colPolicy[j]; }
        }
        normalize(rowAverage); normalize(colAverage);
        return rowAverage;
    }

    static double[] blendEmpiricalBestResponse(double[] equilibrium, double[][] payoff,
            double[] opponentPrior, double strength) {
        if (equilibrium.length != payoff.length || opponentPrior.length == 0
                || payoff.length == 0 || payoff[0].length != opponentPrior.length) return equilibrium;
        strength = Math.max(0.0, Math.min(0.25, strength));
        if (strength == 0.0) return equilibrium;
        double bestValue = -Double.MAX_VALUE;
        double[] bestResponse = new double[equilibrium.length];
        for (int i = 0; i < payoff.length; i++) {
            double expected = 0.0;
            for (int j = 0; j < opponentPrior.length; j++) expected += payoff[i][j] * opponentPrior[j];
            if (expected > bestValue + 1e-9) {
                java.util.Arrays.fill(bestResponse, 0.0); bestResponse[i] = 1.0; bestValue = expected;
            } else if (Math.abs(expected - bestValue) <= 1e-9) {
                bestResponse[i] = 1.0;
            }
        }
        normalize(bestResponse);
        double[] result = equilibrium.clone();
        for (int i = 0; i < result.length; i++) result[i] = (1.0 - strength) * result[i] + strength * bestResponse[i];
        normalize(result);
        return result;
    }

    private static double[] regretPolicy(double[] regrets) {
        double[] policy = new double[regrets.length]; double sum = 0.0;
        for (int i = 0; i < regrets.length; i++) { policy[i] = Math.max(0.0, regrets[i]); sum += policy[i]; }
        if (sum == 0.0) java.util.Arrays.fill(policy, 1.0 / policy.length);
        else for (int i = 0; i < policy.length; i++) policy[i] /= sum;
        return policy;
    }

    private static void normalize(double[] values) {
        double sum = 0.0; for (double value : values) sum += value;
        if (sum == 0.0) java.util.Arrays.fill(values, 1.0 / values.length);
        else for (int i = 0; i < values.length; i++) values[i] /= sum;
    }

    private static Action sampleMixed(List<String> moves, double[] probabilities, long seed) {
        if (moves.isEmpty() || probabilities.length != moves.size()) return null;
        long z = seed ^ 0xE7037ED1A0B428DBL;
        z = (z ^ (z >>> 32)) * 0xD6E8FEB86659FD93L;
        z ^= z >>> 32;
        double draw = (z >>> 11) * 0x1.0p-53;
        for (int i = 0; i < moves.size(); i++) {
            draw -= probabilities[i];
            if (draw < 0) return Action.move(moves.get(i));
        }
        return Action.move(moves.get(moves.size() - 1));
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
        int myFuture = futureMobility(s, ourPlayer), theirFuture = futureMobility(s, other);
        int myTwoStep = twoStepExits(s, ourPlayer), theirTwoStep = twoStepExits(s, other);
        // Strongly prefer cells with several exits on the next move; raw flood-fill
        // otherwise overvalues edge corridors that look large but end in a trap.
        int value = 8 * (mine - theirs) + 5 * (myMoves - theirMoves) + 2 * territory
            + 10 * (myFuture - theirFuture) + 10 * (myTwoStep - theirTwoStep)
            - 16 * Math.max(0, 4 - myTwoStep) + 16 * Math.max(0, 4 - theirTwoStep);
        value += BOMB_RESOURCE_VALUE * ((s.hasBomb[ourPlayer] ? 1 : 0) - (s.hasBomb[other] ? 1 : 0));
        if (s.pickupAvailable && !s.hasBomb[ourPlayer]) {
            int mineToPickup = pickupDistance(s, ourPlayer), theirsToPickup = pickupDistance(s, other);
            if (mineToPickup >= 0)
                value += (theirsToPickup < 0 ? 40 : 5 * (theirsToPickup - mineToPickup)) + 12;
        }
        if (mine <= 12 && theirs <= 12) {
            EndgameSolver.Result endgame = EndgameSolver.analyze(s, ourPlayer, 12, 1024, deadline);
            // Only completed exact searches affect play; a capped DFS remains an estimate, not a proof.
            if (endgame != null && endgame.exact) value += 20 * endgame.differential();
        }
        return value;
    }

    /** Rewards moves whose next landing cells retain several exits after the origin becomes a trail. */
    private static int futureMobility(Sim.State s, int player) {
        int r0 = s.pos[player][0], c0 = s.pos[player][1], other = 1 - player;
        int total = 0, count = 0, best = 0;
        for (String first : BoardState.DIRECTIONS) {
            int[] d1 = BoardState.delta(first); int r1 = r0 + d1[0], c1 = c0 + d1[1];
            if (!s.inBounds(r1, c1) || s.blocked(r1, c1)
                    || (r1 == s.pos[other][0] && c1 == s.pos[other][1])) continue;
            int exits = 0;
            for (String second : BoardState.DIRECTIONS) {
                int[] d2 = BoardState.delta(second); int r2 = r1 + d2[0], c2 = c1 + d2[1];
                if (!s.inBounds(r2, c2) || s.blocked(r2, c2)
                        || (r2 == r0 && c2 == c0)
                        || (r2 == s.pos[other][0] && c2 == s.pos[other][1])) continue;
                exits++;
            }
            total += exits; count++; best = Math.max(best, exits);
        }
        return count == 0 ? 0 : 2 * best + total / count;
    }

    static int futureMobilityForTest(Sim.State s, int player) { return futureMobility(s, player); }

    /** Best number of exits remaining after two own moves, with both vacated cells treated as trails. */
    private static int twoStepExits(Sim.State s, int player) {
        int r0 = s.pos[player][0], c0 = s.pos[player][1], other = 1 - player, best = 0;
        int ro = s.pos[other][0], co = s.pos[other][1];
        for (int a = 0; a < 8; a++) {
            int r1 = r0 + MOVE_DELTA[a][0], c1 = c0 + MOVE_DELTA[a][1];
            if (s.blocked(r1,c1) || (r1 == ro && c1 == co)) continue;
            for (int b = 0; b < 8; b++) {
                int r2 = r1 + MOVE_DELTA[b][0], c2 = c1 + MOVE_DELTA[b][1];
                if (s.blocked(r2,c2) || (r2 == r0 && c2 == c0) || (r2 == ro && c2 == co)) continue;
                int exits = 0;
                for (int c = 0; c < 8; c++) {
                    int r3 = r2 + MOVE_DELTA[c][0], c3 = c2 + MOVE_DELTA[c][1];
                    if (!s.blocked(r3,c3) && !(r3 == r0 && c3 == c0) && !(r3 == r1 && c3 == c1)
                            && !(r3 == ro && c3 == co)) exits++;
                }
                best = Math.max(best, exits);
            }
        }
        return best;
    }

    static int twoStepExitsForTest(Sim.State s, int player) { return twoStepExits(s, player); }

    /** Shortest currently traversable route to the center pickup; unknown cells are not involved in Sim states. */
    private static int pickupDistance(Sim.State s, int player) {
        int start = s.pos[player][0] * s.size + s.pos[player][1];
        int[] distance = new int[s.size * s.size], queue = new int[s.size * s.size];
        java.util.Arrays.fill(distance, -1); distance[start] = 0;
        int head = 0, tail = 0; queue[tail++] = start;
        int target = Sim.CENTER * s.size + Sim.CENTER;
        while (head < tail) {
            int cell = queue[head++];
            if (cell == target) return distance[cell];
            int r = cell / s.size, c = cell % s.size;
            for (String direction : BoardState.DIRECTIONS) {
                int[] d = BoardState.delta(direction); int nr = r + d[0], nc = c + d[1];
                if (!s.inBounds(nr, nc) || s.blocked(nr, nc)
                        || (nr == s.pos[otherPlayer(player)][0] && nc == s.pos[otherPlayer(player)][1])) continue;
                int next = nr * s.size + nc;
                if (distance[next] >= 0) continue;
                distance[next] = distance[cell] + 1; queue[tail++] = next;
            }
        }
        return -1;
    }

    private static int otherPlayer(int player) { return 1 - player; }

    static int evaluateForTest(Sim.State state, int player) {
        return evaluate(state, player, Long.MAX_VALUE);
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
