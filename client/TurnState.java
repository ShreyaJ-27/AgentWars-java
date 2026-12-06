package client;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Per-turn game state received from the server, paired with the 9x9 fog-of-war {@link BoardState}.
 */
public final class TurnState {

    public static final class PlacedBomb {
        public final int[] pos;
        public final int pt;
        public final Integer cd;

        public PlacedBomb(int[] pos, int pt, Integer cd) {
            this.pos = pos;
            this.pt = pt;
            this.cd = cd;
        }
    }

    public final int t;
    public final int[] pos;
    public final int[] opp;
    public final List<int[]> trails;
    public final boolean pickup;
    public final boolean hasBomb;
    public final PlacedBomb placed;
    public final int strikes;
    public final long deadlineMs;
    public final BoardState board;

    public TurnState(
        int t,
        int[] pos,
        int[] opp,
        List<int[]> trails,
        boolean pickup,
        boolean hasBomb,
        PlacedBomb placed,
        int strikes,
        long deadlineMs,
        BoardState board
    ) {
        this.t = t;
        this.pos = pos;
        this.opp = opp;
        this.trails = Collections.unmodifiableList(trails);
        this.pickup = pickup;
        this.hasBomb = hasBomb;
        this.placed = placed;
        this.strikes = strikes;
        this.deadlineMs = deadlineMs;
        this.board = board;
    }

    public static TurnState fromProtocol(Map<String, Object> msg, BoardState board) {
        int t = Json.asInt(msg, "t", 0);
        int[] pos = Json.asCoord(msg.get("pos"));
        int[] opp = Json.asCoord(msg.get("opp"));
        List<int[]> trails = Json.asCoordList(msg.get("trails"));
        boolean pickup = Json.asBoolean(msg, "pickup", false);
        boolean hasBomb = Json.asBoolean(msg, "hasBomb", false);
        int strikes = Json.asInt(msg, "strikes", 0);
        long deadlineMs = Json.asLong(msg, "deadlineMs", 0L);

        PlacedBomb placed = null;
        Map<String, Object> placedObj = Json.asObject(msg.get("placed"));
        if (placedObj != null) {
            int[] pPos = Json.asCoord(placedObj.get("pos"));
            int pt = Json.asInt(placedObj, "pt", 0);
            Integer cd = placedObj.containsKey("cd") && placedObj.get("cd") != null
                ? Json.asInt(placedObj, "cd", 0)
                : null;
            placed = new PlacedBomb(pPos, pt, cd);
        }

        board.syncTurn(pos, opp, trails, placed);
        return new TurnState(t, pos, opp, trails, pickup, hasBomb, placed, strikes, deadlineMs, board.copy());
    }
}
