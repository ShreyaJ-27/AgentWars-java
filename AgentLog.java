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

    public synchronized void matchStart(String seat, int boardSize, long turnTimeoutMs) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("event", "match_start"); line.put("seat", seat); line.put("boardSize", boardSize);
        line.put("turnTimeoutMs", turnTimeoutMs);
        write(line);
    }

    public synchronized void turn(TurnState state, Action action, long elapsedNanos, int legalCount) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("event", "decision"); line.put("turn", state.t); line.put("actionType", action.type);
        if (action.direction != null) line.put("move", action.direction);
        if ("BOMB".equals(action.type)) line.put("countdown", action.countdown);
        line.put("legalMoves", legalCount); line.put("opponentVisible", state.opp != null);
        line.put("elapsedMs", elapsedNanos / 1_000_000.0);
        write(line);
    }

    public synchronized void matchEnd(String winner, String reason, int turn) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("event", "match_end"); line.put("winner", winner); line.put("reason", reason); line.put("turn", turn);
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
