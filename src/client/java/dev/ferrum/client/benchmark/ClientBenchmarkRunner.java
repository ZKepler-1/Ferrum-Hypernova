package dev.ferrum.client.benchmark;

import dev.ferrum.core.FerrumKernel;
import dev.ferrum.memory.FerrumMemoryStats;
import dev.ferrum.profiler.LatencyStats;
import dev.ferrum.profiler.MemoryTelemetry;
import dev.ferrum.profiler.PulseEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;

/**
 * Reproducible automated client benchmark harness activated by -Dferrum.autoClientBench=<label>.
 * Supports:
 *   -Dferrum.benchWorld=<saveFolder>   (default: ferrum_bench)
 *   -Dferrum.benchScenario=sweep|flight (default: sweep)
 *   -Dferrum.benchWarmupSec=<seconds>  (default: 15)
 *   -Dferrum.benchMeasureSec=<seconds> (default: 45)
 *
 * Explicitly signals FramerateLimitTracker.onInputReceived() every frame to prevent
 * Minecraft 26.3's AFK frame-rate cap (10/30 FPS) from contaminating scripted runs.
 */
public final class ClientBenchmarkRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/ClientBench");
    private static final String BENCH_LABEL = readOption("ferrum.autoClientBench", "FERRUM_AUTO_CLIENT_BENCH", "");
    private static final String WORLD_NAME = readOption("ferrum.benchWorld", "FERRUM_BENCH_WORLD", "ferrum_bench");
    private static final String SCENARIO = readOption("ferrum.benchScenario", "FERRUM_BENCH_SCENARIO", "sweep").toLowerCase(Locale.ROOT);
    private static final String SCREENSHOT_NAME = readOption("ferrum.benchScreenshot", "FERRUM_BENCH_SCREENSHOT", "");
    private static final long WARMUP_NANOS = Long.parseLong(readOption("ferrum.benchWarmupSec", "FERRUM_BENCH_WARMUP_SEC", "15")) * 1_000_000_000L;
    private static final long MEASURE_NANOS = Long.parseLong(readOption("ferrum.benchMeasureSec", "FERRUM_BENCH_MEASURE_SEC", "45")) * 1_000_000_000L;
    private static final int MAX_FRAMES = 131_072;

    private static boolean worldOpenRequested = false;
    private static boolean playerPositioned = false;
    private static int titleFrames = 0;
    private static long inWorldStartNanos = 0L;
    private static long measureStartNanos = 0L;
    private static long sectionsAtMeasureStart = 0L;
    private static MemoryTelemetry memAtMeasureStart = null;
    private static final long[] frameSamples = new long[MAX_FRAMES];
    private static int frameCount = 0;
    private static long lastServerMoveTick = -1L;
    private static boolean screenshotTaken = false;
    private static boolean finished = false;

    private ClientBenchmarkRunner() {}

    public static boolean isEnabled() {
        return !BENCH_LABEL.isEmpty();
    }

    public static void onFrameEnd(Minecraft mc, long frameIntervalNanos) {
        if (!isEnabled() || finished) {
            return;
        }
        // Prevent MC 26.3 AFK throttling during unattended scripted benchmarks.
        mc.getFramerateLimitTracker().onInputReceived();

        if (mc.level == null) {
            titleFrames++;
            if (!worldOpenRequested && titleFrames >= 20) {
                worldOpenRequested = true;
                LOGGER.info("[Ferrum/ClientBench] Opening world '{}' (label='{}', scenario='{}', warmup={}s, measure={}s)",
                        WORLD_NAME, BENCH_LABEL, SCENARIO, WARMUP_NANOS / 1_000_000_000L, MEASURE_NANOS / 1_000_000_000L);
                mc.execute(() -> mc.createWorldOpenFlows().openWorld(WORLD_NAME, () -> {}));
            }
            return;
        }

        if (mc.player == null) {
            return;
        }

        long now = System.nanoTime();
        if (!playerPositioned) {
            playerPositioned = true;
            inWorldStartNanos = now;
            positionPlayerOnServer(mc, 0.5, 118.0, 0.5, 0.0f, 12.0f);
            return;
        }

        long sinceJoin = now - inWorldStartNanos;
        if (sinceJoin < WARMUP_NANOS) {
            // Gentle pan during warmup so nearby chunk buffers and shaders compile consistently.
            double wSec = sinceJoin * 1e-9;
            mc.player.setYRot((float) ((wSec * 24.0) % 360.0));
            mc.player.setXRot(12.0f);
            return;
        }

        if (measureStartNanos == 0L) {
            measureStartNanos = now;
            PulseEngine pulse = FerrumKernel.pulseOrNull();
            if (pulse != null) {
                pulse.resetWindow();
                sectionsAtMeasureStart = pulse.totalSectionCompiles();
            }
            memAtMeasureStart = MemoryTelemetry.capture();
            LOGGER.info("[Ferrum/ClientBench] Warmup complete for '{}' — measuring {}s ({})",
                    BENCH_LABEL, MEASURE_NANOS / 1_000_000_000L, SCENARIO);
            return;
        }

        long elapsed = now - measureStartNanos;
        if (elapsed < MEASURE_NANOS && frameCount < MAX_FRAMES) {
            double sec = elapsed * 1e-9;
            if ("elytra".equals(SCENARIO)) {
                // High-speed rocket-boosted Elytra cruise (~33.5 m/s) forcing relentless fresh chunk generation + meshing.
                double targetX = 0.5 + sec * 33.5;
                double targetZ = 0.5 + Math.sin(sec * 0.18) * 32.0;
                double targetY = 128.0 + Math.sin(sec * 0.35) * 6.0;
                float yaw = (float) (-90.0 + Math.cos(sec * 0.18) * 10.0);
                float pitch = 16.0f;
                long tickBucket = elapsed / 50_000_000L; // update server position at 20 Hz
                if (tickBucket != lastServerMoveTick) {
                    lastServerMoveTick = tickBucket;
                    positionPlayerOnServer(mc, targetX, targetY, targetZ, yaw, pitch);
                }
                mc.player.setYRot(yaw);
                mc.player.setXRot(pitch);
            } else if ("flight".equals(SCENARIO)) {
                // Continuous straight-and-sinusoidal flight forcing live chunk streaming + section compilation.
                double targetX = 0.5 + sec * 24.0;
                double targetZ = 0.5 + Math.sin(sec * 0.25) * 48.0;
                double targetY = 118.0;
                float yaw = (float) (-90.0 + Math.cos(sec * 0.25) * 18.0);
                float pitch = 14.0f;
                long tickBucket = elapsed / 50_000_000L; // update server position at 20 Hz
                if (tickBucket != lastServerMoveTick) {
                    lastServerMoveTick = tickBucket;
                    positionPlayerOnServer(mc, targetX, targetY, targetZ, yaw, pitch);
                }
                mc.player.setYRot(yaw);
                mc.player.setXRot(pitch);
            } else {
                // Deterministic 360-degree camera sweep at fixed spawn overlook.
                mc.player.setYRot((float) ((sec * 24.0) % 360.0));
                mc.player.setXRot((float) (10.0 + Math.sin(sec * 0.6) * 18.0));
            }
            if (!screenshotTaken && !SCREENSHOT_NAME.isEmpty() && sec >= 5.0) {
                screenshotTaken = true;
                String fileName = SCREENSHOT_NAME.endsWith(".png") ? SCREENSHOT_NAME : (SCREENSHOT_NAME + ".png");
                Screenshot.grab(mc.gameDirectory, fileName, mc.gameRenderer.mainRenderTarget(), 1,
                        msg -> LOGGER.info("[Ferrum/ClientBench] Captured visual QA screenshot: {}", msg.getString()));
            }
            if (frameIntervalNanos > 0L) {
                frameSamples[frameCount++] = frameIntervalNanos;
            }
            return;
        }

        finished = true;
        exportAndExit(mc, elapsed);
    }

    private static void positionPlayerOnServer(Minecraft mc, double x, double y, double z, float yaw, float pitch) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) {
            return;
        }
        server.execute(() -> {
            for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
                if (sp.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                    sp.setGameMode(GameType.SPECTATOR);
                }
                sp.setPos(x, y, z);
                sp.setYRot(yaw);
                sp.setXRot(pitch);
                sp.connection.teleport(x, y, z, yaw, pitch);
            }
        });
    }

    private static void exportAndExit(Minecraft mc, long measuredElapsedNanos) {
        long[] samples = Arrays.copyOf(frameSamples, frameCount);
        LatencyStats stats = LatencyStats.fromNanos(samples);
        FerrumKernel kernel = FerrumKernel.getOrNull();
        PulseEngine.Snapshot snap = kernel != null ? kernel.pulse().captureSnapshot() : null;
        MemoryTelemetry endMem = MemoryTelemetry.capture();
        double elapsedSec = Math.max(0.001, measuredElapsedNanos * 1e-9);
        double sessionFps = frameCount / elapsedSec;

        long sectionsCompiled = snap != null ? Math.max(0L, snap.totalSectionCompiles() - sectionsAtMeasureStart) : 0L;
        long gcCountDelta = memAtMeasureStart != null ? (endMem.gcCount() - memAtMeasureStart.gcCount()) : 0L;
        long gcTimeDelta = memAtMeasureStart != null ? (endMem.gcTimeMs() - memAtMeasureStart.gcTimeMs()) : 0L;
        double allocMiBPerSec = (memAtMeasureStart != null
                && memAtMeasureStart.totalAllocatedBytes() >= 0
                && endMem.totalAllocatedBytes() >= 0)
                ? ((endMem.totalAllocatedBytes() - memAtMeasureStart.totalAllocatedBytes()) / (1024.0 * 1024.0)) / elapsedSec
                : -1.0;

        double msptAvg = snap != null ? snap.tickStats().averageMs() : 0.0;
        double msptP95 = snap != null ? snap.tickStats().p95Ms() : 0.0;
        double secAvgMs = snap != null ? snap.sectionCompileStats().averageMs() : 0.0;
        double secP95Ms = snap != null ? snap.sectionCompileStats().p95Ms() : 0.0;
        boolean passthrough = kernel != null && kernel.isPassthrough();
        int renderDist = mc.options.renderDistance().get();
        int simDist = mc.options.simulationDistance().get();
        String throttle = String.valueOf(mc.getFramerateLimitTracker().getThrottleReason());
        int clientLoadedChunks = mc.level != null ? mc.level.getChunkSource().getLoadedChunksCount() : 0;
        MinecraftServer srv = mc.getSingleplayerServer();
        int serverLoadedChunks = (srv != null && srv.overworld() != null)
                ? srv.overworld().getChunkSource().getLoadedChunksCount() : 0;
        long cowShares = FerrumMemoryStats.cowShares();
        long cowDetaches = FerrumMemoryStats.cowDetaches();

        String summary = String.format(Locale.ROOT,
                "[Ferrum ClientBench:%s | %s | passthrough=%s | rd=%d sim=%d | throttle=%s] " +
                        "Frames=%d (%.1fs) | SessionFPS=%.1f | AvgFPS=%.1f | MedFPS=%.1f | 1%%Low=%.1f | 0.1%%Low=%.1f | " +
                        "AvgMs=%.2f | MedMs=%.2f | P95=%.2f | P99=%.2f | Std=%.2f | " +
                        "MSPT=%.2f (p95=%.2f) | SecCompiled=%d (avg=%.2fms p95=%.2fms) | " +
                        "Chunks=%d/%d | CoW=%d/%d | Heap=%d MiB | Direct=%d MiB | Alloc=%.1f MiB/s | GC=+%d (+%dms)",
                BENCH_LABEL, SCENARIO, passthrough, renderDist, simDist, throttle,
                frameCount, elapsedSec, sessionFps, stats.averageFps(), stats.medianFps(),
                stats.onePercentLowFps(), stats.pointOnePercentLowFps(),
                stats.averageMs(), stats.medianMs(), stats.p95Ms(), stats.p99Ms(), stats.stdDevMs(),
                msptAvg, msptP95, sectionsCompiled, secAvgMs, secP95Ms,
                clientLoadedChunks, serverLoadedChunks, cowShares, cowDetaches,
                endMem.heapUsedMiB(), endMem.directUsedMiB(), allocMiBPerSec, gcCountDelta, gcTimeDelta);
        LOGGER.info("{}", summary);
        if (kernel != null && !kernel.isPassthrough()) {
            LOGGER.info("[Ferrum/Adaptive] ClientBench summary: {}", kernel.adaptive().summary());
        }

        try {
            Path reportsDir = mc.gameDirectory.toPath().resolve("reports");
            Files.createDirectories(reportsDir);
            String stamp = String.valueOf(System.currentTimeMillis());

            String json = String.format(Locale.ROOT,
                    "{\n" +
                            "  \"label\": \"%s\",\n" +
                            "  \"timestamp\": \"%s\",\n" +
                            "  \"world\": \"%s\",\n" +
                            "  \"scenario\": \"%s\",\n" +
                            "  \"passthrough\": %s,\n" +
                            "  \"renderDistance\": %d,\n" +
                            "  \"simulationDistance\": %d,\n" +
                            "  \"windowWidth\": %d,\n" +
                            "  \"windowHeight\": %d,\n" +
                            "  \"throttleReason\": \"%s\",\n" +
                            "  \"detectedMods\": \"%s\",\n" +
                            "  \"frames\": %d,\n" +
                            "  \"elapsedSec\": %.3f,\n" +
                            "  \"sessionFps\": %.3f,\n" +
                            "  \"avgFps\": %.3f,\n" +
                            "  \"medianFps\": %.3f,\n" +
                            "  \"onePercentLowFps\": %.3f,\n" +
                            "  \"pointOnePercentLowFps\": %.3f,\n" +
                            "  \"avgMs\": %.4f,\n" +
                            "  \"medianMs\": %.4f,\n" +
                            "  \"p95Ms\": %.4f,\n" +
                            "  \"p99Ms\": %.4f,\n" +
                            "  \"minMs\": %.4f,\n" +
                            "  \"maxMs\": %.4f,\n" +
                            "  \"stdDevMs\": %.4f,\n" +
                            "  \"msptAvg\": %.3f,\n" +
                            "  \"msptP95\": %.3f,\n" +
                            "  \"sectionsCompiled\": %d,\n" +
                            "  \"sectionCompileAvgMs\": %.4f,\n" +
                            "  \"sectionCompileP95Ms\": %.4f,\n" +
                            "  \"clientLoadedChunks\": %d,\n" +
                            "  \"serverLoadedChunks\": %d,\n" +
                            "  \"cowShares\": %d,\n" +
                            "  \"cowDetaches\": %d,\n" +
                            "  \"heapUsedMiB\": %d,\n" +
                            "  \"directUsedMiB\": %d,\n" +
                            "  \"allocMiBPerSec\": %.2f,\n" +
                            "  \"gcCountDelta\": %d,\n" +
                            "  \"gcTimeDeltaMs\": %d,\n" +
                            "  \"processCpuLoad\": %.4f\n" +
                            "}\n",
                    BENCH_LABEL, Instant.now(), WORLD_NAME, SCENARIO, passthrough,
                    renderDist, simDist, mc.getWindow().getWidth(), mc.getWindow().getHeight(),
                    throttle,
                    kernel != null ? kernel.compatibility().detectedMods().toString() : "{}",
                    frameCount, elapsedSec, sessionFps,
                    stats.averageFps(), stats.medianFps(), stats.onePercentLowFps(), stats.pointOnePercentLowFps(),
                    stats.averageMs(), stats.medianMs(), stats.p95Ms(), stats.p99Ms(),
                    stats.minMs(), stats.maxMs(), stats.stdDevMs(),
                    msptAvg, msptP95, sectionsCompiled, secAvgMs, secP95Ms,
                    clientLoadedChunks, serverLoadedChunks, cowShares, cowDetaches,
                    endMem.heapUsedMiB(), endMem.directUsedMiB(), allocMiBPerSec,
                    gcCountDelta, gcTimeDelta, endMem.processCpuLoad());
            Files.writeString(reportsDir.resolve("client_bench_" + BENCH_LABEL + "_" + stamp + ".json"),
                    json, StandardCharsets.UTF_8);

            StringBuilder csv = new StringBuilder(frameCount * 12 + 32);
            csv.append("frame,intervalNs,intervalMs\n");
            for (int i = 0; i < frameCount; i++) {
                csv.append(i).append(',').append(samples[i]).append(',')
                        .append(String.format(Locale.ROOT, "%.4f", samples[i] * 1e-6)).append('\n');
            }
            Files.writeString(reportsDir.resolve("client_frames_" + BENCH_LABEL + "_" + stamp + ".csv"),
                    csv.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("[Ferrum/ClientBench] Failed to export benchmark results: {}", e.getMessage());
        }

        mc.execute(mc::stop);
    }

    private static String readOption(String sysProp, String envKey, String def) {
        String p = System.getProperty(sysProp);
        if (p != null && !p.isBlank()) return p.trim();
        String e = System.getenv(envKey);
        if (e != null && !e.isBlank()) return e.trim();
        return def;
    }
}
