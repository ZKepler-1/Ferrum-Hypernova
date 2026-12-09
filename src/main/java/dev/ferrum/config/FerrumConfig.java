package dev.ferrum.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Persistent, reversible configuration for Ferrum Hypernova.
 * Every optimization feature has an explicit toggle; unvalidated experiments default to false.
 */
public final class FerrumConfig {
    public static final int SCHEMA_VERSION = 1;

    private PerformanceProfile profile = PerformanceProfile.BALANCED;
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
    private boolean fluidTickOptimizationEnabled = true;
    private boolean worldgenNoiseOptimizationEnabled = true;
    private int schedulerMaxThreads = 0; // 0 = auto (bounded heuristic)
    private int cacheMemoryBudgetMiB = 8;

    public static boolean isPassthroughMode() {
        String prop = System.getProperty("ferrum.passthrough",
                System.getenv().getOrDefault("FERRUM_PASSTHROUGH", "false"));
        return "true".equalsIgnoreCase(prop.trim()) || "1".equals(prop.trim());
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
        fluidTickOptimizationEnabled = parseBool(p, "opt.fluidTick", fluidTickOptimizationEnabled);
        worldgenNoiseOptimizationEnabled = parseBool(p, "opt.worldgenNoise", worldgenNoiseOptimizationEnabled);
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
            writer.write("schemaVersion=" + SCHEMA_VERSION + "\n");
            writer.write("profile=" + profile.name() + "\n");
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
            writer.write("opt.fluidTick=" + fluidTickOptimizationEnabled + "\n");
            writer.write("opt.worldgenNoise=" + worldgenNoiseOptimizationEnabled + "\n");
            writer.write("scheduler.maxThreads=" + schedulerMaxThreads + "\n");
            writer.write("memory.cacheBudgetMiB=" + cacheMemoryBudgetMiB + "\n");
        }
    }

    public void applySystemOverrides() {
        if (isPassthroughMode()) {
            nativeAccelerationEnabled = false;
            adaptiveExecutionEnabled = false;
            shapeCacheEnabled = false;
            biomeOptimizationEnabled = false;
            chunkLightOptimizationEnabled = false;
            renderCullingOptimizationEnabled = false;
            memoryOptimizationEnabled = false;
            fluidTickOptimizationEnabled = false;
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
        fluidTickOptimizationEnabled = overrideBool("ferrum.opt.fluidTick", fluidTickOptimizationEnabled);
        worldgenNoiseOptimizationEnabled = overrideBool("ferrum.opt.worldgenNoise", worldgenNoiseOptimizationEnabled);
        telemetryPeriodicLog = overrideBool("ferrum.telemetry.periodicLog", telemetryPeriodicLog);
    }

    public PerformanceProfile profile() { return profile; }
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
    public boolean fluidTickOptimizationEnabled() { return fluidTickOptimizationEnabled; }
    public boolean worldgenNoiseOptimizationEnabled() { return worldgenNoiseOptimizationEnabled; }
    public int schedulerMaxThreads() { return schedulerMaxThreads; }
    public int cacheMemoryBudgetMiB() { return cacheMemoryBudgetMiB; }

    public FerrumConfig withNativeEnabled(boolean v) { this.nativeAccelerationEnabled = v; return this; }
    public FerrumConfig withShapeCacheEnabled(boolean v) { this.shapeCacheEnabled = v; return this; }
    public FerrumConfig withBiomeOptimizationEnabled(boolean v) { this.biomeOptimizationEnabled = v; return this; }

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
