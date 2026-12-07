import client.Action;
import client.BoardState;
import java.util.ArrayList;
import java.util.List;

/** Deterministic, full-information rules simulator. Agents must receive fogged observations separately. */
public final class Sim {
    public static final int BOARD_SIZE = 9;
    public static final int CENTER = 4;
    public static final int ONGOING = -2;
    public static final int DRAW = -1;
    private static final String[] DIRECTIONS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private Sim() {}

    public static final class Bomb {
        public final int owner;
        public final int row;
        public final int col;
        public final int placeTurn;
        public final int countdown;

        Bomb(int owner, int row, int col, int placeTurn, int countdown) {
            this.owner = owner;
            this.row = row;
            this.col = col;
            this.placeTurn = placeTurn;
            this.countdown = countdown;
        }

        public int explodeTurn() { return placeTurn + countdown; }
    }

    public static final class State {
        public final int size;
        public int turn;
        public final int[][] pos = new int[2][2];
        public final boolean[][] obstacles;
        public final boolean[][] trails;
        public final boolean[] alive = {true, true};
        public final boolean[] hasBomb = {false, false};
        public int pickupTurn;
        public boolean pickupAppeared;
        public boolean pickupAvailable;
        public boolean pickupDestroyed;
        public boolean pickupMissed;
        public Bomb bomb;
        public int winner = ONGOING;

        public State(int turn, int[] a, int[] b, boolean[][] obstacles, int pickupTurn) {
            this.size = obstacles.length;
            this.turn = turn;
            this.obstacles = copyGrid(obstacles);
            this.trails = new boolean[size][size];
            System.arraycopy(a, 0, pos[0], 0, 2);
            System.arraycopy(b, 0, pos[1], 0, 2);
            this.pickupTurn = pickupTurn;
        }

        private State(State src) {
            size = src.size;
            turn = src.turn;
            obstacles = copyGrid(src.obstacles);
            trails = copyGrid(src.trails);
            for (int p = 0; p < 2; p++) {
                pos[p] = src.pos[p].clone();
                alive[p] = src.alive[p];
                hasBomb[p] = src.hasBomb[p];
            }
            pickupTurn = src.pickupTurn;
            pickupAppeared = src.pickupAppeared;
            pickupAvailable = src.pickupAvailable;
            pickupDestroyed = src.pickupDestroyed;
            pickupMissed = src.pickupMissed;
            bomb = src.bomb == null ? null : new Bomb(src.bomb.owner, src.bomb.row, src.bomb.col,
                src.bomb.placeTurn, src.bomb.countdown);
            winner = src.winner;
        }

        public State copy() { return new State(this); }

        public boolean inBounds(int r, int c) { return r >= 0 && r < size && c >= 0 && c < size; }

        public boolean blocked(int r, int c) {
            return !inBounds(r, c) || obstacles[r][c] || trails[r][c]
                || (bomb != null && bomb.row == r && bomb.col == c);
        }

        public List<String> legalMoves(int player) {
            if (player < 0 || player > 1 || !alive[player]) return List.of();
            List<String> result = new ArrayList<>(8);
            for (String direction : DIRECTIONS) {
                int[] delta = BoardState.delta(direction);
                int r = pos[player][0] + delta[0], c = pos[player][1] + delta[1];
                if (blocked(r, c)) continue;
                int other = 1 - player;
                if (alive[other] && pos[other][0] == r && pos[other][1] == c) continue;
                result.add(direction);
            }
            return result;
        }

        /** A player sees global obstacles and bombs, but trails and the opponent only in this 5x5 window. */
        public boolean visible(int player, int r, int c) {
            return inBounds(r, c) && Math.abs(r - pos[player][0]) <= 2 && Math.abs(c - pos[player][1]) <= 2;
        }
    }

    public static final class Step {
        public final State state;
        public final int winner;
        public final String event;
        Step(State state, String event) { this.state = state; this.winner = state.winner; this.event = event; }
    }

    /** Resolves both chosen actions from one pre-turn state, following the published event order. */
    public static Step resolveTurn(State source, Action actionA, Action actionB) {
        if (source.winner != ONGOING) return new Step(source.copy(), "already-terminal");
        State s = prepareTurn(source);
        if (s.winner != ONGOING) return new Step(s, "no-normal-moves");
        List<String> aMoves = s.legalMoves(0), bMoves = s.legalMoves(1);
        Action[] actions = {actionA, actionB};
        int[][] dest = {s.pos[0].clone(), s.pos[1].clone()};
        boolean[] moving = new boolean[2];
        boolean[] placing = new boolean[2];
        for (int p = 0; p < 2; p++) {
            Action action = actions[p];
            if (action == null) throw new IllegalArgumentException("Missing action for player " + p);
            if ("MOVE".equals(action.type)) {
                if (!aLegal(s.legalMoves(p), action.direction)) throw new IllegalArgumentException("Illegal move for player " + p);
                int[] d = BoardState.delta(action.direction);
                dest[p][0] += d[0]; dest[p][1] += d[1]; moving[p] = true;
            } else if ("BOMB".equals(action.type)) {
                if (!s.hasBomb[p] || s.bomb != null || action.countdown < 2 || action.countdown > 5)
                    throw new IllegalArgumentException("Illegal bomb action for player " + p);
                placing[p] = true;
            } else {
                throw new IllegalArgumentException("Unsupported action type for player " + p);
            }
        }

        boolean collision = moving[0] && moving[1]
            && dest[0][0] == dest[1][0] && dest[0][1] == dest[1][1];
        if (collision) {
            s.trails[dest[0][0]][dest[0][1]] = true;
            if (s.pickupAvailable && dest[0][0] == CENTER && dest[0][1] == CENTER) {
                s.pickupAvailable = false;
                s.pickupDestroyed = true;
            }
        } else {
            for (int p = 0; p < 2; p++) if (moving[p]) {
                s.trails[s.pos[p][0]][s.pos[p][1]] = true;
                s.pos[p][0] = dest[p][0]; s.pos[p][1] = dest[p][1];
            }
            if (s.pickupAvailable) {
                for (int p = 0; p < 2; p++) if (s.pos[p][0] == CENTER && s.pos[p][1] == CENTER) {
                    s.pickupAvailable = false;
                    s.hasBomb[p] = true;
                }
            }
        }

        Bomb previousBomb = s.bomb;
        for (int p = 0; p < 2; p++) if (placing[p]) {
            s.hasBomb[p] = false;
            s.bomb = new Bomb(p, s.pos[p][0], s.pos[p][1], s.turn, actions[p].countdown);
        }

        String event = collision ? "collision" : "movement";
        if (previousBomb != null && previousBomb.placeTurn < s.turn && previousBomb.explodeTurn() <= s.turn) {
            for (int r = Math.max(0, previousBomb.row - 1); r <= Math.min(s.size - 1, previousBomb.row + 1); r++) {
                for (int c = Math.max(0, previousBomb.col - 1); c <= Math.min(s.size - 1, previousBomb.col + 1); c++) {
                    s.trails[r][c] = false;
                }
            }
            for (int p = 0; p < 2; p++) {
                if (Math.abs(s.pos[p][0] - previousBomb.row) <= 1
                        && Math.abs(s.pos[p][1] - previousBomb.col) <= 1) s.alive[p] = false;
            }
            s.bomb = null;
            if (!s.alive[0] && !s.alive[1]) s.winner = DRAW;
            else if (!s.alive[0]) s.winner = 1;
            else if (!s.alive[1]) s.winner = 0;
            event = "blast";
        }
        if (s.winner == ONGOING) s.turn++;
        return new Step(s, event);
    }

    /** Applies start-of-turn pickup timing and terminal no-move checks before agents observe the turn. */
    public static State prepareTurn(State source) {
        State s = source.copy();
        if (s.winner != ONGOING) return s;
        beginTurn(s);
        boolean aStuck = s.legalMoves(0).isEmpty(), bStuck = s.legalMoves(1).isEmpty();
        if (aStuck || bStuck) s.winner = aStuck && bStuck ? DRAW : (aStuck ? 1 : 0);
        return s;
    }

    private static void beginTurn(State s) {
        if (s.pickupAppeared || s.pickupDestroyed || s.pickupMissed || s.turn < s.pickupTurn) return;
        if (s.turn > 12) { s.pickupMissed = true; return; }
        boolean centerOccupied = (s.alive[0] && s.pos[0][0] == CENTER && s.pos[0][1] == CENTER)
            || (s.alive[1] && s.pos[1][0] == CENTER && s.pos[1][1] == CENTER);
        if (!centerOccupied) {
            s.trails[CENTER][CENTER] = false;
            s.pickupAppeared = true;
            s.pickupAvailable = true;
        } else if (s.turn == 12) {
            s.pickupMissed = true;
        }
    }

    private static boolean aLegal(List<String> moves, String direction) { return moves.contains(direction); }

    private static boolean[][] copyGrid(boolean[][] source) {
        boolean[][] result = new boolean[source.length][];
        for (int r = 0; r < source.length; r++) result[r] = source[r].clone();
        return result;
    }
}
