package dev.ferrum.config;

import java.util.Locale;

/**
 * Runtime tuning profile controlling cache capacities, density buffer retention,
 * adaptive native hysteresis, and client render-thread AVX2 boost protection.
 */
public enum PerformanceProfile {
    CONSERVATIVE(256, 256, 48, 60, 0.85, false, 64 * 1024),
    BALANCED(512, 512, 96, 100, 0.92, false, 128 * 1024),
    AGGRESSIVE(1024, 1024, 128, 160, 0.95, true, 256 * 1024);

    private final int maxBiomeTableSize;
    private final int maxShapeTableSize;
    private final int maxDensityPoolBuffers;
    private final int densityPoolRetentionTicks;
    private final double nativeSwitchHysteresis;
    private final boolean clientRenderAvx2Default;
    private final int maxNativeScratchBytes;

    PerformanceProfile(
            int maxBiomeTableSize,
            int maxShapeTableSize,
            int maxDensityPoolBuffers,
            int densityPoolRetentionTicks,
            double nativeSwitchHysteresis,
            boolean clientRenderAvx2Default,
            int maxNativeScratchBytes
    ) {
        this.maxBiomeTableSize = maxBiomeTableSize;
        this.maxShapeTableSize = maxShapeTableSize;
        this.maxDensityPoolBuffers = maxDensityPoolBuffers;
        this.densityPoolRetentionTicks = densityPoolRetentionTicks;
        this.nativeSwitchHysteresis = nativeSwitchHysteresis;
        this.clientRenderAvx2Default = clientRenderAvx2Default;
        this.maxNativeScratchBytes = maxNativeScratchBytes;
    }

    public int maxBiomeTableSize() { return maxBiomeTableSize; }
    public int maxShapeTableSize() { return maxShapeTableSize; }
    public int maxDensityPoolBuffers() { return maxDensityPoolBuffers; }
    public int densityPoolRetentionTicks() { return densityPoolRetentionTicks; }
    public double nativeSwitchHysteresis() { return nativeSwitchHysteresis; }
    public boolean clientRenderAvx2Default() { return clientRenderAvx2Default; }
    public int maxNativeScratchBytes() { return maxNativeScratchBytes; }

    public static PerformanceProfile parseOrDefault(String raw, PerformanceProfile fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
