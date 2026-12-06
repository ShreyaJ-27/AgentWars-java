package client;

import java.util.ArrayList;
import java.util.List;

/**
 * Maintains the 9x9 fog-of-war board memory and provides move legality helpers.
 */
public final class BoardState {

    public static final List<String> DIRECTIONS = List.of(
        "N", "NE", "E", "SE", "S", "SW", "W", "NW"
    );

    public final int size;
    private final boolean[][] obstacles;
    private final boolean[][] trails;
    private final boolean[][] seen;
    private final boolean[][] visible;
    private int[] myPos;
    private int[] lastKnownOpp;
    private TurnState.PlacedBomb placed;

    public BoardState(StartInfo start) {
        this.size = start.size;
        this.obstacles = new boolean[size][size];
        this.trails = new boolean[size][size];
        this.seen = new boolean[size][size];
        this.visible = new boolean[size][size];
        this.myPos = start.pos != null ? start.pos.clone() : null;
        this.lastKnownOpp = start.oppStart != null ? start.oppStart.clone() : null;

        for (int[] obs : start.obstacles) {
            if (inBounds(obs[0], obs[1])) {
                this.obstacles[obs[0]][obs[1]] = true;
            }
        }
    }

    private BoardState(
        int size,
        boolean[][] obstacles,
        boolean[][] trails,
        boolean[][] seen,
        boolean[][] visible,
        int[] myPos,
        int[] lastKnownOpp,
        TurnState.PlacedBomb placed
    ) {
        this.size = size;
        this.obstacles = copyGrid(obstacles);
        this.trails = copyGrid(trails);
        this.seen = copyGrid(seen);
        this.visible = copyGrid(visible);
        this.myPos = myPos != null ? myPos.clone() : null;
        this.lastKnownOpp = lastKnownOpp != null ? lastKnownOpp.clone() : null;
        this.placed = placed;
    }

    public BoardState copy() {
        return new BoardState(size, obstacles, trails, seen, visible, myPos, lastKnownOpp, placed);
    }

    /**
     * Syncs the 5x5 fog-of-war window around {@code pos} with the server's visible trails,
     * clearing any remembered trails inside the window that are no longer present (e.g. cleared by a bomb).
     */
    public void syncTurn(int[] pos, int[] opp, List<int[]> visibleTrails, TurnState.PlacedBomb placed) {
        this.myPos = pos != null ? pos.clone() : null;
        if (opp != null) {
            this.lastKnownOpp = opp.clone();
        }
        this.placed = placed;

        for (int r = 0; r < size; r++) {
            for (int c = 0; c < size; c++) {
                visible[r][c] = false;
            }
        }

        if (pos != null) {
            int rMin = Math.max(0, pos[0] - 2);
            int rMax = Math.min(size - 1, pos[0] + 2);
            int cMin = Math.max(0, pos[1] - 2);
            int cMax = Math.min(size - 1, pos[1] + 2);
            for (int r = rMin; r <= rMax; r++) {
                for (int c = cMin; c <= cMax; c++) {
                    visible[r][c] = true;
                    seen[r][c] = true;
                    trails[r][c] = false;
                }
            }
        }

        if (visibleTrails != null) {
            for (int[] t : visibleTrails) {
                if (inBounds(t[0], t[1])) {
                    trails[t[0]][t[1]] = true;
                    seen[t[0]][t[1]] = true;
                }
            }
        }
    }

    public boolean inBounds(int r, int c) {
        return r >= 0 && r < size && c >= 0 && c < size;
    }

    public boolean isObstacle(int r, int c) {
        return inBounds(r, c) && obstacles[r][c];
    }

    public boolean isTrail(int r, int c) {
        return inBounds(r, c) && trails[r][c];
    }

    public boolean isVisible(int r, int c) {
        return inBounds(r, c) && visible[r][c];
    }

    public boolean isSeen(int r, int c) {
        return inBounds(r, c) && seen[r][c];
    }

    public boolean isPlacedBomb(int r, int c) {
        return placed != null && placed.pos != null && placed.pos[0] == r && placed.pos[1] == c;
    }

    public boolean isBlocked(int r, int c) {
        return !inBounds(r, c) || obstacles[r][c] || trails[r][c] || isPlacedBomb(r, c);
    }

    public int[] getMyPos() {
        return myPos != null ? myPos.clone() : null;
    }

    public int[] getLastKnownOpp() {
        return lastKnownOpp != null ? lastKnownOpp.clone() : null;
    }

    public List<int[]> getAllKnownTrails() {
        List<int[]> list = new ArrayList<>();
        for (int r = 0; r < size; r++) {
            for (int c = 0; c < size; c++) {
                if (trails[r][c]) {
                    list.add(new int[] { r, c });
                }
            }
        }
        return list;
    }

    public List<int[]> getAllObstacles() {
        List<int[]> list = new ArrayList<>();
        for (int r = 0; r < size; r++) {
            for (int c = 0; c < size; c++) {
                if (obstacles[r][c]) {
                    list.add(new int[] { r, c });
                }
            }
        }
        return list;
    }

    public static int[] delta(String dir) {
        if (dir == null) {
            throw new IllegalArgumentException("Direction cannot be null");
        }
        return switch (dir) {
            case "N" -> new int[] { -1, 0 };
            case "NE" -> new int[] { -1, 1 };
            case "E" -> new int[] { 0, 1 };
            case "SE" -> new int[] { 1, 1 };
            case "S" -> new int[] { 1, 0 };
            case "SW" -> new int[] { 1, -1 };
            case "W" -> new int[] { 0, -1 };
            case "NW" -> new int[] { -1, -1 };
            default -> throw new IllegalArgumentException("Unknown direction: " + dir);
        };
    }

    public static int[] simulateMove(int[] pos, String dir) {
        int[] d = delta(dir);
        return new int[] { pos[0] + d[0], pos[1] + d[1] };
    }

    public boolean isLegalMove(int[] pos, String dir, int[] opp) {
        int[] next = simulateMove(pos, dir);
        if (isBlocked(next[0], next[1])) {
            return false;
        }
        if (opp != null && next[0] == opp[0] && next[1] == opp[1]) {
            return false;
        }
        return true;
    }

    public List<String> legalMoves(int[] pos, int[] opp) {
        List<String> moves = new ArrayList<>();
        for (String dir : DIRECTIONS) {
            if (isLegalMove(pos, dir, opp)) {
                moves.add(dir);
            }
        }
        return moves;
    }

    private static boolean[][] copyGrid(boolean[][] src) {
        boolean[][] dst = new boolean[src.length][];
        for (int i = 0; i < src.length; i++) {
            dst[i] = src[i].clone();
        }
        return dst;
    }
}
