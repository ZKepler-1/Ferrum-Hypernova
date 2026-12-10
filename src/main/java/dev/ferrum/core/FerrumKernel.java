package dev.ferrum.core;

import dev.ferrum.adaptive.AdaptiveExecutionEngine;
import dev.ferrum.cache.BiomeQueryCache;
import dev.ferrum.cache.ShapeQueryCache;
import dev.ferrum.compatibility.Capability;
import dev.ferrum.compatibility.CompatibilityLedger;
import dev.ferrum.config.ClientNativePolicy;
import dev.ferrum.config.FerrumConfig;
import dev.ferrum.hardware.HardwareCapabilities;
import dev.ferrum.nativebridge.NativeBridge;
import dev.ferrum.profiler.PulseEngine;
import dev.ferrum.scheduler.EntropyScheduler;
import dev.ferrum.worldgen.DensityPoolBudget;
import dev.ferrum.worldgen.MaterialDensityBufferPool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Idempotent central runtime container for Ferrum Hypernova.
 * Coordinates config, hardware capabilities, compatibility ledger, Pulse telemetry,
 * optional Rust FFM native bridge, adaptive execution selector, and EntropyScheduler.
 */
public final class FerrumKernel {
    public static final String MOD_ID = "ferrum";
    public static final String VERSION = "0.2.0-alpha.1";

    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Core");
    private static volatile FerrumKernel instance;

    private final Path configPath;
    private final FerrumConfig config;
    private final HardwareCapabilities hardware;
    private final CompatibilityLedger compatibility;
    private final PulseEngine pulse;
    private final NativeBridge nativeBridge;
    private final AdaptiveExecutionEngine adaptive;
    private final EntropyScheduler scheduler;
    private final ModuleRegistry modules;
    private final FerrumConfig.ResolvedBudget cacheBudget;
    private final boolean passthrough;
    private volatile boolean clientEnvironment = false;
    private volatile boolean clientWorldRenderActive = false;
    private final AtomicInteger stateRevision = new AtomicInteger(1);
    private boolean started = false;

    private FerrumKernel(
            Path configPath,
            FerrumConfig config,
            HardwareCapabilities hardware,
            CompatibilityLedger compatibility
    ) {
        this.configPath = configPath;
        this.config = config;
        this.hardware = hardware;
        this.compatibility = compatibility;
        this.passthrough = FerrumConfig.isPassthroughMode();
        this.cacheBudget = config.resolveCacheBudget(hardware.logicalProcessors());
        applyCacheBudget();
        this.pulse = new PulseEngine();
        this.pulse.setEnabled(config.telemetryEnabled());
        this.nativeBridge = new NativeBridge(hardware);
        this.adaptive = new AdaptiveExecutionEngine(
                config.adaptiveExecutionEnabled(),
                config.profile().nativeSwitchHysteresis()
        );
        this.scheduler = new EntropyScheduler(hardware, config.schedulerMaxThreads(), 256);
        this.modules = new ModuleRegistry();
        applyConfigToLedger();
    }

    private void applyCacheBudget() {
        BiomeQueryCache.configureTableSize(cacheBudget.biomeTableSize());
        ShapeQueryCache.configureTableSize(cacheBudget.shapeTableSize());
        DensityPoolBudget.configure(cacheBudget.densityPoolMaxBuffers(), cacheBudget.densityPoolRetentionTicks());
        MaterialDensityBufferPool.configureFromBudgetMiB(config.cacheMemoryBudgetMiB());
        NativeBridge.configureScratchCapBytes(cacheBudget.nativeScratchMaxBytes());
    }

    public void markClientEnvironment() {
        this.clientEnvironment = true;
        refreshClientBoostGuard();
    }

    public void setClientWorldRenderActive(boolean active) {
        if (this.clientWorldRenderActive == active) {
            return;
        }
        this.clientWorldRenderActive = active;
        refreshClientBoostGuard();
    }

    private void refreshClientBoostGuard() {
        boolean guard = clientEnvironment
                && (config.clientNativePolicy() == ClientNativePolicy.JAVA_PREFERRED
                || (clientWorldRenderActive && config.shouldGuardClientRenderBoost()));
        if (adaptive.isClientBoostGuardActive() != guard) {
            adaptive.setClientBoostGuard(guard);
            stateRevision.incrementAndGet();
        }
    }

    /**
     * Propagates live-safe configuration toggles immediately to telemetry, adaptive dispatch,
     * and client boost guard, bumping {@link #stateRevision()} so cached HUD lines refresh lazily.
     */
    public synchronized void applyLiveConfig() {
        pulse.setEnabled(config.telemetryEnabled());
        if (config.telemetryEnabled() && config.telemetryPeriodicLog()) {
            pulse.startPeriodicReporter(config.telemetryLogIntervalSeconds());
        } else {
            pulse.stop();
        }
        adaptive.setEnabled(!passthrough && config.adaptiveExecutionEnabled());
        refreshClientBoostGuard();
        stateRevision.incrementAndGet();
    }

    public Path configPath() {
        return configPath;
    }

    public int stateRevision() {
        return stateRevision.get();
    }

    public static synchronized FerrumKernel bootstrap(
            Path configPath,
            Function<String, String> modVersionLookup
    ) {
        if (instance != null) {
            return instance;
        }
        FerrumConfig cfg;
        try {
            cfg = FerrumConfig.loadOrCreate(configPath);
        } catch (Exception e) {
            LOGGER.warn("[Ferrum] Failed to load config at {}, falling back to defaults: {}", configPath, e.getMessage());
            cfg = FerrumConfig.defaults();
            cfg.applySystemOverrides();
        }
        HardwareCapabilities hw = HardwareCapabilities.detect();
        CompatibilityLedger ledger = new CompatibilityLedger(modVersionLookup, cfg.strictCompatDelegation());
        FerrumKernel kernel = new FerrumKernel(configPath, cfg, hw, ledger);
        kernel.startCore();
        instance = kernel;
        return kernel;
    }

    public static FerrumKernel getOrNull() {
        return instance;
    }

    public static PulseEngine pulseOrNull() {
        FerrumKernel k = instance;
        return k != null ? k.pulse : null;
    }

    private void applyConfigToLedger() {
        if (passthrough) {
            for (Capability cap : Capability.values()) {
                if (compatibility.isFerrumActive(cap)) {
                    compatibility.overrideDecision(cap, CompatibilityLedger.Decision.DISABLED_BY_CONFIG, "vanilla", "passthrough benchmark mode");
                }
            }
            return;
        }
        disableIfOff(Capability.SHAPES_QUERY, config.shapeCacheEnabled());
        disableIfOff(Capability.BIOME_QUERY, config.biomeOptimizationEnabled());
        disableIfOff(Capability.CHUNK_LIGHT, config.chunkLightOptimizationEnabled());
        disableIfOff(Capability.CHUNK_RENDER, config.renderCullingOptimizationEnabled());
        disableIfOff(Capability.MEMORY_DEDUP, config.memoryOptimizationEnabled());
    }

    private void disableIfOff(Capability cap, boolean enabled) {
        if (!enabled && compatibility.isFerrumActive(cap)) {
            compatibility.overrideDecision(cap, CompatibilityLedger.Decision.DISABLED_BY_CONFIG, "vanilla", "disabled in config");
        }
    }

    private synchronized void startCore() {
        if (started) {
            return;
        }
        started = true;

        LOGGER.info("[Ferrum] Ferrum Hypernova {} starting (profile={}, clientNativePolicy={}, budget={} MiB, passthrough={})",
                VERSION, config.profile(), config.clientNativePolicy(), config.cacheMemoryBudgetMiB(), passthrough);
        LOGGER.info("[Ferrum] Budget sizing: biomeSlots={}, shapeSlots={}, densityPoolCap={} ({}t), nativeScratch={} KiB",
                cacheBudget.biomeTableSize(), cacheBudget.shapeTableSize(),
                cacheBudget.densityPoolMaxBuffers(), cacheBudget.densityPoolRetentionTicks(),
                cacheBudget.nativeScratchMaxBytes() / 1024);
        LOGGER.info("[Ferrum] Hardware: {}", hardware.summary());
        if (!compatibility.detectedMods().isEmpty()) {
            LOGGER.info("[Ferrum] Detected companion mods: {}", compatibility.detectedMods());
        }
        for (CompatibilityLedger.Entry e : compatibility.entries().values()) {
            if (e.decision() == CompatibilityLedger.Decision.DELEGATED) {
                LOGGER.info("[Ferrum] compatibility: {} -> DELEGATED ({}: {})",
                        e.capability().id(), e.owner(), e.reason());
            }
        }

        modules.register(new FerrumModule() {
            @Override public String id() { return "native-bridge"; }
            @Override public boolean shouldEnable(FerrumKernel k) { return !k.isPassthrough(); }
            @Override public void start(FerrumKernel k) {
                nativeBridge.initialize(k.config().nativeAccelerationEnabled());
            }
            @Override public void stop() { nativeBridge.close(); }
        });

        modules.register(new FerrumModule() {
            @Override public String id() { return "entropy-scheduler"; }
            @Override public void start(FerrumKernel k) {
                LOGGER.info("[Ferrum/Scheduler] EntropyScheduler standby (lazy, max {} workers, bounded queue=256)", scheduler.workerCount());
            }
            @Override public void stop() { scheduler.close(); }
        });

        modules.register(new FerrumModule() {
            @Override public String id() { return "pulse-telemetry"; }
            @Override public boolean shouldEnable(FerrumKernel k) { return k.config().telemetryEnabled(); }
            @Override public void start(FerrumKernel k) {
                if (k.config().telemetryPeriodicLog()) {
                    k.pulse().startPeriodicReporter(k.config().telemetryLogIntervalSeconds());
                }
            }
            @Override public void stop() { pulse.stop(); }
        });

        modules.startAll(this);
        stateRevision.incrementAndGet();
        LOGGER.info("[Ferrum] Core modules: {} active, {} skipped, {} failed | Native: {}",
                modules.countByState(ModuleRegistry.State.ACTIVE),
                modules.countByState(ModuleRegistry.State.SKIPPED),
                modules.countByState(ModuleRegistry.State.FAILED),
                nativeBridge.status());

        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "ferrum-shutdown"));
    }

    public synchronized void shutdown() {
        if (!passthrough) {
            LOGGER.info("[Ferrum/Adaptive] Session summary: {}", adaptive.summary());
        }
        modules.stopAll();
    }

    public FerrumConfig config() { return config; }
    public HardwareCapabilities hardware() { return hardware; }
    public CompatibilityLedger compatibility() { return compatibility; }
    public PulseEngine pulse() { return pulse; }
    public NativeBridge nativeBridge() { return nativeBridge; }
    public AdaptiveExecutionEngine adaptive() { return adaptive; }
    public EntropyScheduler scheduler() { return scheduler; }
    public ModuleRegistry modules() { return modules; }
    public FerrumConfig.ResolvedBudget cacheBudget() { return cacheBudget; }
    public boolean isPassthrough() { return passthrough; }
}
