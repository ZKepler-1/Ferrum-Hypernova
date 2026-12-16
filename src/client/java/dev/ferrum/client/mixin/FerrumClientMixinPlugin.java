package dev.ferrum.client.mixin;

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
 * Gates client optimization mixins at class-load time.
 * Always defers chunk rendering mixins when Sodium is installed.
 */
public final class FerrumClientMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/ClientMixin");

    private boolean passthrough;
    private boolean sodiumLoaded;
    private boolean immediatelyFastLoaded;
    private boolean entityCullingLoaded;
    private FerrumConfig config;

    @Override
    public void onLoad(String mixinPackage) {
        FerrumPlatform.Adapter platform = FerrumPlatform.get();
        passthrough = FerrumConfig.isPassthroughMode();
        sodiumLoaded = platform.isModLoaded("sodium") || platform.isModLoaded("embeddium");
        immediatelyFastLoaded = platform.isModLoaded("immediatelyfast");
        entityCullingLoaded = platform.isModLoaded("entityculling");
        try {
            config = FerrumConfig.loadOrCreate(platform.configDir().resolve("ferrum-hypernova.properties"));
        } catch (Exception e) {
            config = FerrumConfig.defaults();
            config.applySystemOverrides();
        }
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith("MinecraftFrameMixin")) {
            return true;
        }
        if (mixinClassName.endsWith("SectionCompilerTelemetryMixin")) {
            // Do not hook vanilla SectionCompiler when Sodium owns chunk meshing.
            return !sodiumLoaded;
        }
        if (passthrough) {
            return false;
        }
        if (mixinClassName.contains("ChunkRender") || mixinClassName.contains("SectionCompiler")
                || mixinClassName.contains("RenderSection") || mixinClassName.contains("Occlusion")
                || mixinClassName.contains("ModelBlock") || mixinClassName.contains("BlockTint")
                || mixinClassName.contains("VisGraph") || mixinClassName.contains("Rebuild")) {
            if (sodiumLoaded || !config.renderCullingOptimizationEnabled()) {
                LOGGER.info("[Ferrum] Skipping {} (sodium={}, enabled={})",
                        mixinClassName, sodiumLoaded, config.renderCullingOptimizationEnabled());
                return false;
            }
        }
        if (mixinClassName.contains("Immediate") && immediatelyFastLoaded) {
            return false;
        }
        if (mixinClassName.contains("EntityCull") && entityCullingLoaded) {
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
