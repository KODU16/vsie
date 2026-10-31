package com.kodu16.vsie.foundation;

import com.kodu16.vsie.foundation.projectile.TerrainCollisionCache;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;

/** Bounded, automatic slow-tick evidence; observations never change gameplay or load extra chunks. */
public final class ServerPerformanceDiagnostics {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("aeroie.performanceDiagnostics", "true"));
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final long WINDOW = TimeUnit.SECONDS.toNanos(10);
    private static volatile Session active;

    private ServerPerformanceDiagnostics() { }

    /** Called at the actual Minecraft tick boundary, including other mods' pre/post tick handlers. */
    public static void begin(MinecraftServer server) {
        if (!ENABLED) return;
        Session session = active;
        if (session == null || session.server != server) {
            if (session != null) session.sampler.shutdownNow();
            session = new Session(server, Thread.currentThread());
            active = session;
            LOG.info("[AeroIE Perf] enabled version=1.1.10 slowWindow=10s sampleInterval=50ms stackDepth=36");
        }
        session.cpuStart = cpuTime();
        session.tickStart = System.nanoTime();
        session.tickOpen = true;
    }

    public static void end(MinecraftServer server) {
        Session session = active;
        if (session == null || session.server != server || !session.tickOpen) return;
        long now = System.nanoTime();
        session.tickOpen = false;
        long elapsed = now - session.tickStart;
        session.tickEnd = now;
        session.ticks++;
        session.tickTotal += elapsed;
        session.tickMax = Math.max(session.tickMax, elapsed);
        if (elapsed > 50_000_000) session.over50++;
        if (elapsed > 100_000_000) session.over100++;
        if (elapsed > 500_000_000) session.over500++;
        long cpu = cpuTime();
        if (cpu >= 0 && session.cpuStart >= 0) {
            session.cpuTotal += Math.max(0, cpu - session.cpuStart);
            session.cpuTicks++;
        }
        if (now - session.windowStart >= WINDOW) session.report(now);
    }

    private static long cpuTime() {
        return THREADS.isCurrentThreadCpuTimeSupported() && THREADS.isThreadCpuTimeEnabled()
                ? THREADS.getCurrentThreadCpuTime() : -1;
    }

    public static long start() { return ENABLED ? System.nanoTime() : 0; }
    /** Count the exact movement-induced load path without emitting one log per projectile step. */
    public static void noteCbcMovementMiss() {
        Session session = active;
        if (session != null) session.cbcMovementMisses.increment();
    }

    /** Per-system wall time is nested within world/tick time and must not be added to it. */
    public static void record(MinecraftServer server, String section, long started) {
        Session session = active;
        if (started == 0 || session == null || session.server != server) return;
        session.add("vsie/" + section, System.nanoTime() - started, null, null, -1);
    }

    public static void record(ServerLevel level, String section, long started, BlockPos pos, int count) {
        Session session = active;
        if (started == 0 || session == null || session.server != level.getServer()) return;
        session.add("vsie/" + section, System.nanoTime() - started, level, pos, count);
    }

    public static void beforeLevel(LevelTickEvent.Pre event) {
        Session session = active;
        if (session != null && event.getLevel() instanceof ServerLevel level && session.server == level.getServer())
            session.levelStarts.put(level, System.nanoTime());
    }

    public static void afterLevel(LevelTickEvent.Post event) {
        Session session = active;
        if (session == null || !(event.getLevel() instanceof ServerLevel level) || session.server != level.getServer()) return;
        Long start = session.levelStarts.remove(level);
        if (start != null) session.add("world/" + level.dimension().location(), System.nanoTime() - start, null, null, -1);
    }

    public static void stopped(ServerStoppedEvent event) {
        Session session = active;
        if (session == null || session.server != event.getServer()) return;
        active = null;
        session.tickOpen = false;
        session.sampler.shutdownNow();
    }

    private static final class Stat {
        long calls, total, max;
        String detail = "";
    }

    private static final class Session {
        final MinecraftServer server;
        final Thread serverThread;
        final ScheduledExecutorService sampler;
        final Map<ServerLevel, Long> levelStarts = new IdentityHashMap<>();
        final Map<String, Stat> phases = new LinkedHashMap<>();
        final Map<String, Integer> samples = new LinkedHashMap<>();
        final LongAdder cbcMovementMisses = new LongAdder();
        volatile long tickStart;
        volatile long tickEnd;
        volatile boolean tickOpen;
        long windowStart = System.nanoTime(), lastStall, lastOutsideSample, cpuStart, cpuTotal, cpuTicks;
        long ticks, tickTotal, tickMax, over50, over100, over500;
        long gcStart = gcMillis();
        boolean samplerFailed;

        Session(MinecraftServer server, Thread thread) {
            this.server = server;
            this.serverThread = thread;
            sampler = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread worker = new Thread(runnable, "AeroIE slow tick sampler");
                worker.setDaemon(true);
                return worker;
            });
            sampler.scheduleWithFixedDelay(this::sample, 50, 50, TimeUnit.MILLISECONDS);
        }

        void add(String section, long elapsed, ServerLevel level, BlockPos pos, int count) {
            Stat stat = phases.computeIfAbsent(section, ignored -> new Stat());
            stat.calls++;
            stat.total += elapsed;
            if (elapsed > stat.max) {
                stat.max = elapsed;
                stat.detail = level == null ? "" : " dimension=" + level.dimension().location()
                        + " core=" + pos.toShortString() + " obstacles=" + count;
            }
        }

        /** Include active work between ticks while rejecting ordinary idle pacing and paused-server parking. */
        void sample() {
            boolean inTick = tickOpen;
            long start = inTick ? tickStart : tickEnd, now = System.nanoTime();
            if (start == 0 || now - start < (inTick ? 40_000_000 : 100_000_000) || !serverThread.isAlive()) return;
            if (!inTick) {
                if (now - lastOutsideSample < 200_000_000) return;
                lastOutsideSample = now;
            }
            try {
                ThreadInfo info = THREADS.getThreadInfo(serverThread.threadId(), 36);
                if (info == null || tickOpen != inTick || (inTick ? tickStart : tickEnd) != start) return;
                if (!inTick && info.getThreadState() != Thread.State.RUNNABLE) {
                    boolean waitingOnWork = false;
                    for (StackTraceElement frame : info.getStackTrace())
                        if (frame.getClassName().contains("CompletableFuture")
                                || frame.getClassName().contains("sable") || frame.getClassName().contains("aeronautics"))
                            waitingOnWork = true;
                    if (!waitingOnWork) return;
                }
                StringBuilder stack = new StringBuilder("phase=").append(inTick ? "tick" : "between_ticks")
                        .append(" state=").append(info.getThreadState());
                for (StackTraceElement frame : info.getStackTrace()) stack.append("\n    at ").append(frame);
                String trace = stack.toString();
                synchronized (samples) {
                    if (samples.size() < 64 || samples.containsKey(trace)) samples.merge(trace, 1, Integer::sum);
                }
                if (now - start >= 2_000_000_000L && now - lastStall >= WINDOW) {
                    lastStall = now;
                    LOG.warn("[AeroIE Perf] STALL elapsedMs={} {}", ms(now - start), trace);
                    logChunkRequesters();
                }
            } catch (RuntimeException exception) {
                if (!samplerFailed) LOG.warn("[AeroIE Perf] sampler unavailable", exception);
                samplerFailed = true;
            }
        }

        /** A queued main-thread chunk task hides its original caller; capture waiting requesters only on a long stall. */
        void logChunkRequesters() {
            int reported = 0;
            for (ThreadInfo info : THREADS.dumpAllThreads(false, false, 36)) {
                if (info == null || info.getThreadId() == serverThread.threadId()) continue;
                boolean requestingChunk = false;
                for (StackTraceElement frame : info.getStackTrace())
                    if (frame.getClassName().equals("net.minecraft.server.level.ServerChunkCache")
                            && frame.getMethodName().equals("getChunk")) requestingChunk = true;
                if (!requestingChunk) continue;
                StringBuilder trace = new StringBuilder();
                for (StackTraceElement frame : info.getStackTrace()) trace.append("\n    at ").append(frame);
                LOG.warn("[AeroIE Perf] CHUNK_REQUESTER thread={} state={}{}", info.getThreadName(), info.getThreadState(), trace);
                if (++reported >= 3) break;
            }
        }

        void report(long now) {
            var stacks = new ArrayList<Map.Entry<String, Integer>>();
            synchronized (samples) {
                for (var entry : samples.entrySet()) stacks.add(Map.entry(entry.getKey(), entry.getValue()));
                samples.clear();
            }
            long gc = gcMillis();
            // Periodic healthy baselines distinguish a slow renderer/physics thread from a slow Minecraft tick.
            if (over50 > 0 || ticks > 0) {
                Runtime runtime = Runtime.getRuntime();
                LOG.info("[AeroIE Perf] WINDOW seconds={} ticks={} meanMs={} maxMs={} over50={} over100={} over500={} meanCpuMs={} gcMs={} heapMiB={}/{}",
                        ms(now - windowStart) / 1000, ticks, ms(tickTotal) / Math.max(1, ticks), ms(tickMax),
                        over50, over100, over500, cpuTicks == 0 ? -1 : ms(cpuTotal) / cpuTicks,
                        Math.max(0, gc - gcStart), (runtime.totalMemory() - runtime.freeMemory()) / 1048576, runtime.maxMemory() / 1048576);
                phases.entrySet().stream().sorted(Comparator.comparingLong((Map.Entry<String, Stat> entry) -> entry.getValue().total).reversed())
                        .limit(8).forEach(entry -> {
                            Stat stat = entry.getValue();
                            LOG.warn("[AeroIE Perf] PHASE name={} calls={} totalMs={} meanMs={} maxMs={}{}",
                                    entry.getKey(), stat.calls, ms(stat.total), ms(stat.total) / Math.max(1, stat.calls), ms(stat.max), stat.detail);
                        });
                LOG.info("[AeroIE Perf] CACHE {}", TerrainCollisionCache.diagnosticState(server));
                LOG.info("[AeroIE Perf] CBC movementChunkLoadsAvoidedTotal={} observedTicksPerSecond={}",
                        cbcMovementMisses.sum(), ticks * 1_000_000_000.0 / Math.max(1, now - windowStart));
                // Loaded counts are read directly; diagnostics never enumerate or request new chunks.
                for (ServerLevel level : server.getAllLevels()) {
                    int chunks = level.getChunkSource().getLoadedChunksCount();
                    if (chunks > 0 || !level.players().isEmpty())
                        LOG.warn("[AeroIE Perf] WORLD dimension={} chunks={} forced={} players={} serverTPS={} physicsTPS={}",
                                level.dimension().location(), chunks, level.getForcedChunks().size(), level.players().size(),
                                com.kodu16.vsie.content.screen.server.ServerInfoGetter.getServerTPS(level),
                                com.kodu16.vsie.content.screen.server.ServerInfoGetter.getServerPhysTPS(level));
                }
                stacks.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
                for (int index = 0; index < Math.min(2, stacks.size()); index++) {
                    var entry = stacks.get(index);
                    LOG.warn("[AeroIE Perf] STACK rank={} samples={} {}", index + 1, entry.getValue(), entry.getKey());
                }
            }
            windowStart = now;
            gcStart = gc;
            ticks = tickTotal = tickMax = over50 = over100 = over500 = cpuTotal = cpuTicks = 0;
            phases.clear();
        }
    }

    private static double ms(long nanos) { return Math.round(nanos / 1000.0) / 1000.0; }

    private static long gcMillis() {
        long value = 0;
        for (var collector : ManagementFactory.getGarbageCollectorMXBeans())
            if (collector.getCollectionTime() >= 0) value += collector.getCollectionTime();
        return value;
    }
}
