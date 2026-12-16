package dev.ferrum.client.hud;

import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.PulseEngine;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Arrays;

/**
 * Optional zero-allocation top-left "Ferrum Pulse Pill" mini-HUD with a real-time 48-frame
 * frametime sparkline.
 *
 * <p>Cost model:
 * <ul>
 *   <li>When {@code hud.pulseOverlay=false} (default), {@link #isOverlayActive()} returns immediately
 *       on a single volatile boolean check — zero CPU work and zero allocations.</li>
 *   <li>When enabled, numeric statistics refresh at 4 Hz (250 ms) into reusable primitive scratch
 *       arrays (zero per-frame {@code long[]} allocations) and automatically hide whenever F1 or F3
 *       is open.</li>
 * </ul>
 */
public final class FerrumPulseHud {
    private static final int SPARK_SAMPLES = 64;
    private static final int MAX_SPARK_BARS = 32; // peak-preserving 2-frame buckets filling innerW cleanly
    private static final int STATS_WINDOW = 256;
    private static final int TICK_WINDOW = 40;
    private static final long REFRESH_INTERVAL_NS = 250_000_000L; // 4 Hz text stats update

    private static final int PAD_X = 6;
    private static final int PAD_Y = 5;
    private static final int BAR_W = 5;
    private static final int BAR_GAP = 1;
    private static final int MIN_GRAPH_W = 24 * (BAR_W + BAR_GAP) - BAR_GAP; // 143 px
    private static final int GRAPH_H = 16;

    // Reusable render-thread-only scratch arrays (zero hot-path array allocations)
    private static final long[] STATS_SCRATCH = new long[STATS_WINDOW];
    private static final long[] TICK_SCRATCH = new long[TICK_WINDOW];
    private static final long[] SPARK_NANOS = new long[SPARK_SAMPLES];

    private static long lastStatsRefreshNs = 0L;
    private static String cachedFpsText = "-- FPS";
    private static String cachedLowText = "1% --";
    private static String cachedTailText = "P99 --";
    private static int cachedTailColor = 0xFF94A3B8;
    private static int cachedAccentColor = 0xCC00E5FF;
    private static int cachedFpsOffsetX = 42;
    private static int cachedLowOffsetX = 86;
    private static int cachedTailOffsetX = 122;
    private static int cachedTextRowW = MIN_GRAPH_W;
    private static double cachedMedianMs = 8.0;
    private static double cachedCeilingMs = 20.0;

    private FerrumPulseHud() {}

    public static boolean isOverlayActive() {
        FerrumKernel k = FerrumKernel.getOrNull();
        return k != null && k.config().hudPulseOverlayEnabled() && k.pulse().isEnabled();
    }

    public static void extractRenderState(GuiGraphicsExtractor graphics, Font font) {
        FerrumKernel k = FerrumKernel.getOrNull();
        if (k == null || !k.config().hudPulseOverlayEnabled() || font == null) {
            return;
        }
        PulseEngine pulse = k.pulse();
        if (!pulse.isEnabled()) {
            return;
        }

        long now = System.nanoTime();
        if (now - lastStatsRefreshNs >= REFRESH_INTERVAL_NS) {
            lastStatsRefreshNs = now;
            refreshCachedStats(pulse, font);
        }

        boolean showSparkline = k.config().hudPulseSparklineEnabled();
        int boxX = 6;
        int boxY = 6;
        int innerW = showSparkline ? Math.max(MIN_GRAPH_W, cachedTextRowW) : cachedTextRowW;
        int boxW = innerW + PAD_X * 2;
        int boxH = showSparkline ? (PAD_Y + 10 + 4 + GRAPH_H + PAD_Y) : (PAD_Y + 9 + PAD_Y);

        // Obsidian-indigo translucent pill with subtle border + dynamic health top accent
        graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xCC090C18);
        graphics.outline(boxX, boxY, boxW, boxH, 0x991E2B4D);
        graphics.fill(boxX + 1, boxY, boxX + boxW - 1, boxY + 1, cachedAccentColor);

        int tx = boxX + PAD_X;
        int ty = boxY + PAD_Y;
        graphics.text(font, "FERRUM", tx, ty, 0xFF00E5FF, true);
        graphics.text(font, cachedFpsText, tx + cachedFpsOffsetX, ty, 0xFFF8FAFC, true);
        graphics.text(font, cachedLowText, tx + cachedLowOffsetX, ty, 0xFF7DD3FC, true);
        graphics.text(font, cachedTailText, tx + cachedTailOffsetX, ty, cachedTailColor, true);

        if (showSparkline) {
            int gx = boxX + PAD_X;
            int gy = ty + 12;
            graphics.fill(gx, gy, gx + innerW, gy + GRAPH_H, 0xAA060812);

            // Subtle 16.67 ms (60 FPS) reference hairline when in-range
            double ceilMs = cachedCeilingMs;
            if (ceilMs >= 17.5) {
                int refH = Math.max(1, Math.min(GRAPH_H - 1, (int) Math.round((16.67 / ceilMs) * (GRAPH_H - 1))));
                int refY = gy + GRAPH_H - refH;
                graphics.fill(gx, refY, gx + innerW, refY + 1, 0x33FFFFFF);
            }

            int stride = BAR_W + BAR_GAP;
            int visibleBars = Math.max(1, Math.min(MAX_SPARK_BARS, (innerW + BAR_GAP) / stride));
            int graphRightEdge = gx + innerW;
            int count = pulse.copyRecentFrameNanos(SPARK_NANOS);
            if (count > 0) {
                int buckets = Math.min(visibleBars, (count + 1) >>> 1);
                double medMs = Math.max(0.5, cachedMedianMs);
                for (int b = 0; b < buckets; b++) {
                    int s0 = count - (buckets - b) * 2;
                    long peakNs = 0L;
                    if (s0 >= 0 && s0 < count) {
                        peakNs = SPARK_NANOS[s0];
                    }
                    int s1 = s0 + 1;
                    if (s1 >= 0 && s1 < count && SPARK_NANOS[s1] > peakNs) {
                        peakNs = SPARK_NANOS[s1];
                    }
                    double ms = peakNs * 1e-6;
                    int barH = Math.max(1, Math.min(GRAPH_H - 1, (int) Math.round((ms / ceilMs) * (GRAPH_H - 1))));
                    int color;
                    if (ms > Math.max(20.0, medMs * 2.5)) {
                        color = 0xF0FF4D6D; // coral micro-stutter spike
                    } else if (ms > Math.max(12.0, medMs * 1.6)) {
                        color = 0xE6FF9420; // amber elevated frame
                    } else {
                        color = 0xD900E5FF; // calm cyan frame
                    }
                    int bx = graphRightEdge - (buckets - b) * stride + BAR_GAP;
                    if (bx >= gx) {
                        graphics.fill(bx, gy + GRAPH_H - barH, Math.min(graphRightEdge, bx + BAR_W), gy + GRAPH_H, color);
                    }
                }
            }
        }
    }

    private static void refreshCachedStats(PulseEngine pulse, Font font) {
        int n = pulse.copyRecentFrameNanos(STATS_SCRATCH);
        if (n <= 0) {
            cachedFpsText = "-- FPS";
            cachedLowText = "1% --";
            cachedTailText = "P99 --";
            cachedTailColor = 0xFF94A3B8;
            cachedAccentColor = 0xCC00E5FF;
            updateCachedLayout(font);
            return;
        }

        double sumNs = 0.0;
        for (int i = 0; i < n; i++) {
            sumNs += STATS_SCRATCH[i];
        }
        Arrays.sort(STATS_SCRATCH, 0, n);

        double avgMs = (sumNs / n) * 1e-6;
        double medMs = STATS_SCRATCH[n / 2] * 1e-6;
        int p95Idx = Math.min(n - 1, (int) Math.ceil(0.95 * n) - 1);
        int p99Idx = Math.min(n - 1, (int) Math.ceil(0.99 * n) - 1);
        double p95Ms = STATS_SCRATCH[p95Idx] * 1e-6;
        double p99Ms = STATS_SCRATCH[p99Idx] * 1e-6;

        int tailCount = Math.max(1, (int) Math.ceil(n * 0.01));
        double tailSumNs = 0.0;
        for (int i = n - tailCount; i < n; i++) {
            tailSumNs += STATS_SCRATCH[i];
        }
        double onePctLowFps = tailSumNs > 0.0 ? (1000.0 / ((tailSumNs / tailCount) * 1e-6)) : 0.0;
        double avgFps = avgMs > 0.0 ? (1000.0 / avgMs) : 0.0;

        cachedMedianMs = Math.max(0.5, medMs);
        double targetCeil = Math.max(16.67, p95Ms * 1.65);
        cachedCeilingMs = Math.min(50.0, Math.max(8.0, targetCeil));

        cachedFpsText = Math.round(avgFps) + " FPS";
        cachedLowText = "1% " + Math.round(onePctLowFps);

        int ticks = pulse.copyRecentTickNanos(TICK_SCRATCH);
        if (ticks >= 4) {
            double tickSum = 0.0;
            for (int i = 0; i < ticks; i++) {
                tickSum += TICK_SCRATCH[i];
            }
            double mspt = (tickSum / ticks) * 1e-6;
            cachedTailText = formatOneDecimal(mspt) + "ms";
            cachedTailColor = mspt <= 20.0 ? 0xFF55FF55 : (mspt <= 40.0 ? 0xFFFFD166 : 0xFFFF4D6D);
        } else {
            cachedTailText = "P99 " + formatOneDecimal(p99Ms) + "ms";
            cachedTailColor = p99Ms <= Math.max(12.0, medMs * 1.8) ? 0xFF55FF55
                    : (p99Ms <= Math.max(20.0, medMs * 2.5) ? 0xFFFFD166 : 0xFFFF4D6D);
        }

        if (p99Ms > Math.max(18.0, medMs * 2.5)) {
            cachedAccentColor = 0xE6FF4D6D;
        } else if (p99Ms > Math.max(12.0, medMs * 1.8)) {
            cachedAccentColor = 0xE6FF9420;
        } else {
            cachedAccentColor = 0xCC00E5FF;
        }
        updateCachedLayout(font);
    }

    private static void updateCachedLayout(Font font) {
        int gap = font.width("  ");
        cachedFpsOffsetX = font.width("FERRUM ");
        cachedLowOffsetX = cachedFpsOffsetX + font.width(cachedFpsText) + gap;
        cachedTailOffsetX = cachedLowOffsetX + font.width(cachedLowText) + gap;
        cachedTextRowW = cachedTailOffsetX + font.width(cachedTailText);
    }

    private static String formatOneDecimal(double v) {
        long tenths = Math.round(v * 10.0);
        return (tenths / 10L) + "." + Math.abs(tenths % 10L);
    }
}
