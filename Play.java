import static client.Action.move;

import client.Action;
import client.AgentClient;
import client.BoardState;
import client.EndInfo;
import client.StartInfo;
import client.TurnState;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** AgentWars strategy and small, dependency-free local configuration loader. */
public final class Play {
    private static final Map<String, Object> TOURNAMENT_STATE = new LinkedHashMap<>();
    private static final int[][] DELTAS = {
        {-1, 0}, {-1, 1}, {0, 1}, {1, 1}, {1, 0}, {1, -1}, {0, -1}, {-1, -1}
    };

    private Play() {}

    public static void main(String[] args) {
        if (args.length > 0 && "--self-test".equals(args[0])) {
            runSelfTests();
            return;
        }
        Map<String, String> config = loadConfig();
        String token = required(config, "TEAM_TOKEN");
        AgentLog opened;
        try {
            opened = new AgentLog();
            System.err.println("[Agent] Local diagnostics: " + opened.path());
        } catch (IOException ex) {
            opened = null;
            System.err.println("[Agent] Local diagnostics unavailable (" + ex.getClass().getSimpleName() + ")");
        }
        final AgentLog diagnostics = opened;
        AgentClient.run(
            value(config, "SERVER_URL", "ws://localhost:8080/ws/agent"),
            value(config, "MODE", "practice"),
            value(config, "TEAM_NAME", "JavaStarter"),
            token,
            integer(config, "VIEWER_PORT", 3000),
            new AgentClient.AgentHandler() {
                @Override
                public Object setupMatch(StartInfo start, Map<String, Object> tournamentState) {
                    Map<String, Object> state = new LinkedHashMap<>();
                    state.put("you", start.you);
                    state.put("matchId", start.matchId);
                    state.put("turnTimeoutMs", start.turnTimeoutMs);
                    state.put("memory", new AgentStrategy.MatchMemory(start));
                    if (diagnostics != null) diagnostics.matchStart(start.matchId, start.you, start.size, start.turnTimeoutMs);
                    return state;
                }

                @Override
                public Action onTurn(TurnState state, Object matchState, Map<String, Object> tournamentState) {
                    long startNs = System.nanoTime();
                    Action action;
                    AgentStrategy.Decision decision = null;
                    Map<?, ?> context = matchState instanceof Map<?, ?> map ? map : null;
                    if (context != null && context.get("memory") instanceof AgentStrategy.MatchMemory memory) {
                        decision = AgentStrategy.chooseDecision(state, memory);
                        action = decision.action;
                    } else {
                        action = chooseAction(state);
                    }
                    if (diagnostics != null && decision != null) {
                        String matchId = String.valueOf(context.get("matchId"));
                        diagnostics.turn(matchId, String.valueOf(context.get("you")), state, decision,
                            state.board.legalMoves(state.pos, state.opp));
                        System.err.println("[Decision] match=" + matchId + " turn=" + state.t + " pos="
                            + java.util.Arrays.toString(state.pos) + " opponent="
                            + (state.opp == null ? "hidden" : java.util.Arrays.toString(state.opp))
                            + " legal=" + state.board.legalMoves(state.pos, state.opp)
                            + " scores=" + decision.candidateScores + " analysis=" + decision.candidateAnalysis
                            + " depth=" + decision.completedDepth
                            + " elapsedMs=" + String.format(java.util.Locale.ROOT, "%.3f", decision.elapsedMs)
                            + " fallback=" + decision.fallback + " reason=" + decision.reason
                            + " selected=" + action);
                    } else if (diagnostics != null) {
                        diagnostics.turn("unknown", "unknown", state, action, System.nanoTime() - startNs,
                            state.board.legalMoves(state.pos, state.opp));
                    }
                    return action;
                }

                @Override
                public void onMatchEnd(EndInfo end, Object matchState, Map<String, Object> tournamentState) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> ms = (Map<String, Object>) matchState;
                    String you = ms == null ? null : (String) ms.get("you");
                    int played = number(tournamentState.get("played")) + 1;
                    int wins = number(tournamentState.get("wins")) + (end.didWin(you) ? 1 : 0);
                    int draws = number(tournamentState.get("draws")) + (end.isDraw() ? 1 : 0);
                    int losses = number(tournamentState.get("losses"))
                        + (!end.isDraw() && !end.didWin(you) ? 1 : 0);
                    tournamentState.put("played", played);
                    tournamentState.put("wins", wins);
                    tournamentState.put("draws", draws);
                    tournamentState.put("losses", losses);
                    if (diagnostics != null) diagnostics.matchEnd(
                        ms == null ? "unknown" : String.valueOf(ms.get("matchId")), you, end.winner, end.reason, end.t);
                    System.out.println("[Stats] played=" + played + " W=" + wins + " D=" + draws + " L=" + losses);
                }
            }
        );
    }

    /** Return a legal action selected from the starter's official legal move list. */
    static Action chooseAction(TurnState state) {
        List<String> legal = state.board.legalMoves(state.pos, state.opp);
        if (legal.isEmpty()) {
            // The official game ends the match before requesting a move in this state.
            throw new IllegalStateException("No legal move exists; the server should have ended the match");
        }
        Action fallback = move(legal.get(0));
        try {
            int bestScore = Integer.MIN_VALUE;
            Action best = fallback;
            for (String direction : legal) {
                int[] destination = BoardState.simulateMove(state.pos, direction);
                int score = scoreMove(state, destination);
                if (score > bestScore) {
                    bestScore = score;
                    best = move(direction);
                }
            }
            return best;
        } catch (RuntimeException ex) {
            System.err.println("[Agent] Strategy error; using legal fallback (" + ex.getClass().getSimpleName() + ")");
            return fallback;
        }
    }

    private static int scoreMove(TurnState state, int[] destination) {
        BoardState board = state.board;
        int size = board.size;
        boolean[][] blocked = new boolean[size][size];
        boolean[][] knownFree = new boolean[size][size];
        for (int r = 0; r < size; r++) {
            for (int c = 0; c < size; c++) {
                blocked[r][c] = board.isBlocked(r, c);
                knownFree[r][c] = board.isSeen(r, c) && !blocked[r][c];
            }
        }
        // A successful move leaves a trail on the square just vacated.
        blocked[state.pos[0]][state.pos[1]] = true;
        knownFree[state.pos[0]][state.pos[1]] = false;
        if (state.opp != null && inside(size, state.opp[0], state.opp[1])) {
            blocked[state.opp[0]][state.opp[1]] = true;
            knownFree[state.opp[0]][state.opp[1]] = false;
        }

        int knownReach = floodCount(size, destination[0], destination[1], blocked, knownFree, true);
        int optimisticReach = floodCount(size, destination[0], destination[1], blocked, knownFree, false);
        int exits = neighborCount(size, destination[0], destination[1], blocked, knownFree, true);
        int optimisticExits = neighborCount(size, destination[0], destination[1], blocked, knownFree, false);
        int territory = state.opp == null
            ? 0
            : voronoiDifference(size, destination, state.opp, blocked, knownFree);

        // Known space drives safety. Unknown cells provide a smaller strategic bonus,
        // while an unseen destination/exit receives an explicit uncertainty cost.
        boolean destinationKnown = board.isSeen(destination[0], destination[1]);
        int unknownPenalty = (optimisticReach - knownReach) / 3;
        if (!destinationKnown) unknownPenalty += 2;
        return 12 * knownReach + 3 * exits + 2 * territory
            + optimisticReach + optimisticExits - 3 * unknownPenalty;
    }

    private static int floodCount(int size, int sr, int sc, boolean[][] blocked,
            boolean[][] knownFree, boolean knownOnly) {
        if (blocked[sr][sc] || (knownOnly && !knownFree[sr][sc])) return 0;
        boolean[][] visited = new boolean[size][size];
        int[] queue = new int[size * size];
        int head = 0, tail = 0;
        queue[tail++] = sr * size + sc;
        visited[sr][sc] = true;
        while (head < tail) {
            int cell = queue[head++];
            int r = cell / size, c = cell % size;
            for (int[] d : DELTAS) {
                int nr = r + d[0], nc = c + d[1];
                if (!inside(size, nr, nc) || visited[nr][nc] || blocked[nr][nc]
                        || (knownOnly && !knownFree[nr][nc])) continue;
                visited[nr][nc] = true;
                queue[tail++] = nr * size + nc;
            }
        }
        return tail;
    }

    private static int neighborCount(int size, int r, int c, boolean[][] blocked,
            boolean[][] knownFree, boolean knownOnly) {
        int count = 0;
        for (int[] d : DELTAS) {
            int nr = r + d[0], nc = c + d[1];
            if (inside(size, nr, nc) && !blocked[nr][nc] && (!knownOnly || knownFree[nr][nc])) count++;
        }
        return count;
    }

    /** Simultaneous BFS: equal-distance cells are neutral. Unknown cells are excluded. */
    private static int voronoiDifference(int size, int[] mine, int[] opponent,
            boolean[][] blocked, boolean[][] knownFree) {
        int[][] distance = new int[2][size * size];
        java.util.Arrays.fill(distance[0], -1);
        java.util.Arrays.fill(distance[1], -1);
        bfsDistances(size, mine, blocked, knownFree, distance[0]);
        bfsDistances(size, opponent, blocked, knownFree, distance[1]);
        int score = 0;
        for (int r = 0; r < size; r++) for (int c = 0; c < size; c++) {
            if (!knownFree[r][c]) continue;
            int a = distance[0][r * size + c], b = distance[1][r * size + c];
            if (a >= 0 && (b < 0 || a < b)) score++;
            else if (b >= 0 && (a < 0 || b < a)) score--;
        }
        return score;
    }

    private static void bfsDistances(int size, int[] source, boolean[][] blocked,
            boolean[][] knownFree, int[] distances) {
        if (!inside(size, source[0], source[1]) || blocked[source[0]][source[1]]
                || !knownFree[source[0]][source[1]]) return;
        int[] queue = new int[size * size];
        int head = 0, tail = 0;
        int start = source[0] * size + source[1];
        distances[start] = 0;
        queue[tail++] = start;
        while (head < tail) {
            int cell = queue[head++], r = cell / size, c = cell % size;
            for (int[] d : DELTAS) {
                int nr = r + d[0], nc = c + d[1];
                if (!inside(size, nr, nc) || blocked[nr][nc] || !knownFree[nr][nc]) continue;
                int next = nr * size + nc;
                if (distances[next] >= 0) continue;
                distances[next] = distances[cell] + 1;
                queue[tail++] = next;
            }
        }
    }

    private static boolean inside(int size, int r, int c) {
        return r >= 0 && r < size && c >= 0 && c < size;
    }

    private static Map<String, String> loadConfig() {
        Map<String, String> values = new LinkedHashMap<>();
        Path envFile = Path.of(".env");
        if (Files.isRegularFile(envFile)) {
            try {
                for (String line : Files.readAllLines(envFile, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("export ")) trimmed = trimmed.substring(7).trim();
                    int equals = trimmed.indexOf('=');
                    if (equals <= 0 || trimmed.startsWith("#")) continue;
                    String key = trimmed.substring(0, equals).trim();
                    if (!key.matches("[A-Za-z_][A-Za-z0-9_]*")) continue;
                    String value = trimmed.substring(equals + 1).trim();
                    if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                            || (value.startsWith("'") && value.endsWith("'")))) {
                        value = value.substring(1, value.length() - 1);
                    }
                    values.put(key, value);
                }
            } catch (IOException ex) {
                throw new IllegalStateException("Unable to read .env configuration file", ex);
            }
        }
        // Explicit process environment overrides the file, without changing or rewriting it.
        for (String key : List.of("TEAM_TOKEN", "SERVER_URL", "TEAM_NAME", "VIEWER_PORT", "MODE")) {
            String env = System.getenv(key);
            if (env != null && !env.isBlank()) values.put(key, env);
        }
        return values;
    }

    private static String required(Map<String, String> config, String name) {
        String value = config.get(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required (check .env or process environment)");
        return value;
    }

    private static String value(Map<String, String> config, String name, String defaultValue) {
        String value = config.get(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }

    private static int integer(Map<String, String> config, String name, int defaultValue) {
        String value = config.get(name);
        if (value == null || value.isBlank()) return defaultValue;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " must be an integer", ex);
        }
    }

    private static int number(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    /** Small deterministic regression checks that require no server or extra dependencies. */
    private static void runSelfTests() {
        String[] directions = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int[][] expected = {{-1, 0}, {-1, 1}, {0, 1}, {1, 1}, {1, 0}, {1, -1}, {0, -1}, {-1, -1}};
        for (int i = 0; i < directions.length; i++) {
            int[] actual = BoardState.delta(directions[i]);
            check(actual[0] == expected[i][0] && actual[1] == expected[i][1], "direction " + directions[i]);
        }

        boolean[][] clear = new boolean[5][5];
        boolean[][] known = new boolean[5][5];
        for (int r = 0; r < 5; r++) java.util.Arrays.fill(known[r], true);
        check(floodCount(5, 2, 2, clear, known, true) == 25, "open-board flood fill");
        clear[2][2] = true;
        check(floodCount(5, 2, 2, clear, known, true) == 0, "blocked flood-fill source");

        boolean[][] emptyBlocked = new boolean[3][3];
        boolean[][] allKnown = new boolean[3][3];
        for (int r = 0; r < 3; r++) java.util.Arrays.fill(allKnown[r], true);
        check(voronoiDifference(3, new int[] {1, 0}, new int[] {1, 2}, emptyBlocked, allKnown) == 0,
            "symmetric Voronoi tie handling");

        StartInfo cornerStart = new StartInfo("test", "resume", "A", 9,
            new int[] {0, 0}, new int[] {8, 8}, List.of(), 1500, 3);
        BoardState cornerBoard = new BoardState(cornerStart);
        cornerBoard.syncTurn(cornerStart.pos, cornerStart.oppStart, List.of(), null);
        List<String> cornerMoves = cornerBoard.legalMoves(cornerStart.pos, cornerStart.oppStart);
        check(cornerMoves.equals(List.of("E", "SE", "S")), "corner bounds and official move order");
        TurnState cornerTurn = new TurnState(1, cornerStart.pos, cornerStart.oppStart,
            List.of(), false, false, null, 0, 0, cornerBoard.copy());
        Action selected = chooseAction(cornerTurn);
        check(cornerMoves.contains(selected.direction), "selected action legality");
        System.out.println("Self-tests passed: 8 directions, board edges, flood fill, Voronoi ties, legal action");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError("Self-test failed: " + label);
    }
}
