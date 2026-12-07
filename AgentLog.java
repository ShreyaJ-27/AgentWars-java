import client.Action;
import client.Json;
import client.TurnState;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** Secret-free JSONL diagnostics for local review. */
public final class AgentLog {
    private final Path path;

    public AgentLog() throws IOException {
        Path directory = Path.of("logs");
        Files.createDirectories(directory);
        path = directory.resolve("agent-" + System.currentTimeMillis() + ".jsonl");
    }

    public Path path() { return path; }

    public synchronized void matchStart(String matchId, String seat, int boardSize, long turnTimeoutMs) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("timestamp", java.time.Instant.now().toString());
        line.put("event", "match_start"); line.put("matchId", matchId);
        line.put("seat", seat); line.put("boardSize", boardSize);
        line.put("turnTimeoutMs", turnTimeoutMs);
        write(line);
    }

    public synchronized void turn(String matchId, String seat, TurnState state, AgentStrategy.Decision decision,
            java.util.List<String> legalMoves) {
        turn(matchId, seat, state, decision.action, decision, legalMoves);
    }

    public synchronized void turn(String matchId, String seat, TurnState state, Action action, long elapsedNanos,
            java.util.List<String> legalMoves) {
        turn(matchId, seat, state, action, null, legalMoves, elapsedNanos);
    }

    private void turn(String matchId, String seat, TurnState state, Action action, AgentStrategy.Decision decision,
            java.util.List<String> legalMoves) {
        turn(matchId, seat, state, action, decision, legalMoves, decision == null ? 0L
            : (long) (decision.elapsedMs * 1_000_000.0));
    }

    private synchronized void turn(String matchId, String seat, TurnState state, Action action,
            AgentStrategy.Decision decision, java.util.List<String> legalMoves, long elapsedNanos) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("timestamp", java.time.Instant.now().toString());
        line.put("event", "decision"); line.put("matchId", matchId); line.put("seat", seat);
        line.put("turn", state.t); line.put("position", state.pos);
        line.put("opponentVisible", state.opp != null); line.put("opponentPosition", state.opp);
        line.put("legalMoves", legalMoves);
        line.put("hasBomb", state.hasBomb);
        if (state.placed != null) {
            Map<String, Object> bomb = new LinkedHashMap<>();
            bomb.put("position", state.placed.pos); bomb.put("placedTurn", state.placed.pt);
            bomb.put("countdown", state.placed.cd); line.put("placedBomb", bomb);
        }
        if (decision != null) {
            line.put("candidateScores", decision.candidateScores);
            line.put("candidateAnalysis", decision.candidateAnalysis);
            line.put("completedDepth", decision.completedDepth);
            line.put("beliefCount", decision.beliefCount);
            line.put("beliefConfidence", decision.beliefConfidence);
            line.put("fallback", decision.fallback);
            line.put("reason", decision.reason);
        }
        line.put("actionType", action.type);
        if (action.direction != null) line.put("move", action.direction);
        if ("BOMB".equals(action.type)) line.put("countdown", action.countdown);
        line.put("elapsedMs", elapsedNanos / 1_000_000.0);
        write(line);
    }

    public synchronized void matchEnd(String matchId, String seat, String winner, String reason, int turn) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("timestamp", java.time.Instant.now().toString());
        line.put("event", "match_end"); line.put("matchId", matchId); line.put("seat", seat);
        line.put("winner", winner); line.put("reason", reason); line.put("turn", turn);
        write(line);
    }

    private void write(Map<String, Object> line) {
        try {
            Files.writeString(path, Json.stringify(line) + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ex) {
            System.err.println("[Agent] Could not append local diagnostics (" + ex.getClass().getSimpleName() + ")");
        }
    }
}
