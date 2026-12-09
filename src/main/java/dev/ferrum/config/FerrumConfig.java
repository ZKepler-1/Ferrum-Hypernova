package dev.ferrum.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Persistent, reversible configuration for Ferrum Hypernova (schema v2, backward-compatible with v1).
 * Every optimization feature has an explicit toggle and system-property override.
 */
public final class FerrumConfig {
    public static final int SCHEMA_VERSION = 2;

    private PerformanceProfile profile = PerformanceProfile.BALANCED;
    private ClientNativePolicy clientNativePolicy = ClientNativePolicy.AUTO;
    private boolean telemetryEnabled = true;
    private boolean telemetryPeriodicLog = false;
    private int telemetryLogIntervalSeconds = 30;
    private boolean nativeAccelerationEnabled = true;
    private boolean adaptiveExecutionEnabled = true;
    private boolean shapeCacheEnabled = true;
    private boolean biomeOptimizationEnabled = true;
    private boolean chunkLightOptimizationEnabled = true;
    private boolean renderCullingOptimizationEnabled = true;
    private boolean memoryOptimizationEnabled = true;
    private boolean worldgenNoiseOptimizationEnabled = true;
    private boolean strictCompatDelegation = false;
    private int schedulerMaxThreads = 0; // 0 = auto (bounded heuristic, lazy pool)
    private int cacheMemoryBudgetMiB = 8;

    public static boolean isPassthroughMode() {
        String prop = System.getProperty("ferrum.passthrough",
                System.getenv().getOrDefault("FERRUM_PASSTHROUGH", "false"));
        return "true".equalsIgnoreCase(prop.trim()) || "1".equalsIgnoreCase(prop.trim());
    }

    public static FerrumConfig defaults() {
        return new FerrumConfig();
    }

    public static FerrumConfig loadOrCreate(Path path) throws IOException {
        FerrumConfig cfg = new FerrumConfig();
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                cfg.readFrom(reader);
            }
        } else {
            cfg.save(path);
        }
        cfg.applySystemOverrides();
        return cfg;
    }

    public void readFrom(Reader reader) throws IOException {
        Properties p = new Properties();
        p.load(reader);
        profile = PerformanceProfile.parseOrDefault(p.getProperty("profile"), PerformanceProfile.BALANCED);
        clientNativePolicy = ClientNativePolicy.parseOrDefault(p.getProperty("native.clientPolicy"), ClientNativePolicy.AUTO);
        telemetryEnabled = parseBool(p, "telemetry.enabled", telemetryEnabled);
        telemetryPeriodicLog = parseBool(p, "telemetry.periodicLog", telemetryPeriodicLog);
        telemetryLogIntervalSeconds = clamp(parseInt(p, "telemetry.logIntervalSeconds", telemetryLogIntervalSeconds), 5, 3600);
        nativeAccelerationEnabled = parseBool(p, "native.enabled", nativeAccelerationEnabled);
        adaptiveExecutionEnabled = parseBool(p, "adaptive.enabled", adaptiveExecutionEnabled);
        shapeCacheEnabled = parseBool(p, "opt.shapeCache", shapeCacheEnabled);
        biomeOptimizationEnabled = parseBool(p, "opt.biome", biomeOptimizationEnabled);
        chunkLightOptimizationEnabled = parseBool(p, "opt.chunkLight", chunkLightOptimizationEnabled);
        renderCullingOptimizationEnabled = parseBool(p, "opt.renderCulling", renderCullingOptimizationEnabled);
        memoryOptimizationEnabled = parseBool(p, "opt.memory", memoryOptimizationEnabled);
        worldgenNoiseOptimizationEnabled = parseBool(p, "opt.worldgenNoise", worldgenNoiseOptimizationEnabled);
        strictCompatDelegation = parseBool(p, "compat.strictDelegate", strictCompatDelegation);
        schedulerMaxThreads = clamp(parseInt(p, "scheduler.maxThreads", schedulerMaxThreads), 0, 16);
        cacheMemoryBudgetMiB = clamp(parseInt(p, "memory.cacheBudgetMiB", cacheMemoryBudgetMiB), 1, 64);
    }

    public void save(Path path) throws IOException {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            writer.write("# Ferrum Hypernova Configuration (schema v" + SCHEMA_VERSION + ")\n");
            writer.write("# Set any opt.* flag to false to revert that optimization to vanilla behavior.\n");
            writer.write("# profile: CONSERVATIVE | BALANCED | AGGRESSIVE\n");
            writer.write("# native.clientPolicy: AUTO | JAVA_PREFERRED | FORCE_NATIVE\n");
            writer.write("schemaVersion=" + SCHEMA_VERSION + "\n");
            writer.write("profile=" + profile.name() + "\n");
            writer.write("native.clientPolicy=" + clientNativePolicy.name() + "\n");
            writer.write("telemetry.enabled=" + telemetryEnabled + "\n");
            writer.write("telemetry.periodicLog=" + telemetryPeriodicLog + "\n");
            writer.write("telemetry.logIntervalSeconds=" + telemetryLogIntervalSeconds + "\n");
            writer.write("native.enabled=" + nativeAccelerationEnabled + "\n");
            writer.write("adaptive.enabled=" + adaptiveExecutionEnabled + "\n");
            writer.write("opt.shapeCache=" + shapeCacheEnabled + "\n");
            writer.write("opt.biome=" + biomeOptimizationEnabled + "\n");
            writer.write("opt.chunkLight=" + chunkLightOptimizationEnabled + "\n");
            writer.write("opt.renderCulling=" + renderCullingOptimizationEnabled + "\n");
            writer.write("opt.memory=" + memoryOptimizationEnabled + "\n");
            writer.write("opt.worldgenNoise=" + worldgenNoiseOptimizationEnabled + "\n");
            writer.write("compat.strictDelegate=" + strictCompatDelegation + "\n");
            writer.write("scheduler.maxThreads=" + schedulerMaxThreads + "\n");
            writer.write("memory.cacheBudgetMiB=" + cacheMemoryBudgetMiB + "\n");
        }
    }

    public void applySystemOverrides() {
        String profOverride = System.getProperty("ferrum.profile");
        if (profOverride != null) {
            profile = PerformanceProfile.parseOrDefault(profOverride, profile);
        }
        String policyOverride = System.getProperty("ferrum.native.clientPolicy");
        if (policyOverride != null) {
            clientNativePolicy = ClientNativePolicy.parseOrDefault(policyOverride, clientNativePolicy);
        }
        String budgetOverride = System.getProperty("ferrum.memory.cacheBudgetMiB");
        if (budgetOverride != null) {
            try {
                cacheMemoryBudgetMiB = clamp(Integer.parseInt(budgetOverride.trim()), 1, 64);
            } catch (NumberFormatException ignored) {}
        }
        strictCompatDelegation = overrideBool("ferrum.compat.strictDelegate", strictCompatDelegation);

        if (isPassthroughMode()) {
            nativeAccelerationEnabled = false;
            adaptiveExecutionEnabled = false;
            shapeCacheEnabled = false;
            biomeOptimizationEnabled = false;
            chunkLightOptimizationEnabled = false;
            renderCullingOptimizationEnabled = false;
            memoryOptimizationEnabled = false;
            worldgenNoiseOptimizationEnabled = false;
            return;
        }
        nativeAccelerationEnabled = overrideBool("ferrum.native", nativeAccelerationEnabled);
        adaptiveExecutionEnabled = overrideBool("ferrum.adaptive", adaptiveExecutionEnabled);
        shapeCacheEnabled = overrideBool("ferrum.opt.shapeCache", shapeCacheEnabled);
        biomeOptimizationEnabled = overrideBool("ferrum.opt.biome", biomeOptimizationEnabled);
        chunkLightOptimizationEnabled = overrideBool("ferrum.opt.chunkLight", chunkLightOptimizationEnabled);
        renderCullingOptimizationEnabled = overrideBool("ferrum.opt.renderCulling", renderCullingOptimizationEnabled);
        memoryOptimizationEnabled = overrideBool("ferrum.opt.memory", memoryOptimizationEnabled);
        worldgenNoiseOptimizationEnabled = overrideBool("ferrum.opt.worldgenNoise", worldgenNoiseOptimizationEnabled);
        telemetryPeriodicLog = overrideBool("ferrum.telemetry.periodicLog", telemetryPeriodicLog);
    }

    /**
     * Resolves whether active 3D client rendering should defer background AVX2 downcalls to JAVA_FAST.
     */
    public boolean shouldGuardClientRenderBoost() {
        return switch (clientNativePolicy) {
            case FORCE_NATIVE -> false;
            case JAVA_PREFERRED -> true;
            case AUTO -> !profile.clientRenderAvx2Default();
        };
    }

    /**
     * Computes deterministic power-of-two table sizes and pool limits bounded by {@code memory.cacheBudgetMiB}
     * and the selected {@link PerformanceProfile}.
     */
    public ResolvedBudget resolveCacheBudget(int logicalProcessors) {
        int threads = Math.max(4, logicalProcessors + 4);
        long totalBytes = (long) cacheMemoryBudgetMiB * 1024L * 1024L;
        long threadLocalBytes = totalBytes / 4L;
        long perThreadBytes = Math.max(8192L, threadLocalBytes / threads);

        // BiomeQueryCache costs ~64 B/slot (2 tables * 32 B); ShapeQueryCache costs ~14 B/slot (~16 B aligned).
        int biomeSlots = largestPow2AtMost((int) Math.min(profile.maxBiomeTableSize(), (perThreadBytes * 3L / 4L) / 64L), 64);
        int shapeSlots = largestPow2AtMost((int) Math.min(profile.maxShapeTableSize(), (perThreadBytes / 4L) / 16L), 64);

        // DensityBufferPool entries average ~64 KiB each under pooled steady-state chunk generation.
        long poolBudgetBytes = (totalBytes * 3L) / 4L;
        int maxPoolBufs = clamp((int) (poolBudgetBytes / (64L * 1024L)), 16, profile.maxDensityPoolBuffers());
        int retentionTicks = profile.densityPoolRetentionTicks();

        // Bound per-thread off-heap FFM float scratch inside the profile and memory budget (32 KiB .. 256 KiB).
        int nativeScratchBytes = clamp(
                largestPow2AtMost((int) Math.min(profile.maxNativeScratchBytes(), perThreadBytes), 32 * 1024),
                32 * 1024,
                256 * 1024
        );
        return new ResolvedBudget(biomeSlots, shapeSlots, maxPoolBufs, retentionTicks, nativeScratchBytes);
    }

    public record ResolvedBudget(
            int biomeTableSize,
            int shapeTableSize,
            int densityPoolMaxBuffers,
            int densityPoolRetentionTicks,
            int nativeScratchMaxBytes
    ) {}

    private static int largestPow2AtMost(int value, int floorPow2) {
        if (value <= floorPow2) {
            return floorPow2;
        }
        return Integer.highestOneBit(value);
    }

    public PerformanceProfile profile() { return profile; }
    public ClientNativePolicy clientNativePolicy() { return clientNativePolicy; }
    public boolean telemetryEnabled() { return telemetryEnabled; }
    public boolean telemetryPeriodicLog() { return telemetryPeriodicLog; }
    public int telemetryLogIntervalSeconds() { return telemetryLogIntervalSeconds; }
    public boolean nativeAccelerationEnabled() { return nativeAccelerationEnabled; }
    public boolean adaptiveExecutionEnabled() { return adaptiveExecutionEnabled; }
    public boolean shapeCacheEnabled() { return shapeCacheEnabled; }
    public boolean biomeOptimizationEnabled() { return biomeOptimizationEnabled; }
    public boolean chunkLightOptimizationEnabled() { return chunkLightOptimizationEnabled; }
    public boolean renderCullingOptimizationEnabled() { return renderCullingOptimizationEnabled; }
    public boolean memoryOptimizationEnabled() { return memoryOptimizationEnabled; }
    public boolean worldgenNoiseOptimizationEnabled() { return worldgenNoiseOptimizationEnabled; }
    public boolean strictCompatDelegation() { return strictCompatDelegation; }
    public int schedulerMaxThreads() { return schedulerMaxThreads; }
    public int cacheMemoryBudgetMiB() { return cacheMemoryBudgetMiB; }

    public FerrumConfig withProfile(PerformanceProfile v) { this.profile = v; return this; }
    public FerrumConfig withClientNativePolicy(ClientNativePolicy v) { this.clientNativePolicy = v; return this; }
    public FerrumConfig withCacheMemoryBudgetMiB(int v) { this.cacheMemoryBudgetMiB = clamp(v, 1, 64); return this; }
    public FerrumConfig withNativeEnabled(boolean v) { this.nativeAccelerationEnabled = v; return this; }
    public FerrumConfig withShapeCacheEnabled(boolean v) { this.shapeCacheEnabled = v; return this; }
    public FerrumConfig withBiomeOptimizationEnabled(boolean v) { this.biomeOptimizationEnabled = v; return this; }
    public FerrumConfig withStrictCompatDelegation(boolean v) { this.strictCompatDelegation = v; return this; }

    private static boolean parseBool(Properties p, String key, boolean fallback) {
        String v = p.getProperty(key);
        return v == null ? fallback : Boolean.parseBoolean(v.trim());
    }

    private static int parseInt(Properties p, String key, int fallback) {
        String v = p.getProperty(key);
        if (v == null) return fallback;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static boolean overrideBool(String key, boolean current) {
        String v = System.getProperty(key);
        return v == null ? current : Boolean.parseBoolean(v.trim());
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
