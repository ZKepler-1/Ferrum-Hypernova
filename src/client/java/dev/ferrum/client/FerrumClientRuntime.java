package dev.ferrum.client;

import dev.ferrum.cache.BiomeQueryCache;
import dev.ferrum.client.gui.FerrumConfigScreen;
import dev.ferrum.compatibility.Capability;
import dev.ferrum.core.FerrumCommandComponents;
import dev.ferrum.core.FerrumCommonRuntime;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.platform.FerrumPlatform;
import dev.ferrum.profiler.PulseEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Loader-agnostic client runtime shared verbatim by Fabric and NeoForge client adapters.
 */
public final class FerrumClientRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Client");

    private FerrumClientRuntime() {}

    public static FerrumKernel onClientInitialize() {
        FerrumKernel kernel = FerrumCommonRuntime.ensureKernel();
        kernel.markClientEnvironment();
        boolean sodium = kernel.compatibility().isModPresent("sodium");
        LOGGER.info("[Ferrum/Client] Client initialized (loader={}, chunk.render={}, sodium={}, clientNativePolicy={}, boostGuardOnRender={}, hudF3={})",
                FerrumPlatform.get().loaderName(),
                kernel.compatibility().entry(Capability.CHUNK_RENDER).decision(), sodium,
                kernel.config().clientNativePolicy(), kernel.config().shouldGuardClientRenderBoost(),
                kernel.config().hudF3InfoEnabled());
        return kernel;
    }

    public static void onClientChunkChanged() {
        BiomeQueryCache.bumpClientEpoch();
    }

    public static void onClientDisconnectOrStop() {
        BiomeQueryCache.clearAll();
    }

    public static void openConfigScreen(Minecraft mc) {
        if (mc == null) {
            return;
        }
        mc.execute(() -> {
            Screen current = mc.gui.screen();
            Screen parent = (current instanceof ChatScreen) ? null : current;
            mc.gui.setScreen(new FerrumConfigScreen(parent));
        });
    }

    public static Screen createConfigScreen(Screen parent) {
        return new FerrumConfigScreen(parent);
    }

    public static Component formatClientStatus() {
        return FerrumCommandComponents.formatStatus(FerrumCommonRuntime.ensureKernel(), "Client");
    }

    public static Component formatClientCompat() {
        return FerrumCommandComponents.formatCompat(FerrumCommonRuntime.ensureKernel(), "Client");
    }

    public static Component formatClientPulse() {
        PulseEngine.Snapshot s = FerrumCommonRuntime.ensureKernel().pulse().captureSnapshot();
        return FerrumCommandComponents.formatClientPulse(s);
    }

    public static Component resetClientPulse() {
        FerrumCommonRuntime.ensureKernel().pulse().resetWindow();
        return Component.translatableWithFallback(
                "ferrum.cmd.client_reset",
                "[Ferrum Client] Pulse rolling window reset."
        ).withStyle(ChatFormatting.GREEN);
    }
}
