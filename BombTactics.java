import client.Action;
import client.BoardState;
import client.TurnState;

/** Highly selective offensive bomb gate: only considers a forced blast with checked escape routes. */
public final class BombTactics {
    private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final int NODE_CAP = 12_000;

    private BombTactics() {}

    /** Null means no bomb action has enough evidence to override an ordinary move. */
    public static Action forcedKill(TurnState state, long deadlineNs) {
        if (!state.hasBomb || state.placed != null || state.opp == null || state.pos == null) return null;
        if (state.board.legalMoves(state.pos, state.opp).isEmpty()) return null;
        for (int countdown = 2; countdown <= 5; countdown++) {
            SearchBudget ownerBudget = new SearchBudget(deadlineNs);
            SearchBudget opponentBudget = new SearchBudget(deadlineNs);
            boolean[][] ownerBlocked = blockedMap(state, true);
            ownerBlocked[state.opp[0]][state.opp[1]] = true;
            PathResult ownerEscape = escapePaths(state.pos[0], state.pos[1], countdown,
                state.pos[0], state.pos[1], ownerBlocked, ownerBudget, true);
            if (!ownerEscape.complete || ownerEscape.firstMoves < 2) continue;

            // For opponent escape, unseen terrain is treated as open. A plan is rejected
            // unless no path exists even under this optimistic view of the board.
            boolean[][] opponentBlocked = blockedMap(state, false);
            opponentBlocked[state.pos[0]][state.pos[1]] = true;
            PathResult opponentEscape = escapePaths(state.opp[0], state.opp[1], countdown + 1,
                state.pos[0], state.pos[1], opponentBlocked, opponentBudget, false);
            if (opponentEscape.complete && opponentEscape.firstMoves == 0) return Action.placeBomb(countdown);
        }
        return null;
    }

    private static boolean[][] blockedMap(TurnState state, boolean requireKnownFree) {
        boolean[][] blocked = new boolean[9][9];
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) {
            blocked[r][c] = state.board.isBlocked(r, c)
                || (requireKnownFree && !state.board.isSeen(r, c));
        }
        return blocked;
    }

    private static final class SearchBudget {
        int nodes;
        boolean complete = true;
        final long deadline;
        SearchBudget(long deadline) { this.deadline = deadline; }
        boolean visit() {
            if (++nodes > NODE_CAP || ((nodes & 127) == 0 && System.nanoTime() >= deadline)) {
                complete = false;
                return false;
            }
            return true;
        }
    }

    private static final class PathResult {
        int firstMoves;
        final boolean complete;
        PathResult(int firstMoves, boolean complete) { this.firstMoves = firstMoves; this.complete = complete; }
    }

    /** Counts distinct first steps that can reach safety; enemy mode stops on its first escape. */
    private static PathResult escapePaths(int sr, int sc, int moves, int br, int bc,
            boolean[][] blocked, SearchBudget budget, boolean countTwo) {
        boolean[] firstSteps = new boolean[81];
        boolean[] found = {false};
        boolean original = blocked[sr][sc];
        blocked[sr][sc] = true; // The square is vacated (or is the newly placed bomb).
        walk(sr, sc, moves, -1, br, bc, blocked, budget, firstSteps, found, countTwo);
        blocked[sr][sc] = original;
        int count = 0;
        for (boolean first : firstSteps) if (first) count++;
        return new PathResult(count, budget.complete);
    }

    private static void walk(int r, int c, int remaining, int first, int br, int bc,
            boolean[][] blocked, SearchBudget budget, boolean[] firstSteps, boolean[] found, boolean countTwo) {
        if (found[0] || !budget.visit()) return;
        if (remaining == 0) {
            if (Math.abs(r - br) > 1 || Math.abs(c - bc) > 1) {
                if (countTwo) {
                    firstSteps[first] = true;
                    int count = 0;
                    for (boolean step : firstSteps) if (step && ++count >= 2) { found[0] = true; break; }
                } else {
                    found[0] = true;
                    firstSteps[first] = true;
                }
            }
            return;
        }
        boolean old = blocked[r][c];
        blocked[r][c] = true; // leaving a cell creates a persistent trail.
        for (int direction = 0; direction < DIRS.length && !found[0] && budget.complete; direction++) {
            int[] d = BoardState.delta(DIRS[direction]);
            int nr = r + d[0], nc = c + d[1];
            if (nr < 0 || nr >= 9 || nc < 0 || nc >= 9 || blocked[nr][nc]) continue;
            int firstMove = first < 0 ? nr * 9 + nc : first;
            walk(nr, nc, remaining - 1, firstMove, br, bc, blocked, budget, firstSteps, found, countTwo);
        }
        blocked[r][c] = old;
    }
}
