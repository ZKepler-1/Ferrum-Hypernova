package dev.ferrum.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Persistent, reversible configuration for Ferrum Hypernova (schema v4, auto-migrating from v1/v2/v3).
 * Every optimization feature has an explicit toggle and system-property override.
 */
public final class FerrumConfig {
    public static final int SCHEMA_VERSION = 4;

    private int loadedSchemaVersion = SCHEMA_VERSION;
    private volatile PerformanceProfile profile = PerformanceProfile.BALANCED;
    private volatile ClientNativePolicy clientNativePolicy = ClientNativePolicy.AUTO;
    private volatile boolean hudF3InfoEnabled = true;
    private volatile boolean hudPulseOverlayEnabled = false;
    private volatile boolean hudPulseSparklineEnabled = true;
    private volatile boolean telemetryEnabled = true;
    private volatile boolean telemetryPeriodicLog = false;
    private volatile int telemetryLogIntervalSeconds = 30;
    private volatile boolean nativeAccelerationEnabled = true;
    private volatile boolean adaptiveExecutionEnabled = true;
    private volatile boolean shapeCacheEnabled = true;
    private volatile boolean biomeOptimizationEnabled = true;
    private volatile boolean chunkLightOptimizationEnabled = true;
    private volatile boolean renderCullingOptimizationEnabled = true;
    private volatile boolean memoryOptimizationEnabled = true;
    private volatile boolean worldgenNoiseOptimizationEnabled = true;
    private volatile boolean strictCompatDelegation = false;
    private volatile int schedulerMaxThreads = 0; // 0 = auto (bounded heuristic, lazy pool)
    private volatile int cacheMemoryBudgetMiB = 8;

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
            if (cfg.loadedSchemaVersion < SCHEMA_VERSION) {
                cfg.save(path);
                cfg.loadedSchemaVersion = SCHEMA_VERSION;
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
        loadedSchemaVersion = parseInt(p, "schemaVersion", 0);
        profile = PerformanceProfile.parseOrDefault(p.getProperty("profile"), PerformanceProfile.BALANCED);
        clientNativePolicy = ClientNativePolicy.parseOrDefault(p.getProperty("native.clientPolicy"), ClientNativePolicy.AUTO);
        hudF3InfoEnabled = parseBool(p, "hud.f3Info", hudF3InfoEnabled);
        hudPulseOverlayEnabled = parseBool(p, "hud.pulseOverlay", hudPulseOverlayEnabled);
        hudPulseSparklineEnabled = parseBool(p, "hud.pulseSparkline", hudPulseSparklineEnabled);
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
            writer.write("# hud.f3Info: show compact Ferrum status line on the F3 debug screen (live)\n");
            writer.write("# hud.pulseOverlay: show optional top-left Pulse mini-HUD pill (live, zero cost when false)\n");
            writer.write("# hud.pulseSparkline: show 48-frame frametime graph inside the Pulse mini-HUD pill (live)\n");
            writer.write("schemaVersion=" + SCHEMA_VERSION + "\n");
            writer.write("profile=" + profile.name() + "\n");
            writer.write("native.clientPolicy=" + clientNativePolicy.name() + "\n");
            writer.write("hud.f3Info=" + hudF3InfoEnabled + "\n");
            writer.write("hud.pulseOverlay=" + hudPulseOverlayEnabled + "\n");
            writer.write("hud.pulseSparkline=" + hudPulseSparklineEnabled + "\n");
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
        hudF3InfoEnabled = overrideBool("ferrum.hud.f3Info", hudF3InfoEnabled);
        hudPulseOverlayEnabled = overrideBool("ferrum.hud.pulseOverlay", hudPulseOverlayEnabled);
        hudPulseSparklineEnabled = overrideBool("ferrum.hud.pulseSparkline", hudPulseSparklineEnabled);
        telemetryEnabled = overrideBool("ferrum.telemetry.enabled", telemetryEnabled);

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

    public int loadedSchemaVersion() { return loadedSchemaVersion; }
    public PerformanceProfile profile() { return profile; }
    public ClientNativePolicy clientNativePolicy() { return clientNativePolicy; }
    public boolean hudF3InfoEnabled() { return hudF3InfoEnabled; }
    public boolean hudPulseOverlayEnabled() { return hudPulseOverlayEnabled; }
    public boolean hudPulseSparklineEnabled() { return hudPulseSparklineEnabled; }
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
    public FerrumConfig withHudF3InfoEnabled(boolean v) { this.hudF3InfoEnabled = v; return this; }
    public FerrumConfig withHudPulseOverlayEnabled(boolean v) { this.hudPulseOverlayEnabled = v; return this; }
    public FerrumConfig withHudPulseSparklineEnabled(boolean v) { this.hudPulseSparklineEnabled = v; return this; }
    public FerrumConfig withTelemetryEnabled(boolean v) { this.telemetryEnabled = v; return this; }
    public FerrumConfig withTelemetryPeriodicLog(boolean v) { this.telemetryPeriodicLog = v; return this; }
    public FerrumConfig withCacheMemoryBudgetMiB(int v) { this.cacheMemoryBudgetMiB = clamp(v, 1, 64); return this; }
    public FerrumConfig withNativeEnabled(boolean v) { this.nativeAccelerationEnabled = v; return this; }
    public FerrumConfig withAdaptiveExecutionEnabled(boolean v) { this.adaptiveExecutionEnabled = v; return this; }
    public FerrumConfig withShapeCacheEnabled(boolean v) { this.shapeCacheEnabled = v; return this; }
    public FerrumConfig withBiomeOptimizationEnabled(boolean v) { this.biomeOptimizationEnabled = v; return this; }
    public FerrumConfig withChunkLightOptimizationEnabled(boolean v) { this.chunkLightOptimizationEnabled = v; return this; }
    public FerrumConfig withRenderCullingOptimizationEnabled(boolean v) { this.renderCullingOptimizationEnabled = v; return this; }
    public FerrumConfig withMemoryOptimizationEnabled(boolean v) { this.memoryOptimizationEnabled = v; return this; }
    public FerrumConfig withWorldgenNoiseOptimizationEnabled(boolean v) { this.worldgenNoiseOptimizationEnabled = v; return this; }
    public FerrumConfig withStrictCompatDelegation(boolean v) { this.strictCompatDelegation = v; return this; }

    // Live-safe runtime setters (changes apply immediately via FerrumKernel.applyLiveConfig())
    public void setTelemetryEnabled(boolean v) { this.telemetryEnabled = v; }
    public void setTelemetryPeriodicLog(boolean v) { this.telemetryPeriodicLog = v; }
    public void setHudF3InfoEnabled(boolean v) { this.hudF3InfoEnabled = v; }
    public void setHudPulseOverlayEnabled(boolean v) { this.hudPulseOverlayEnabled = v; }
    public void setHudPulseSparklineEnabled(boolean v) { this.hudPulseSparklineEnabled = v; }
    public void setClientNativePolicy(ClientNativePolicy v) { this.clientNativePolicy = v != null ? v : ClientNativePolicy.AUTO; }
    public void setAdaptiveExecutionEnabled(boolean v) { this.adaptiveExecutionEnabled = v; }

    public FerrumConfig copy() {
        FerrumConfig c = new FerrumConfig();
        c.loadedSchemaVersion = this.loadedSchemaVersion;
        c.profile = this.profile;
        c.clientNativePolicy = this.clientNativePolicy;
        c.hudF3InfoEnabled = this.hudF3InfoEnabled;
        c.hudPulseOverlayEnabled = this.hudPulseOverlayEnabled;
        c.hudPulseSparklineEnabled = this.hudPulseSparklineEnabled;
        c.telemetryEnabled = this.telemetryEnabled;
        c.telemetryPeriodicLog = this.telemetryPeriodicLog;
        c.telemetryLogIntervalSeconds = this.telemetryLogIntervalSeconds;
        c.nativeAccelerationEnabled = this.nativeAccelerationEnabled;
        c.adaptiveExecutionEnabled = this.adaptiveExecutionEnabled;
        c.shapeCacheEnabled = this.shapeCacheEnabled;
        c.biomeOptimizationEnabled = this.biomeOptimizationEnabled;
        c.chunkLightOptimizationEnabled = this.chunkLightOptimizationEnabled;
        c.renderCullingOptimizationEnabled = this.renderCullingOptimizationEnabled;
        c.memoryOptimizationEnabled = this.memoryOptimizationEnabled;
        c.worldgenNoiseOptimizationEnabled = this.worldgenNoiseOptimizationEnabled;
        c.strictCompatDelegation = this.strictCompatDelegation;
        c.schedulerMaxThreads = this.schedulerMaxThreads;
        c.cacheMemoryBudgetMiB = this.cacheMemoryBudgetMiB;
        return c;
    }

    public boolean differsInRestartRequiredOptions(FerrumConfig other) {
        return this.profile != other.profile
                || this.cacheMemoryBudgetMiB != other.cacheMemoryBudgetMiB
                || this.nativeAccelerationEnabled != other.nativeAccelerationEnabled
                || this.shapeCacheEnabled != other.shapeCacheEnabled
                || this.biomeOptimizationEnabled != other.biomeOptimizationEnabled
                || this.chunkLightOptimizationEnabled != other.chunkLightOptimizationEnabled
                || this.renderCullingOptimizationEnabled != other.renderCullingOptimizationEnabled
                || this.memoryOptimizationEnabled != other.memoryOptimizationEnabled
                || this.worldgenNoiseOptimizationEnabled != other.worldgenNoiseOptimizationEnabled
                || this.strictCompatDelegation != other.strictCompatDelegation
                || this.schedulerMaxThreads != other.schedulerMaxThreads;
    }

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
