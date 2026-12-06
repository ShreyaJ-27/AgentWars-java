package client;

import java.util.Map;

/**
 * Final match outcome received in the server's {@code end} message.
 */
public final class EndInfo {

    public final String winner;
    public final String reason;
    public final int t;
    public final Map<String, Object> finalBoard;

    public EndInfo(String winner, String reason, int t, Map<String, Object> finalBoard) {
        this.winner = winner;
        this.reason = reason;
        this.t = t;
        this.finalBoard = finalBoard;
    }

    public boolean didWin(String you) {
        return you != null && you.equals(winner);
    }

    public boolean isDraw() {
        return winner == null;
    }

    @SuppressWarnings("unchecked")
    public static EndInfo fromProtocol(Map<String, Object> msg) {
        Object rawFinal = msg.get("finalBoard");
        Map<String, Object> finalBoard = (rawFinal instanceof Map<?, ?>)
            ? (Map<String, Object>) rawFinal
            : null;
        return new EndInfo(
            Json.asString(msg, "winner", null),
            Json.asString(msg, "reason", "UNKNOWN"),
            Json.asInt(msg, "t", 0),
            finalBoard
        );
    }
}
