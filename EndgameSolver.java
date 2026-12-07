import java.util.Arrays;

/** Node-capped exact longest-simple-path analysis for small, separated regions. */
public final class EndgameSolver {
    public static final class Result {
        public final int ourMoves;
        public final int opponentMoves;
        public final boolean exact;
        public final long nodes;
        Result(int ourMoves, int opponentMoves, boolean exact, long nodes) {
            this.ourMoves = ourMoves; this.opponentMoves = opponentMoves; this.exact = exact; this.nodes = nodes;
        }
        public int differential() { return ourMoves - opponentMoves; }
    }

    private EndgameSolver() {}

    /** Returns null when regions overlap, are too large, or an exact result was not completed. */
    public static Result analyze(Sim.State state, int ourPlayer, int maxCells, long nodeCap, long deadlineNs) {
        int other = 1 - ourPlayer;
        Region a = region(state, ourPlayer), b = region(state, other);
        if (a.size == 0 || b.size == 0 || a.size > maxCells || b.size > maxCells || overlap(a, b)) return null;
        Budget budget = new Budget(nodeCap, deadlineNs);
        PathResult pa = longest(a, budget), pb = longest(b, budget);
        if (!pa.exact || !pb.exact) return new Result(pa.moves, pb.moves, false, budget.nodes);
        return new Result(pa.moves, pb.moves, true, budget.nodes);
    }

    private static final class Region {
        final int[] cells;
        final int size;
        final int start;
        final int[] neighborMasks;
        Region(int[] cells, int size, int start, int[] neighborMasks) {
            this.cells = cells; this.size = size; this.start = start; this.neighborMasks = neighborMasks;
        }
    }

    private static Region region(Sim.State s, int player) {
        int n = s.size * s.size;
        boolean[] seen = new boolean[n];
        int[] queue = new int[n], cells = new int[n];
        int startCell = s.pos[player][0] * s.size + s.pos[player][1];
        int head = 0, tail = 0;
        seen[startCell] = true; queue[tail++] = startCell;
        while (head < tail) {
            int cell = queue[head++], r = cell / s.size, c = cell % s.size;
            cells[head - 1] = cell;
            for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
                if (dr == 0 && dc == 0) continue;
                int nr = r + dr, nc = c + dc;
                if (!s.inBounds(nr, nc) || s.blocked(nr, nc)
                        || (nr == s.pos[1 - player][0] && nc == s.pos[1 - player][1])) continue;
                int next = nr * s.size + nc;
                if (!seen[next]) { seen[next] = true; queue[tail++] = next; }
            }
        }
        int[] compact = Arrays.copyOf(cells, tail);
        int[] masks = new int[tail];
        for (int i = 0; i < tail; i++) {
            int cell = compact[i], r = cell / s.size, c = cell % s.size;
            for (int j = 0; j < tail; j++) if (i != j) {
                int other = compact[j], rr = other / s.size, cc = other % s.size;
                if (Math.abs(r - rr) <= 1 && Math.abs(c - cc) <= 1) masks[i] |= 1 << j;
            }
        }
        return new Region(compact, tail, indexOf(compact, startCell), masks);
    }

    private static boolean overlap(Region a, Region b) {
        for (int ac : a.cells) for (int bc : b.cells) if (ac == bc) return true;
        return false;
    }

    private static int indexOf(int[] values, int target) {
        for (int i = 0; i < values.length; i++) if (values[i] == target) return i;
        return -1;
    }

    private static final class Budget {
        final long cap, deadline;
        long nodes;
        boolean aborted;
        Budget(long cap, long deadline) { this.cap = Math.max(1, cap); this.deadline = deadline; }
        boolean visit() {
            if (nodes >= cap || ((nodes & 127L) == 0L && System.nanoTime() >= deadline)) { aborted = true; return false; }
            nodes++; return true;
        }
    }

    private static final class PathResult {
        final int moves;
        final boolean exact;
        PathResult(int moves, boolean exact) { this.moves = moves; this.exact = exact; }
    }

    private static PathResult longest(Region region, Budget budget) {
        if (region.size == 0 || region.size > 20 || region.start < 0) return new PathResult(0, false);
        Dfs dfs = new Dfs(region, budget);
        int bestVertices = dfs.visit(region.start, 1L << region.start, 1);
        return new PathResult(Math.max(0, bestVertices - 1), !budget.aborted);
    }

    private static final class Dfs {
        final Region region;
        final Budget budget;
        final java.util.HashSet<Long> transpositions = new java.util.HashSet<>();
        int best;
        Dfs(Region region, Budget budget) { this.region = region; this.budget = budget; }

        int visit(int at, long visited, int depth) {
            if (!budget.visit()) return best;
            long key = (visited << 5) | at;
            if (!transpositions.add(key)) return best;
            if (depth > best) best = depth;
            // If the current endpoint cannot reach enough unvisited vertices to beat best,
            // stop exploring this branch. This is an admissible upper bound, not an estimate.
            int reachableRemaining = reachableUnvisited(at, (int) visited);
            if (depth + reachableRemaining <= best) return best;
            int candidates = region.neighborMasks[at] & (int) ~visited;
            int[] ordered = new int[region.size]; int count = 0;
            while (candidates != 0) {
                int bit = Integer.numberOfTrailingZeros(candidates);
                candidates &= candidates - 1;
                ordered[count++] = bit;
            }
            // Warnsdorff ordering visits the most constrained next square first.
            for (int i = 0; i < count; i++) for (int j = i + 1; j < count; j++) {
                int di = Integer.bitCount(region.neighborMasks[ordered[i]] & (int) ~visited);
                int dj = Integer.bitCount(region.neighborMasks[ordered[j]] & (int) ~visited);
                if (dj < di) { int t = ordered[i]; ordered[i] = ordered[j]; ordered[j] = t; }
            }
            for (int i = 0; i < count && !budget.aborted; i++) {
                int next = ordered[i];
                visit(next, visited | (1L << next), depth + 1);
            }
            return best;
        }

        private int reachableUnvisited(int at, int visited) {
            int unvisited = ((1 << region.size) - 1) & ~visited;
            int frontier = region.neighborMasks[at] & unvisited;
            int reached = 0;
            while (frontier != 0) {
                int bit = Integer.numberOfTrailingZeros(frontier);
                int node = 1 << bit;
                frontier &= ~node;
                if ((reached & node) != 0) continue;
                reached |= node;
                frontier |= region.neighborMasks[bit] & unvisited & ~reached;
            }
            return Integer.bitCount(reached);
        }
    }
}
