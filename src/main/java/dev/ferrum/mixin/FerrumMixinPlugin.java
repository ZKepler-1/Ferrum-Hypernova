package dev.ferrum.mixin;

import dev.ferrum.config.FerrumConfig;
import dev.ferrum.platform.FerrumPlatform;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Gates common optimization mixins at class-load time based on configuration,
 * passthrough benchmark mode, and detected compatibility mods.
 */
public final class FerrumMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Mixin");

    private boolean passthrough;
    private boolean lithiumLoaded;
    private boolean ferriteLoaded;
    private boolean externalLightLoaded;
    private FerrumConfig config;

    @Override
    public void onLoad(String mixinPackage) {
        FerrumPlatform.Adapter platform = FerrumPlatform.get();
        passthrough = FerrumConfig.isPassthroughMode();
        lithiumLoaded = platform.isModLoaded("lithium");
        ferriteLoaded = platform.isModLoaded("ferritecore");
        externalLightLoaded = platform.isModLoaded("scalablelux")
                || platform.isModLoaded("starlight")
                || platform.isModLoaded("moonrise");
        try {
            config = FerrumConfig.loadOrCreate(platform.configDir().resolve("ferrum-hypernova.properties"));
        } catch (Exception e) {
            config = FerrumConfig.defaults();
            config.applySystemOverrides();
            LOGGER.warn("[Ferrum] Could not read config during mixin setup, using defaults: {}", e.getMessage());
        }
        if (passthrough) {
            LOGGER.info("[Ferrum] PASSTHROUGH benchmark mode active — all common optimization mixins suppressed");
        }
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith("MinecraftServerTickMixin") || mixinClassName.endsWith("SystemReportMixin")) {
            return true;
        }
        if (passthrough) {
            return false;
        }
        boolean strict = config.strictCompatDelegation();
        if (mixinClassName.contains("Shape") && (lithiumLoaded || !config.shapeCacheEnabled())) {
            LOGGER.info("[Ferrum] Skipping {} (lithium={}, enabled={})", mixinClassName, lithiumLoaded, config.shapeCacheEnabled());
            return false;
        }
        if (mixinClassName.contains("Biome") && ((strict && lithiumLoaded) || !config.biomeOptimizationEnabled())) {
            LOGGER.info("[Ferrum] Skipping {} (strict={}, lithium={}, enabled={})", mixinClassName, strict, lithiumLoaded, config.biomeOptimizationEnabled());
            return false;
        }
        if (mixinClassName.contains("Light") && (externalLightLoaded || !config.chunkLightOptimizationEnabled())) {
            LOGGER.info("[Ferrum] Skipping {} (externalLight={}, enabled={})", mixinClassName, externalLightLoaded, config.chunkLightOptimizationEnabled());
            return false;
        }
        if (mixinClassName.contains("Memory") && ((strict && ferriteLoaded) || !config.memoryOptimizationEnabled())) {
            LOGGER.info("[Ferrum] Skipping {} (strict={}, ferritecore={}, enabled={})", mixinClassName, strict, ferriteLoaded, config.memoryOptimizationEnabled());
            return false;
        }
        if (mixinClassName.contains("PalettedContainerLookup") && ((strict && (lithiumLoaded || ferriteLoaded)) || !config.memoryOptimizationEnabled())) {
            LOGGER.info("[Ferrum] Skipping {} (strict={}, lithium={}, ferritecore={}, enabled={})", mixinClassName, strict, lithiumLoaded, ferriteLoaded, config.memoryOptimizationEnabled());
            return false;
        }
        if (mixinClassName.contains("Worldgen") && !config.worldgenNoiseOptimizationEnabled()) {
            LOGGER.info("[Ferrum] Skipping {} (enabled=false)", mixinClassName);
            return false;
        }
        return true;
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
