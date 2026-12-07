import client.Action;
import client.BoardState;
import client.Json;
import client.StartInfo;
import client.TurnState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import client.LocalViewer;

/** Dependency-free deterministic unit, protocol-shape and fogged self-play harness. */
public final class AgentWarsTests {
    private static final long DECISION_BUDGET_NS = 1_500_000_000L;
    private static int checks;

    private AgentWarsTests() {}

    public static void main(String[] args) throws Exception {
        int games = args.length > 0 ? Integer.parseInt(args[0]) : 40;
        long seed = args.length > 1 ? Long.parseLong(args[1]) : 20261207L;
        int onlyPolicy = args.length > 2 ? Integer.parseInt(args[2]) : -1;
        if (onlyPolicy < -1 || onlyPolicy > 4) throw new IllegalArgumentException("policy index must be 0..4");
        testDirectionsAndLegality();
        testSimultaneousMovementAndTrails();
        testPickupRules();
        testBombRules();
        testBombTactics();
        testPickupEvaluation();
        testNoMoveAndFog();
        testBeliefTracking();
        testEndgameSolver();
        testProtocolAction();
        testAgentDecisions();
        testMixedPolicy();
        testViewerPayloadContract();
        System.out.println("Unit/scenario checks passed: " + checks);
        runSelfPlay(games, seed, onlyPolicy);
    }

    private static void testDirectionsAndLegality() {
        Sim.State s = state(1, new int[] {0, 0}, new int[] {8, 8}, 12);
        eq(List.of("E", "SE", "S"), s.legalMoves(0), "corner legal directions/order");
        s.obstacles[0][1] = true;
        check(!s.legalMoves(0).contains("E"), "obstacle blocks move");
        s.obstacles[0][1] = false;
        s.trails[1][1] = true;
        check(!s.legalMoves(0).contains("SE"), "trail blocks move");
        s.trails[1][1] = false;
        s.pos[1] = new int[] {1, 1};
        check(!s.legalMoves(0).contains("SE"), "opponent start square blocks move");
        for (String direction : BoardState.DIRECTIONS) {
            int[] delta = BoardState.delta(direction);
            check(Math.abs(delta[0]) <= 1 && Math.abs(delta[1]) <= 1
                && (delta[0] != 0 || delta[1] != 0), "direction maps one adjacent cell: " + direction);
        }
    }

    private static void testSimultaneousMovementAndTrails() {
        Sim.State s = state(1, new int[] {4, 3}, new int[] {4, 5}, 12);
        Sim.Step collision = Sim.resolveTurn(s, Action.move("E"), Action.move("W"));
        eq(new int[] {4, 3}, collision.state.pos[0], "collision keeps A in place");
        eq(new int[] {4, 5}, collision.state.pos[1], "collision keeps B in place");
        check(collision.state.trails[4][4], "collision destination becomes trail");
        check(!collision.state.trails[4][3] && !collision.state.trails[4][5], "collision does not trail origins");
        eq("collision", collision.event, "collision event");

        Sim.State open = state(1, new int[] {4, 3}, new int[] {4, 5}, 12);
        Sim.Step moved = Sim.resolveTurn(open, Action.move("N"), Action.move("S"));
        check(moved.state.trails[4][3] && moved.state.trails[4][5], "successful moves trail vacated cells");
        eq(new int[] {3, 3}, moved.state.pos[0], "A moves from pre-turn state");
        eq(new int[] {5, 5}, moved.state.pos[1], "B moves from pre-turn state");
        check(!open.trails[4][3], "transition leaves source state unchanged");
    }

    private static void testPickupRules() {
        Sim.State delayed = state(3, new int[] {4, 4}, new int[] {8, 8}, 3);
        delayed.trails[4][4] = true;
        Sim.Step waited = Sim.resolveTurn(delayed, Action.move("N"), Action.move("N"));
        check(!waited.state.pickupAvailable && !waited.state.pickupAppeared, "occupied center delays pickup");
        Sim.Step appeared = Sim.resolveTurn(waited.state, Action.move("N"), Action.move("N"));
        check(appeared.state.pickupAvailable && !appeared.state.trails[4][4], "delayed pickup clears center trail");

        Sim.State collision = state(3, new int[] {4, 3}, new int[] {4, 5}, 3);
        collision.pickupAppeared = true;
        collision.pickupAvailable = true;
        Sim.Step destroyed = Sim.resolveTurn(collision, Action.move("E"), Action.move("W"));
        check(destroyed.state.pickupDestroyed && !destroyed.state.pickupAvailable, "pickup destroyed on collision");

        Sim.State collect = state(3, new int[] {4, 3}, new int[] {8, 8}, 3);
        collect.pickupAppeared = true;
        collect.pickupAvailable = true;
        Sim.Step collected = Sim.resolveTurn(collect, Action.move("E"), Action.move("N"));
        check(collected.state.hasBomb[0] && !collected.state.hasBomb[1], "one agent collects pickup");
        check(!collected.state.pickupAvailable, "pickup removed after collection");

        Sim.State missed = state(12, new int[] {4, 4}, new int[] {8, 8}, 3);
        Sim.Step missedResult = Sim.resolveTurn(missed, Action.move("N"), Action.move("N"));
        check(missedResult.state.pickupMissed, "pickup does not appear after occupied turn 12");
    }

    private static void testBombRules() {
        for (int countdown = 2; countdown <= 5; countdown++) {
            Sim.State fuse = state(1, new int[] {4, 4}, new int[] {8, 8}, 13);
            fuse.hasBomb[0] = true;
            Sim.State placedFuse = Sim.resolveTurn(fuse, Action.placeBomb(countdown), Action.move("N")).state;
            for (int step = 1; step <= countdown; step++) {
                String moveA = step == 5 ? "E" : "S";
                Sim.Step tick = Sim.resolveTurn(placedFuse, Action.move(moveA), Action.move("N"));
                placedFuse = tick.state;
                if (step < countdown) check(placedFuse.bomb != null, "countdown " + countdown + " not early");
                else check("blast".equals(tick.event) && placedFuse.bomb == null, "countdown " + countdown + " detonates on due turn");
            }
        }

        Sim.State s = state(8, new int[] {4, 3}, new int[] {8, 8}, 12);
        s.hasBomb[0] = true;
        s.obstacles[3][3] = true;
        s.trails[5][3] = true;
        Sim.Step placed = Sim.resolveTurn(s, Action.placeBomb(3), Action.move("N"));
        check(placed.state.bomb != null && placed.state.bomb.explodeTurn() == 11, "countdown maps to future blast turn");
        check(placed.state.pos[0][0] == 4 && placed.state.pos[0][1] == 3, "owner stays on placement turn");
        check(!placed.state.trails[4][3], "placing bomb does not create trail");
        check(!placed.state.hasBomb[0], "placing consumes bomb");

        Sim.State t9 = Sim.resolveTurn(placed.state, Action.move("E"), Action.move("N")).state;
        Sim.State t10 = Sim.resolveTurn(t9, Action.move("E"), Action.move("N")).state;
        check(t10.winner == Sim.ONGOING && t10.bomb != null, "blast does not occur before due turn");
        Sim.Step blast = Sim.resolveTurn(t10, Action.move("NW"), Action.move("N"));
        eq("blast", blast.event, "post-movement blast event");
        check(!blast.state.alive[0] && blast.state.alive[1] && blast.winner == 1, "owner can be eliminated by own bomb");
        check(blast.state.obstacles[3][3], "blast preserves obstacles");
        check(!blast.state.trails[5][3], "blast removes trails");

        Sim.State both = state(2, new int[] {4, 3}, new int[] {4, 5}, 13);
        both.bomb = new Sim.Bomb(0, 4, 4, 0, 2);
        Sim.Step bothBlast = Sim.resolveTurn(both, Action.move("N"), Action.move("N"));
        check(bothBlast.winner == Sim.DRAW && !bothBlast.state.alive[0] && !bothBlast.state.alive[1],
            "simultaneous blast elimination is a draw");

        Sim.State unsafe = state(1, new int[] {4, 4}, new int[] {8, 8}, 12);
        check(unsafe.legalMoves(0).size() == 8, "open central mobility");
        unsafe.hasBomb[0] = true;
        // Bomb placement cannot be used as a substitute for a normal move.
        Sim.State trapped = state(1, new int[] {0, 0}, new int[] {8, 8}, 12);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 2; c++) trapped.obstacles[r][c] = true;
        trapped.obstacles[0][0] = false;
        trapped.hasBomb[0] = true;
        Sim.Step noMove = Sim.resolveTurn(trapped, Action.placeBomb(2), Action.move("N"));
        check(noMove.winner == 1 && noMove.event.equals("no-normal-moves"), "no-move loses even with bomb");
    }

    private static void testBombTactics() {
        boolean[][] open = new boolean[9][9];
        int[][] free = {{4,3},{4,4},{3,2},{2,1},{5,2},{6,1},{3,4},{5,4}};
        boolean[][] walls = new boolean[9][9];
        for (boolean[] row : walls) Arrays.fill(row, true);
        for (int[] p : free) walls[p[0]][p[1]] = false;
        List<int[]> wallList = new ArrayList<>();
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (walls[r][c]) wallList.add(new int[] {r, c});
        StartInfo start = new StartInfo("bomb", "", "A", 9, new int[] {4,3}, new int[] {4,4}, wallList, 1500, 3);
        BoardState board = new BoardState(start);
        board.syncTurn(start.pos, start.oppStart, List.of(), null);
        TurnState state = new TurnState(1, start.pos, start.oppStart, List.of(), false, true,
            null, 0, 0, board.copy());
        Action plan = BombTactics.forcedKill(state, System.nanoTime() + 1_000_000_000L);
        check(plan != null && "BOMB".equals(plan.type) && plan.countdown == 2,
            "forced bomb is selected only with multiple checked escape routes");

        StartInfo openStart = new StartInfo("bomb-open", "", "A", 9, new int[] {4,3}, new int[] {4,4}, List.of(), 1500, 3);
        BoardState openBoard = new BoardState(openStart);
        openBoard.syncTurn(openStart.pos, openStart.oppStart, List.of(), null);
        TurnState openState = new TurnState(1, openStart.pos, openStart.oppStart, List.of(), false, true,
            null, 0, 0, openBoard.copy());
        check(BombTactics.forcedKill(openState, System.nanoTime() + 1_000_000_000L) == null,
            "bomb is not placed when opponent has an escape route");

        boolean[][] blockedOwner = walls.clone();
        blockedOwner[3][2] = true; blockedOwner[2][1] = true;
        blockedOwner[5][2] = true; blockedOwner[6][1] = true;
        List<int[]> blockedList = new ArrayList<>();
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (blockedOwner[r][c]) blockedList.add(new int[] {r, c});
        StartInfo unsafeStart = new StartInfo("bomb-unsafe", "", "A", 9, new int[] {4,3}, new int[] {4,4}, blockedList, 1500, 3);
        BoardState unsafeBoard = new BoardState(unsafeStart);
        unsafeBoard.syncTurn(unsafeStart.pos, unsafeStart.oppStart, List.of(), null);
        TurnState unsafeState = new TurnState(1, unsafeStart.pos, unsafeStart.oppStart, List.of(), false, true,
            null, 0, 0, unsafeBoard.copy());
        check(BombTactics.forcedKill(unsafeState, System.nanoTime() + 1_000_000_000L) == null,
            "bomb is rejected without safe owner escape");
    }

    private static void testNoMoveAndFog() {
        Sim.State one = state(1, new int[] {0, 0}, new int[] {8, 8}, 12);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 2; c++) one.obstacles[r][c] = true;
        one.obstacles[0][0] = false;
        Sim.Step lost = Sim.resolveTurn(one, Action.move("N"), Action.move("N"));
        check(lost.winner == 1, "single no-move player loses");
        Sim.State both = state(1, new int[] {0, 0}, new int[] {8, 8}, 12);
        for (int r = 0; r < 2; r++) for (int c = 0; c < 2; c++) both.obstacles[r][c] = true;
        both.obstacles[0][0] = false; both.obstacles[8][8] = false;
        both.obstacles[7][7] = true; both.obstacles[7][8] = true; both.obstacles[8][7] = true;
        Sim.Step draw = Sim.resolveTurn(both, Action.move("N"), Action.move("N"));
        check(draw.winner == Sim.DRAW, "both no-move players draw");
        check(one.visible(0, 2, 2) && !one.visible(0, 2, 3), "5x5 vision boundary");
        check(!one.visible(0, 8, 8), "far opponent hidden");
        eq(new int[] {2, 3, 4, 5}, AgentStrategy.possibleBombCountdowns(9, 8, null),
            "hidden countdown considers every still-possible fuse");
        eq(new int[] {4, 5}, AgentStrategy.possibleBombCountdowns(12, 8, null),
            "hidden countdown removes expired fuses");
        eq(new int[] {3}, AgentStrategy.possibleBombCountdowns(12, 8, 3), "owner-visible fuse stays exact");

        List<int[]> walls = List.of(new int[] {0, 1}, new int[] {1, 0}, new int[] {1, 1});
        StartInfo trappedStart = new StartInfo("terminal", "", "A", 9, new int[] {0, 0}, new int[] {8, 8}, walls, 1500, 3);
        BoardState trappedBoard = new BoardState(trappedStart);
        trappedBoard.syncTurn(trappedStart.pos, trappedStart.oppStart, List.of(), null);
        TurnState terminalTurn = new TurnState(1, trappedStart.pos, trappedStart.oppStart, List.of(),
            false, false, null, 0, 0, trappedBoard.copy());
        boolean terminalRejected = false;
        try { AgentStrategy.chooseAction(terminalTurn, new AgentStrategy.MatchMemory(trappedStart)); }
        catch (IllegalStateException expected) { terminalRejected = true; }
        check(terminalRejected, "agent does not invent a move for terminal state");
    }

    private static void testProtocolAction() {
        String json = Json.stringify(Action.move("NE").toProtocolMap(7));
        var parsed = Json.parseObject(json);
        eq("act", parsed.get("op"), "protocol action op");
        eq(7, ((Number) parsed.get("t")).intValue(), "protocol action turn");
        eq("NE", parsed.get("move"), "protocol move field");
        String bomb = Json.stringify(Action.placeBomb(4).toProtocolMap(8));
        var bombParsed = Json.parseObject(bomb);
        eq("BOMB", bombParsed.get("act"), "protocol bomb field");
        eq(4, ((Number) bombParsed.get("cd")).intValue(), "protocol bomb countdown");

        String turnFixture = "{\"op\":\"turn\",\"t\":7,\"pos\":[4,3],\"opp\":[4,5],"
            + "\"trails\":[[3,3]],\"pickup\":false,\"hasBomb\":false,\"placed\":null,"
            + "\"strikes\":0,\"deadlineMs\":0}";
        Map<String, Object> turnMessage = Json.parseObject(turnFixture);
        StartInfo start = new StartInfo("fixture", "", "A", 9, new int[] {4, 3}, new int[] {4, 5}, List.of(), 1500, 3);
        BoardState board = new BoardState(start);
        TurnState turn = TurnState.fromProtocol(turnMessage, board);
        check(turn.t == 7 && turn.pos[0] == 4 && turn.trails.size() == 1, "official turn fixture parsed");
        Action response = AgentStrategy.chooseAction(turn, new AgentStrategy.MatchMemory(start));
        check(turn.board.legalMoves(turn.pos, turn.opp).contains(response.direction), "parsed fixture yields legal decision");
        Map<String, Object> responseMap = response.toProtocolMap(turn.t);
        Map<String, Object> responseRoundTrip = Json.parseObject(Json.stringify(responseMap));
        eq(7, ((Number) responseRoundTrip.get("t")).intValue(), "response turn round-trips");
        check(responseRoundTrip.containsKey("move"), "response uses official move key");
    }

    private static void testEndgameSolver() {
        boolean[][] walls = new boolean[9][9];
        for (boolean[] row : walls) Arrays.fill(row, true);
        int[][] left = {{0, 0}, {0, 1}, {0, 2}, {1, 0}, {1, 1}, {1, 2}};
        int[][] right = {{7, 7}, {7, 8}, {8, 7}, {8, 8}};
        for (int[] p : left) walls[p[0]][p[1]] = false;
        for (int[] p : right) walls[p[0]][p[1]] = false;
        Sim.State separated = new Sim.State(1, new int[] {0, 0}, new int[] {8, 8}, walls, 13);
        EndgameSolver.Result exact = EndgameSolver.analyze(separated, 0, 10, 100_000,
            System.nanoTime() + 1_000_000_000L);
        check(exact != null && exact.exact, "small separated endgame solved exactly");
        eq(5, exact.ourMoves, "longest path on 2x3 king grid");
        eq(3, exact.opponentMoves, "longest path on 2x2 king grid");
        EndgameSolver.Result capped = EndgameSolver.analyze(separated, 0, 10, 1,
            System.nanoTime() + 1_000_000_000L);
        check(capped != null && !capped.exact, "node cap is marked incomplete");
        Sim.State open = state(1, new int[] {1, 1}, new int[] {7, 7}, 13);
        check(EndgameSolver.analyze(open, 0, 10, 1000, System.nanoTime() + 1_000_000_000L) == null,
            "solver skips interacting connected regions");
    }

    private static void testAgentDecisions() throws Exception {
        StartInfo start = new StartInfo("m", "r", "A", 9, new int[] {4, 3}, new int[] {4, 5}, List.of(), 1500, 3);
        BoardState board = new BoardState(start);
        board.syncTurn(start.pos, start.oppStart, List.of(), null);
        TurnState state = new TurnState(1, start.pos, start.oppStart, List.of(), false, false,
            null, 0, 0, board.copy());
        long startNs = System.nanoTime();
        AgentStrategy.MatchMemory memory = new AgentStrategy.MatchMemory(start);
        Action a = AgentStrategy.chooseAction(state, memory);
        long elapsed = System.nanoTime() - startNs;
        Action b = AgentStrategy.chooseAction(state, new AgentStrategy.MatchMemory(start));
        eq(a.direction, b.direction, "same-input deterministic decision");
        check(board.legalMoves(state.pos, state.opp).contains(a.direction), "agent chooses legal action");
        check(elapsed < DECISION_BUDGET_NS, "decision completes within conservative budget");
        Action interrupted = AgentStrategy.chooseAction(state, new AgentStrategy.MatchMemory(start), 0L);
        eq(board.legalMoves(state.pos, state.opp).get(0), interrupted.direction, "search interruption preserves legal fallback");
        AgentStrategy.Decision decision = AgentStrategy.chooseDecision(state, new AgentStrategy.MatchMemory(start));
        check(decision.completedDepth >= 1 && !decision.candidateScores.isEmpty()
                && !decision.candidateAnalysis.isEmpty(), "search exposes completed candidate analysis");
        eq(decision.action.direction, AgentStrategy.chooseDecision(state, new AgentStrategy.MatchMemory(start)).action.direction,
            "same match and observation retain deterministic tie break");

        StartInfo openStart = new StartInfo("state-open", "", "A", 9, new int[] {0, 0},
            new int[] {8, 8}, List.of(), 1500, 3);
        BoardState openBoard = new BoardState(openStart);
        openBoard.syncTurn(openStart.pos, null, List.of(), null);
        TurnState openState = new TurnState(1, openStart.pos, null, List.of(), false, false,
            null, 0, 0, openBoard.copy());
        AgentStrategy.Decision openDecision = AgentStrategy.chooseDecision(openState, new AgentStrategy.MatchMemory(openStart));
        StartInfo blockedStart = new StartInfo("state-blocked", "", "A", 9, new int[] {0, 0},
            new int[] {8, 8}, List.of(new int[] {0, 1}), 1500, 3);
        BoardState blockedBoard = new BoardState(blockedStart);
        blockedBoard.syncTurn(blockedStart.pos, null, List.of(), null);
        TurnState blockedState = new TurnState(1, blockedStart.pos, null, List.of(), false, false,
            null, 0, 0, blockedBoard.copy());
        AgentStrategy.Decision blockedDecision = AgentStrategy.chooseDecision(blockedState,
            new AgentStrategy.MatchMemory(blockedStart));
        check(!openDecision.candidateScores.keySet().equals(blockedDecision.candidateScores.keySet()),
            "obstacle change is re-evaluated and changes candidate set");
    }

    private static void testViewerPayloadContract() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
        LocalViewer viewer = LocalViewer.start(port);
        try {
            StartInfo start = new StartInfo("viewer-fixture", "", "A", 9, new int[] {4, 3},
                new int[] {4, 5}, List.of(new int[] {0, 0}), 1500, 3);
            BoardState board = new BoardState(start);
            board.syncTurn(start.pos, start.oppStart, List.of(new int[] {3, 3}), null);
            TurnState turn = new TurnState(1, start.pos, start.oppStart, List.of(new int[] {3, 3}),
                false, false, null, 0, 0, board.copy());
            viewer.onMatchStart(start);
            viewer.onTurn(turn, Action.move("N"));
            String json = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/state")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).body();
            Map<String, Object> state = Json.parseObject(json);
            List<?> frames = (List<?>) state.get("frames");
            Map<?, ?> frame = (Map<?, ?>) frames.get(0);
            check(frame.containsKey("knownTrails"), "viewer frame exposes renderer's knownTrails field");
            check(frame.containsKey("pos") && frame.containsKey("legalMoves") && frame.containsKey("chosenAction"),
                "viewer frame contains board and decision fields");
            List<?> events = (List<?>) state.get("events");
            check(events.get(0) instanceof Map<?, ?> event && event.containsKey("ts")
                && event.containsKey("type") && event.containsKey("message"), "viewer battle log event shape");
            check(events.size() >= 2 && ((Map<?, ?>) events.get(1)).get("message").toString().contains("selected MOVE N"),
                "viewer battle log records each real agent decision");
            check(json.contains("viewer-fixture"), "viewer retains match metadata");
        } finally {
            viewer.stop();
        }
    }

    private static void testBeliefTracking() {
        StartInfo start = new StartInfo("m", "r", "A", 9, new int[] {0, 0}, new int[] {8, 8}, List.of(), 1500, 3);
        AgentStrategy.MatchMemory memory = new AgentStrategy.MatchMemory(start);
        BoardState board = new BoardState(start);
        board.syncTurn(new int[] {0, 0}, null, List.of(), null);
        TurnState hidden1 = new TurnState(1, new int[] {0, 0}, null, List.of(), false, false,
            null, 0, 0, board.copy());
        memory.update(hidden1);
        check(memory.positions().stream().anyMatch(p -> p[0] == 8 && p[1] == 8), "hidden opponent retains last observation");
        double recentConfidence = memory.confidence();

        board.syncTurn(new int[] {1, 0}, null, List.of(), null);
        TurnState hidden2 = new TurnState(2, new int[] {1, 0}, null, List.of(), false, false,
            null, 0, 0, board.copy());
        memory.update(hidden2);
        check(!memory.positions().isEmpty(), "belief expands during hidden turns");
        check(memory.confidence() < recentConfidence, "belief confidence declines as uncertainty grows");
        for (int[] p : memory.positions()) {
            check(!board.isVisible(p[0], p[1]), "hidden belief excludes currently visible cells");
            check(p[0] != 1 || p[1] != 0, "belief excludes own position");
        }
        board.syncTurn(new int[] {2, 0}, new int[] {6, 6}, List.of(), null);
        TurnState visible = new TurnState(3, new int[] {2, 0}, new int[] {6, 6}, List.of(), false, false,
            null, 0, 0, board.copy());
        memory.update(visible);
        eq(1, memory.positions().size(), "visible opponent collapses belief");
        eq(new int[] {6, 6}, memory.positions().get(0), "visible opponent exact coordinate");

        StartInfo broadStart = new StartInfo("broad", "", "A", 9, new int[] {4, 4}, new int[] {8, 8}, List.of(), 1500, 3);
        AgentStrategy.MatchMemory broad = new AgentStrategy.MatchMemory(broadStart);
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) broad.belief[r][c] = true;
        List<int[]> scenarios = broad.scenarioPositions(new int[] {4, 4}, new BoardState(broadStart));
        eq(12, scenarios.size(), "belief scenario count stays bounded");
        check(scenarios.stream().anyMatch(p -> p[0] == 4 && p[1] == 3), "belief sample keeps a near-threat position");
        check(scenarios.stream().anyMatch(p -> p[0] == 0 && p[1] == 0), "belief sample spans distant board regions");

        StartInfo movementStart = new StartInfo("movement", "", "A", 9, new int[] {4, 4}, new int[] {4, 5}, List.of(), 1500, 3);
        AgentStrategy.MatchMemory movement = new AgentStrategy.MatchMemory(movementStart);
        BoardState movementBoard = new BoardState(movementStart);
        movementBoard.syncTurn(new int[] {4, 4}, new int[] {4, 5}, List.of(), null);
        movement.update(new TurnState(1, new int[] {4, 4}, new int[] {4, 5}, List.of(), false, false,
            null, 0, 0, movementBoard.copy()));
        int[][] ours = {{4, 4}, {3, 4}, {2, 4}};
        int[][] opponents = {{3, 5}, {2, 5}, {1, 5}};
        for (int i = 0; i < ours.length; i++) {
            movementBoard.syncTurn(ours[i], opponents[i], List.of(), null);
            movement.update(new TurnState(i + 2, ours[i], opponents[i], List.of(), false, false,
                null, 0, 0, movementBoard.copy()));
        }
        check(movement.replyProbability("N", List.of("N", "S"))
                > movement.replyProbability("S", List.of("N", "S")),
            "observed opponent movement modestly informs response model");
    }

    private static void testMixedPolicy() {
        double[][] rps = {{0, -1, 1}, {1, 0, -1}, {-1, 1, 0}};
        double[] equilibrium = AgentStrategy.solveZeroSum(rps, 2000);
        for (double probability : equilibrium)
            check(Math.abs(probability - 1.0 / 3.0) < 0.08, "regret matching approaches uniform rock-paper-scissors equilibrium");
        double[] dominant = AgentStrategy.solveZeroSum(new double[][] {{1, 1}, {0, 0}}, 400);
        check(dominant[0] > 0.9, "regret matching selects a strictly dominant row");
        double[] learned = AgentStrategy.blendEmpiricalBestResponse(new double[] {0.5, 0.5},
            new double[][] {{10, -10}, {0, 0}}, new double[] {1, 0}, 0.2);
        check(learned[0] > learned[1] && Math.abs(learned[0] + learned[1] - 1.0) < 1e-9,
            "opponent tendency adds a bounded best-response mixture");
        java.util.Map<String, Integer> scores = new java.util.LinkedHashMap<>();
        scores.put("N", 100); scores.put("E", 100); scores.put("S", 100);
        java.util.Set<String> outcomes = new java.util.HashSet<>();
        for (int seed = 0; seed < 64; seed++) outcomes.add(AgentStrategy.mixedNearBest(scores, Action.move("N"), seed).direction);
        check(outcomes.size() > 1, "near-equal robust actions mix across independent match-turn seeds");
        eq(AgentStrategy.mixedNearBest(scores, Action.move("N"), 17).direction,
            AgentStrategy.mixedNearBest(scores, Action.move("N"), 17).direction,
            "mixed move remains reproducible for identical match-turn seed");
        scores.put("W", -1000);
        check(!AgentStrategy.mixedNearBest(scores, Action.move("N"), 17).direction.equals("W"),
            "mixed policy excludes clearly inferior action");
    }

    private static void testPickupEvaluation() {
        Sim.State without = state(5, new int[] {4, 3}, new int[] {0, 0}, 3);
        without.pickupAppeared = true;
        Sim.State available = without.copy(); available.pickupAvailable = true;
        int baseline = AgentStrategy.evaluateForTest(without, 0);
        int pickup = AgentStrategy.evaluateForTest(available, 0);
        eq(baseline + 27, pickup, "available pickup value reflects relative shortest-path race");
        Sim.State held = without.copy(); held.hasBomb[0] = true;
        eq(baseline + 40, AgentStrategy.evaluateForTest(held, 0), "held bomb has explicit tactical resource value");
        Sim.State center = state(1, new int[] {4, 4}, new int[] {8, 8}, 13);
        Sim.State corner = state(1, new int[] {0, 0}, new int[] {8, 8}, 13);
        check(AgentStrategy.futureMobilityForTest(center, 0) > AgentStrategy.futureMobilityForTest(corner, 0),
            "future-exit heuristic prefers open interior over corner confinement");
        boolean[][] corridorWalls = new boolean[9][9];
        for (boolean[] row : corridorWalls) Arrays.fill(row, true);
        for (int c = 4; c <= 7; c++) corridorWalls[4][c] = false;
        Sim.State corridor = new Sim.State(1, new int[] {4, 4}, new int[] {0, 0}, corridorWalls, 13);
        check(AgentStrategy.twoStepExitsForTest(center, 0) > AgentStrategy.twoStepExitsForTest(corridor, 0),
            "two-move escape search detects a forward corridor trap");
    }

    private static void runSelfPlay(int games, long seed, int onlyPolicy) {
        if (games < 1) throw new IllegalArgumentException("games must be positive");
        Random maps = new Random(seed);
        int wins = 0, losses = 0, draws = 0, illegal = 0, timeouts = 0, unfinished = 0, totalTurns = 0;
        int bombPlacements = 0, bombKills = 0, bombSelfDeaths = 0, bombDraws = 0;
        String[] policyNames = {"random", "mobility", "territory", "visible-chaser", "pickup-bomb"};
        int[][] results = new int[policyNames.length][3];
        int[][] lossKinds = new int[policyNames.length][3]; // no-moves, blast, other
        long exceptionsBefore = AgentStrategy.strategyExceptionCount();
        List<Long> times = new ArrayList<>();
        for (int game = 0; game < games; game++) {
            boolean swappedSide = ((game / 2) & 1) != 0;
            int candidatePlayer = game & 1;
            int[] candidateStart = swappedSide ? new int[] {4, 5} : new int[] {4, 3};
            int[] opponentStart = swappedSide ? new int[] {4, 3} : new int[] {4, 5};
            boolean[][] obstacles = symmetricObstacles(maps, candidateStart, opponentStart);
            List<int[]> obstacleList = new ArrayList<>();
            for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (obstacles[r][c]) obstacleList.add(new int[] {r, c});
            String matchId = "selfplay-" + seed + "-" + game;
            int[] posA = candidatePlayer == 0 ? candidateStart : opponentStart;
            int[] posB = candidatePlayer == 1 ? candidateStart : opponentStart;
            StartInfo[] starts = new StartInfo[2];
            starts[0] = new StartInfo(matchId, "", "A", 9, posA, posB, obstacleList, 3000, 3);
            starts[1] = new StartInfo(matchId, "", "B", 9, posB, posA, obstacleList, 3000, 3);
            BoardState[] memories = {new BoardState(starts[0]), new BoardState(starts[1])};
            AgentStrategy.MatchMemory candidateMemory = new AgentStrategy.MatchMemory(starts[candidatePlayer]);
            Sim.State state = new Sim.State(1, posA, posB, obstacles, 3 + maps.nextInt(10));
            Random random = new Random(seed ^ (73000L + 0x9E3779B97F4A7C15L * game));
            int policy = onlyPolicy >= 0 ? onlyPolicy : game % policyNames.length;
            int completed = 0;
            int gameTurns = 0;
            int lossKind = 2;
            String[] recent = new String[4];
            while (state.winner == Sim.ONGOING && completed++ < 120) {
                state = Sim.prepareTurn(state);
                if (state.winner != Sim.ONGOING) { lossKind = 0; break; }
                Action[] actions = new Action[2];
                for (int p = 0; p < 2; p++) {
                    int other = 1 - p;
                    int[] visibleOpp = state.visible(p, state.pos[other][0], state.pos[other][1])
                        ? state.pos[other].clone() : null;
                    List<int[]> visibleTrails = new ArrayList<>();
                    for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++)
                        if (state.trails[r][c] && state.visible(p, r, c)) visibleTrails.add(new int[] {r, c});
                    TurnState.PlacedBomb placed = state.bomb == null ? null
                        : new TurnState.PlacedBomb(new int[] {state.bomb.row, state.bomb.col}, state.bomb.placeTurn, null);
                    memories[p].syncTurn(state.pos[p], visibleOpp, visibleTrails, placed);
                    TurnState observation = new TurnState(state.turn, state.pos[p].clone(), visibleOpp,
                        visibleTrails, state.pickupAvailable, state.hasBomb[p], placed, 0, 0, memories[p].copy());
                    if (p == candidatePlayer) {
                        long startNs = System.nanoTime();
                        actions[p] = AgentStrategy.chooseAction(observation, candidateMemory);
                        recent[gameTurns % recent.length] = "t=" + state.turn + " pos=" + java.util.Arrays.toString(state.pos[p])
                            + " opp=" + (visibleOpp == null ? "hidden" : java.util.Arrays.toString(visibleOpp)) + " action=" + actions[p];
                        long elapsed = System.nanoTime() - startNs;
                        times.add(elapsed);
                        if (elapsed >= DECISION_BUDGET_NS) timeouts++;
                    } else {
                        actions[p] = chooseLeagueAction(observation, policy, random);
                    }
                }
                try {
                    boolean placedBomb = "BOMB".equals(actions[0].type) || "BOMB".equals(actions[1].type);
                    Sim.Step step = Sim.resolveTurn(state, actions[0], actions[1]);
                    if (placedBomb) bombPlacements++;
                    if ("blast".equals(step.event)) {
                        if (step.winner == Sim.DRAW) bombDraws++;
                        else if (!step.state.alive[0] && !step.state.alive[1]) bombDraws++;
                        else if (!step.state.alive[1]) bombKills++;
                        else if (!step.state.alive[0]) bombSelfDeaths++;
                    }
                    state = step.state;
                    gameTurns++;
                    if (step.event.equals("blast") && state.winner >= 0 && state.winner != candidatePlayer) lossKind = 1;
                } catch (IllegalArgumentException ex) {
                    illegal++;
                    state.winner = 1 - candidatePlayer;
                }
            }
            totalTurns += gameTurns;
            if (state.winner == Sim.ONGOING) { unfinished++; draws++; results[policy][1]++; }
            else if (state.winner == Sim.DRAW) { draws++; results[policy][1]++; }
            else if (state.winner == candidatePlayer) { wins++; results[policy][0]++; }
            else { losses++; results[policy][2]++; lossKinds[policy][lossKind]++; }
            if (state.winner != candidatePlayer && state.winner != Sim.DRAW && policy == onlyPolicy && losses <= 8)
                System.out.println("  loss seed=" + seed + " game=" + game + " turns=" + gameTurns
                    + " cause=" + (lossKind == 0 ? "NO_MOVES" : lossKind == 1 ? "BLAST" : "OTHER")
                    + " recent=" + java.util.Arrays.toString(recent));
        }
        long[] sorted = times.stream().mapToLong(Long::longValue).sorted().toArray();
        long p50 = percentile(sorted, 0.50), p95 = percentile(sorted, 0.95), max = sorted.length == 0 ? 0 : sorted[sorted.length - 1];
        long exceptions = AgentStrategy.strategyExceptionCount() - exceptionsBefore;
        double[] overallCi = wilson(wins, games);
        System.out.println("Self-play candidate vs opponent league: seed=" + seed + " games=" + games + " W=" + wins + " D=" + draws
            + " L=" + losses + " illegal=" + illegal + " strategy_exceptions=" + exceptions + " timeout=" + timeouts
            + " unfinished=" + unfinished + " avg_turns=" + ms(totalTurns * 1_000_000L / games)
            + " bombs=" + bombPlacements + " bomb_kills=" + bombKills + " bomb_self=" + bombSelfDeaths + " bomb_draws=" + bombDraws
            + " decision_ms_p50=" + ms(p50) + " p95=" + ms(p95) + " max=" + ms(max)
            + " win_rate_95ci=" + percent(overallCi[0]) + ".." + percent(overallCi[1]));
        for (int i = 0; i < policyNames.length; i++) {
            int count = results[i][0] + results[i][1] + results[i][2];
            if (count > 0) {
                double[] ci = wilson(results[i][0], count);
                System.out.println("  vs " + policyNames[i] + ": games=" + count
                    + " W=" + results[i][0] + " D=" + results[i][1] + " L=" + results[i][2]
                    + " win_rate_95ci=" + percent(ci[0]) + ".." + percent(ci[1]));
                System.out.println("    candidate loss causes: no_moves=" + lossKinds[i][0]
                    + " blast=" + lossKinds[i][1] + " other=" + lossKinds[i][2]);
            }
        }
    }

    private static Action chooseLeagueAction(TurnState state, int policy, Random random) {
        List<String> legal = state.board.legalMoves(state.pos, state.opp);
        if (legal.isEmpty()) throw new IllegalStateException("league policy called in terminal state");
        if (policy == 0) return Action.move(legal.get(random.nextInt(legal.size())));
        if (policy == 4 && state.hasBomb && state.opp != null) {
            Action bomb = BombTactics.forcedKill(state, System.nanoTime() + 5_000_000L);
            if (bomb != null) return bomb;
        }
        String best = legal.get(0); double bestScore = -Double.MAX_VALUE;
        for (String direction : legal) {
            int[] destination = BoardState.simulateMove(state.pos, direction);
            int area = knownReachable(state, destination);
            int mobility = 0;
            for (String next : BoardState.DIRECTIONS) {
                int[] d = BoardState.delta(next); int r = destination[0] + d[0], c = destination[1] + d[1];
                if (!state.board.inBounds(r, c) && !state.board.isBlocked(r, c)) continue;
                if (!state.board.isBlocked(r, c) && (r != state.pos[0] || c != state.pos[1])
                        && (state.opp == null || r != state.opp[0] || c != state.opp[1])) mobility++;
            }
            double score;
            if (policy == 1) score = 5.0 * mobility + area * 0.1;
            else if (policy == 2) score = area + mobility * 0.2;
            else if (policy == 3 && state.opp != null) {
                int distance = Math.max(Math.abs(destination[0] - state.opp[0]), Math.abs(destination[1] - state.opp[1]));
                score = area * 0.35 - distance * 12.0 + mobility;
            } else if (policy == 4 && state.pickup && !state.hasBomb) {
                int distance = Math.max(Math.abs(destination[0] - 4), Math.abs(destination[1] - 4));
                score = area * 0.25 - distance * 8.0 + mobility;
            } else score = area + mobility;
            if (score > bestScore) { bestScore = score; best = direction; }
        }
        return Action.move(best);
    }

    private static int knownReachable(TurnState state, int[] start) {
        boolean[][] seen = new boolean[9][9]; int[] queue = new int[81];
        int head = 0, tail = 0; queue[tail++] = start[0] * 9 + start[1]; seen[start[0]][start[1]] = true;
        while (head < tail) {
            int cell = queue[head++], r = cell / 9, c = cell % 9;
            for (String direction : BoardState.DIRECTIONS) {
                int[] d = BoardState.delta(direction); int nr = r + d[0], nc = c + d[1];
                if (!state.board.inBounds(nr, nc) || seen[nr][nc] || state.board.isBlocked(nr, nc)
                        || (nr == state.pos[0] && nc == state.pos[1])
                        || (state.opp != null && nr == state.opp[0] && nc == state.opp[1])) continue;
                seen[nr][nc] = true; queue[tail++] = nr * 9 + nc;
            }
        }
        return tail;
    }

    private static double[] wilson(int wins, int games) {
        double z = 1.96, n = games, p = wins / n, z2 = z * z;
        double denominator = 1.0 + z2 / n;
        double center = (p + z2 / (2.0 * n)) / denominator;
        double half = z * Math.sqrt(p * (1.0 - p) / n + z2 / (4.0 * n * n)) / denominator;
        return new double[] {Math.max(0.0, center - half), Math.min(1.0, center + half)};
    }

    private static String percent(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", value * 100.0);
    }

    private static boolean[][] symmetricObstacles(Random rng, int[] a, int[] b) {
        boolean[][] obstacles = new boolean[9][9];
        int pairs = 1 + rng.nextInt(3);
        int made = 0;
        while (made < pairs) {
            int r = rng.nextInt(9), c = rng.nextInt(9), rr = 8 - r, cc = 8 - c;
            if ((r == 4 && c == 4) || (r == a[0] && c == a[1]) || (r == b[0] && c == b[1])
                    || (rr == a[0] && cc == a[1]) || (rr == b[0] && cc == b[1])
                    || obstacles[r][c] || obstacles[rr][cc]) continue;
            obstacles[r][c] = true; obstacles[rr][cc] = true; made++;
        }
        return obstacles;
    }

    private static Sim.State state(int turn, int[] a, int[] b, int pickupTurn) {
        return new Sim.State(turn, a, b, new boolean[9][9], pickupTurn);
    }

    private static long percentile(long[] sorted, double p) {
        if (sorted.length == 0) return 0;
        return sorted[Math.min(sorted.length - 1, (int) Math.ceil(p * sorted.length) - 1)];
    }

    private static String ms(long nanos) { return String.format(java.util.Locale.ROOT, "%.3f", nanos / 1_000_000.0); }

    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError("Failed: " + label);
    }

    private static void eq(Object expected, Object actual, String label) {
        checks++;
        if (expected instanceof int[] && actual instanceof int[]) {
            if (!Arrays.equals((int[]) expected, (int[]) actual)) throw new AssertionError("Failed: " + label);
        } else if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("Failed: " + label + " expected=" + expected + " actual=" + actual);
        }
    }
}
