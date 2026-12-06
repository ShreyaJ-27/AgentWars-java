package client;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-process agent-only computational cost profiler for AgentWars Java agents.
 *
 * <p>Measures ONLY {@code Play.setupMatch}, {@code Play.onTurn}, and {@code Play.onMatchEnd}
 * using {@link ThreadMXBean} CPU time and thread-allocated bytes — excluding JVM startup,
 * WebSocket I/O, and background OS tasks.
 */
public final class Profile {

    private record MatchStats(
        int matchIndex,
        String winner,
        String reason,
        int turns,
        double totalCpuMs,
        double totalWallMs,
        List<Double> turnCpuMs,
        List<Double> turnWallMs,
        double allocatedKb
    ) {}

    public static void main(String[] args) throws Exception {
        String serverUrl = env("SERVER_URL", "ws://localhost:8080/ws/agent");
        int matches = 5;
        for (int i = 0; i < args.length; i++) {
            if ("--server".equals(args[i]) && i + 1 < args.length) serverUrl = args[++i];
            else if ("--matches".equals(args[i]) && i + 1 < args.length) {
                matches = Math.max(1, Integer.parseInt(args[++i]));
            }
        }

        Class<?> playClass = Class.forName("Play");
        Method setupMethod = playClass.getMethod("setupMatch", StartInfo.class, Map.class);
        Method turnMethod = playClass.getMethod("onTurn", TurnState.class, Object.class, Map.class);
        Method endMethod = playClass.getMethod("onMatchEnd", EndInfo.class, Object.class, Map.class);

        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (bean.isThreadCpuTimeSupported() && !bean.isThreadCpuTimeEnabled()) {
            bean.setThreadCpuTimeEnabled(true);
        }

        System.out.println("\nAgentWars Agent-Only Computational Cost Report (Java SDK)");
        System.out.println("Server  : " + serverUrl);
        System.out.println("Matches : " + matches + " | Scope: setupMatch + onTurn + onMatchEnd ONLY\n");

        Map<String, Object> tournamentState = new LinkedHashMap<>();
        List<MatchStats> results = new ArrayList<>();
        for (int i = 0; i < matches; i++) {
            results.add(runOne(i + 1, serverUrl, bean, setupMethod, turnMethod, endMethod, tournamentState));
        }

        System.out.println("=== Per-Match Agent-Only Breakdown ===");
        List<String[]> perMatchRows = new ArrayList<>();
        for (MatchStats r : results) {
            double[] tc = stats(r.turnCpuMs);
            perMatchRows.add(new String[] {
                String.valueOf(r.matchIndex),
                r.winner,
                r.reason,
                String.valueOf(r.turns),
                String.format("%.3f", r.totalCpuMs),
                String.format("%.3f", r.totalWallMs),
                String.format("%.3f", tc[2]),
                String.format("%.3f", tc[4]),
                String.format("%.1f", r.allocatedKb),
            });
        }
        printTable(
            new String[] { "Match", "Winner", "Reason", "Turns", "Total CPU (ms)", "Total Wall (ms)", "Avg Turn CPU (ms)", "Peak Turn CPU (ms)", "Heap Alloc (KB)" },
            perMatchRows
        );

        List<Double> allTurnCpu = new ArrayList<>();
        List<Double> allTurnWall = new ArrayList<>();
        List<Double> matchCpu = new ArrayList<>();
        List<Double> allocs = new ArrayList<>();
        List<Double> turns = new ArrayList<>();
        for (MatchStats r : results) {
            allTurnCpu.addAll(r.turnCpuMs);
            allTurnWall.addAll(r.turnWallMs);
            matchCpu.add(r.totalCpuMs);
            allocs.add(r.allocatedKb);
            turns.add((double) r.turns);
        }

        System.out.println("\n=== Agent-Only Aggregate Summary ===");
        printTable(
            new String[] { "Metric", "Low", "Median", "Avg", "p95", "High" },
            List.of(
                statRow("Per-Turn CPU Time (ms)", stats(allTurnCpu), 3),
                statRow("Per-Turn Wall Time (ms)", stats(allTurnWall), 3),
                statRow("Total Agent CPU per match (ms)", stats(matchCpu), 3),
                statRow("Agent Heap Allocated / match (KB)", stats(allocs), 1),
                statRow("Turns per match", stats(turns), 0)
            )
        );
    }

    private static MatchStats runOne(
        int idx,
        String serverUrl,
        ThreadMXBean bean,
        Method setupMethod,
        Method turnMethod,
        Method endMethod,
        Map<String, Object> tournamentState
    ) {
        List<Double> turnCpuMs = new ArrayList<>();
        List<Double> turnWallMs = new ArrayList<>();
        double[] setupEndCpuMs = { 0.0 };
        long[] totalAllocBytes = { 0L };
        String[] outcome = { "-", "-" };
        int[] endTurn = { 0 };

        AgentClient.run(serverUrl, "practice", "ProfiledJavaAgent", "", 0, new AgentClient.AgentHandler() {
            @Override
            public Object setupMatch(StartInfo start, Map<String, Object> ts) {
                long a0 = currentThreadAllocBytes();
                long c0 = bean.getCurrentThreadCpuTime();
                try {
                    return setupMethod.invoke(null, start, tournamentState);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    setupEndCpuMs[0] += (bean.getCurrentThreadCpuTime() - c0) / 1_000_000.0;
                    totalAllocBytes[0] += Math.max(0L, currentThreadAllocBytes() - a0);
                }
            }

            @Override
            public Action onTurn(TurnState state, Object matchState, Map<String, Object> ts) {
                long a0 = currentThreadAllocBytes();
                long c0 = bean.getCurrentThreadCpuTime();
                long w0 = System.nanoTime();
                try {
                    return (Action) turnMethod.invoke(null, state, matchState, tournamentState);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    turnWallMs.add((System.nanoTime() - w0) / 1_000_000.0);
                    turnCpuMs.add((bean.getCurrentThreadCpuTime() - c0) / 1_000_000.0);
                    totalAllocBytes[0] += Math.max(0L, currentThreadAllocBytes() - a0);
                }
            }

            @Override
            public void onMatchEnd(EndInfo end, Object matchState, Map<String, Object> ts) {
                long a0 = currentThreadAllocBytes();
                long c0 = bean.getCurrentThreadCpuTime();
                try {
                    endMethod.invoke(null, end, matchState, tournamentState);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    setupEndCpuMs[0] += (bean.getCurrentThreadCpuTime() - c0) / 1_000_000.0;
                    totalAllocBytes[0] += Math.max(0L, currentThreadAllocBytes() - a0);
                    outcome[0] = end.winner != null ? end.winner : "DRAW";
                    outcome[1] = end.reason;
                    endTurn[0] = end.t;
                }
            }
        });

        double totalCpu = setupEndCpuMs[0];
        for (double v : turnCpuMs) totalCpu += v;
        double totalWall = 0;
        for (double v : turnWallMs) totalWall += v;
        return new MatchStats(idx, outcome[0], outcome[1], endTurn[0], totalCpu, totalWall, turnCpuMs, turnWallMs, totalAllocBytes[0] / 1024.0);
    }

    private static long currentThreadAllocBytes() {
        ThreadMXBean b = ManagementFactory.getThreadMXBean();
        if (b instanceof com.sun.management.ThreadMXBean sunBean && sunBean.isThreadAllocatedMemorySupported()) {
            return sunBean.getCurrentThreadAllocatedBytes();
        }
        return 0L;
    }

    private static double[] stats(List<Double> values) {
        if (values.isEmpty()) return new double[] { 0, 0, 0, 0, 0 };
        List<Double> s = new ArrayList<>(values);
        Collections.sort(s);
        int n = s.size();
        double sum = 0;
        for (double v : s) sum += v;
        double median = (n % 2 == 0) ? (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0 : s.get(n / 2);
        double p95 = s.get(Math.min(n - 1, (int) (n * 0.95)));
        return new double[] { s.get(0), median, sum / n, p95, s.get(n - 1) };
    }

    private static String[] statRow(String label, double[] st, int dec) {
        String f = "%." + dec + "f";
        return new String[] { label, String.format(f, st[0]), String.format(f, st[1]), String.format(f, st[2]), String.format(f, st[3]), String.format(f, st[4]) };
    }

    private static void printTable(String[] headers, List<String[]> rows) {
        int[] widths = new int[headers.length];
        for (int i = 0; i < headers.length; i++) widths[i] = headers[i].length();
        for (String[] row : rows) {
            for (int i = 0; i < row.length; i++) widths[i] = Math.max(widths[i], row[i].length());
        }
        StringBuilder sep = new StringBuilder("+-");
        for (int i = 0; i < widths.length; i++) {
            sep.append("-".repeat(widths[i])).append(i == widths.length - 1 ? "-+" : "-+-");
        }
        System.out.println(sep);
        printRow(headers, widths);
        System.out.println(sep);
        for (String[] r : rows) printRow(r, widths);
        System.out.println(sep);
    }

    private static void printRow(String[] row, int[] widths) {
        StringBuilder sb = new StringBuilder("| ");
        for (int i = 0; i < row.length; i++) {
            sb.append(row[i]).append(" ".repeat(widths[i] - row[i].length()));
            sb.append(i == row.length - 1 ? " |" : " | ");
        }
        System.out.println(sb);
    }

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return (v != null && !v.isBlank()) ? v : fallback;
    }
}
