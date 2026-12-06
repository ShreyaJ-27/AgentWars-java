package client;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Initial match information received in the server's {@code start} message.
 */
public final class StartInfo {

    public final String matchId;
    public final String resumeToken;
    public final String you;
    public final int size;
    public final int[] pos;
    public final int[] oppStart;
    public final List<int[]> obstacles;
    public final long turnTimeoutMs;
    public final int maxStrikes;

    public StartInfo(
        String matchId,
        String resumeToken,
        String you,
        int size,
        int[] pos,
        int[] oppStart,
        List<int[]> obstacles,
        long turnTimeoutMs,
        int maxStrikes
    ) {
        this.matchId = matchId;
        this.resumeToken = resumeToken;
        this.you = you;
        this.size = size;
        this.pos = pos;
        this.oppStart = oppStart;
        this.obstacles = Collections.unmodifiableList(obstacles);
        this.turnTimeoutMs = turnTimeoutMs;
        this.maxStrikes = maxStrikes;
    }

    public static StartInfo fromProtocol(Map<String, Object> msg) {
        return new StartInfo(
            Json.asString(msg, "matchId"),
            Json.asString(msg, "resumeToken"),
            Json.asString(msg, "you"),
            Json.asInt(msg, "size", 9),
            Json.asCoord(msg.get("pos")),
            Json.asCoord(msg.get("oppStart")),
            Json.asCoordList(msg.get("obstacles")),
            Json.asLong(msg, "turnTimeoutMs", 1500L),
            Json.asInt(msg, "maxStrikes", 3)
        );
    }
}
