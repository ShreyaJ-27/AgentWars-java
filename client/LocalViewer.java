package client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Offline localhost HTTP + SSE viewer on {@code VIEWER_PORT} (default 3000, auto-fallback 3001+).
 * Set port to 0 to disable.
 */
public final class LocalViewer {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final HttpServer server;
    private final ExecutorService executor;
    private final int port;
    private final byte[] viewerHtmlBytes;
    private final CopyOnWriteArrayList<OutputStream> sseClients = new CopyOnWriteArrayList<>();

    private String status = "IDLE";
    private String matchId = null;
    private String you = null;
    private int size = 9;
    private int maxStrikes = 3;
    private int[] startPos = null;
    private List<int[]> obstacles = new ArrayList<>();
    private Map<String, Object> finalBoard = null;
    private Map<String, Object> endInfo = null;
    private final List<Map<String, Object>> turns = new ArrayList<>();
    private final List<Map<String, Object>> events = new ArrayList<>();

    private LocalViewer(HttpServer server, ExecutorService executor, int port, byte[] viewerHtmlBytes) {
        this.server = server;
        this.executor = executor;
        this.port = port;
        this.viewerHtmlBytes = viewerHtmlBytes;
    }

    public static LocalViewer start(int requestedPort) {
        if (requestedPort <= 0) {
            System.out.println("[Viewer] Disabled (VIEWER_PORT=" + requestedPort + ")");
            return new LocalViewer(null, null, 0, new byte[0]);
        }

        byte[] html = loadViewerHtml();
        HttpServer srv = null;
        int boundPort = requestedPort;
        for (int offset = 0; offset < 25; offset++) {
            int candidate = requestedPort + offset;
            try {
                srv = HttpServer.create(new InetSocketAddress("127.0.0.1", candidate), 0);
                boundPort = candidate;
                break;
            } catch (BindException e) {
                // Port in use; try next port
            } catch (IOException e) {
                System.err.println("[Viewer] Failed to bind port " + candidate + ": " + e.getMessage());
                break;
            }
        }

        if (srv == null) {
            System.err.println("[Viewer] Could not bind any port starting at " + requestedPort + "; continuing without viewer.");
            return new LocalViewer(null, null, 0, html);
        }

        ExecutorService exec = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "local-viewer");
            t.setDaemon(true);
            return t;
        });

        LocalViewer viewer = new LocalViewer(srv, exec, boundPort, html);
        srv.setExecutor(exec);
        srv.createContext("/", viewer::handleRoot);
        srv.createContext("/state", viewer::handleState);
        srv.createContext("/events", viewer::handleEvents);
        srv.start();
        System.out.println("[Viewer] http://127.0.0.1:" + boundPort + "/");
        return viewer;
    }

    public int getPort() {
        return port;
    }

    public synchronized void setStatus(String status) {
        this.status = status;
        broadcast();
    }

    public synchronized void addEvent(String message) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("ts", LocalDateTime.now().format(TIME_FMT));
        entry.put("type", eventType(message));
        entry.put("message", message);
        events.add(entry);
        if (events.size() > 200) {
            events.remove(0);
        }
        broadcast();
    }

    public synchronized void onMatchStart(StartInfo start) {
        this.status = "RUNNING";
        this.matchId = start.matchId;
        this.you = start.you;
        this.size = start.size;
        this.maxStrikes = start.maxStrikes;
        this.startPos = start.pos;
        this.obstacles = new ArrayList<>(start.obstacles);
        this.finalBoard = null;
        this.endInfo = null;
        this.turns.clear();
        addEvent("Match started: " + start.matchId + " (Seat " + start.you + ")");
    }

    public synchronized void onTurn(TurnState turn, Action chosenAction) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("t", turn.t);
        snap.put("pos", turn.pos);
        snap.put("opp", turn.opp);
        snap.put("lastKnownOpp", turn.board.getLastKnownOpp());
        // viewer.html consumes the memory-map field as `knownTrails`.
        snap.put("knownTrails", turn.board.getAllKnownTrails());
        snap.put("pickup", turn.pickup);
        snap.put("hasBomb", turn.hasBomb);
        snap.put("strikes", turn.strikes);
        String action = chosenAction != null ? chosenAction.toString() : null;
        snap.put("chosenAction", action);
        snap.put("legalMoves", turn.board.legalMoves(turn.pos, turn.opp));

        if (turn.placed != null) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("pos", turn.placed.pos);
            p.put("pt", turn.placed.pt);
            if (turn.placed.cd != null) {
                p.put("cd", turn.placed.cd);
            }
            snap.put("placed", p);
        } else {
            snap.put("placed", null);
        }

        List<List<Boolean>> seenGrid = new ArrayList<>();
        for (int r = 0; r < turn.board.size; r++) {
            List<Boolean> row = new ArrayList<>();
            for (int c = 0; c < turn.board.size; c++) {
                row.add(turn.board.isSeen(r, c));
            }
            seenGrid.add(row);
        }
        snap.put("seen", seenGrid);

        turns.add(snap);
        addEvent("Turn " + turn.t + ": agent selected " + action);
        broadcast();
    }

    public synchronized void onMatchEnd(EndInfo end) {
        String outcome = end.isDraw() ? "DRAW" : (end.didWin(you) ? "WIN" : "LOSS");
        this.status = "ENDED (" + outcome + ": " + end.reason + ")";
        this.finalBoard = end.finalBoard;
        this.endInfo = new LinkedHashMap<>();
        this.endInfo.put("winner", end.winner);
        this.endInfo.put("reason", end.reason);
        this.endInfo.put("t", end.t);
        this.endInfo.put("won", end.didWin(you));
        this.endInfo.put("draw", end.isDraw());
        this.endInfo.put("finalBoard", end.finalBoard);
        addEvent("Match ended: " + outcome + " (" + end.reason + ") at turn " + end.t);
    }

    public void stop() {
        for (OutputStream os : sseClients) {
            try {
                os.close();
            } catch (IOException ignored) {}
        }
        sseClients.clear();
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private synchronized String buildStateJson() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("status", status);
        state.put("matchId", matchId);
        state.put("you", you);
        state.put("size", size);
        state.put("maxStrikes", maxStrikes);
        state.put("startPos", startPos);
        state.put("obstacles", obstacles);
        state.put("finalBoard", finalBoard);
        // Keep the wire keys aligned with viewer.html's playback model.
        state.put("frames", turns);
        state.put("endInfo", endInfo);
        state.put("events", events);
        return Json.stringify(state);
    }

    private static String eventType(String message) {
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("started")) return "MATCH";
        if (lower.contains("ended") || lower.contains("complete")) return "RESULT";
        if (lower.contains("error") || lower.contains("disconnect")) return "ERROR";
        if (lower.contains("waiting") || lower.contains("lobby")) return "LOBBY";
        if (lower.contains("move") || lower.contains("fallback") || lower.contains("selected")
                || lower.contains("bomb")) return "ACTION";
        return "INFO";
    }

    private void broadcast() {
        if (server == null || sseClients.isEmpty()) {
            return;
        }
        byte[] payload = ("data: " + buildStateJson() + "\n\n").getBytes(StandardCharsets.UTF_8);
        for (OutputStream os : sseClients) {
            try {
                os.write(payload);
                os.flush();
            } catch (IOException e) {
                sseClients.remove(os);
                try {
                    os.close();
                } catch (IOException ignored) {}
            }
        }
    }

    private void handleRoot(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(405, -1);
            ex.close();
            return;
        }
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(200, viewerHtmlBytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(viewerHtmlBytes);
        }
    }

    private void handleState(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(405, -1);
            ex.close();
            return;
        }
        byte[] body = buildStateJson().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, body.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(body);
        }
    }

    private void handleEvents(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(405, -1);
            ex.close();
            return;
        }
        ex.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.getResponseHeaders().set("Connection", "keep-alive");
        ex.sendResponseHeaders(200, 0);

        OutputStream os = ex.getResponseBody();
        byte[] initial = ("data: " + buildStateJson() + "\n\n").getBytes(StandardCharsets.UTF_8);
        try {
            os.write(initial);
            os.flush();
            sseClients.add(os);
        } catch (IOException e) {
            try {
                os.close();
            } catch (IOException ignored) {}
        }
    }

    private static byte[] loadViewerHtml() {
        try (InputStream is = LocalViewer.class.getResourceAsStream("/client/viewer.html")) {
            if (is != null) {
                return is.readAllBytes();
            }
        } catch (IOException ignored) {}
        try {
            Path p = Path.of("client", "viewer.html");
            if (Files.exists(p)) {
                return Files.readAllBytes(p);
            }
        } catch (IOException ignored) {}
        return "<html><body><h1>viewer.html not found</h1></body></html>".getBytes(StandardCharsets.UTF_8);
    }
}
