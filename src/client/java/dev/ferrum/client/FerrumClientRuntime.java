package dev.ferrum.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.ferrum.cache.BiomeQueryCache;
import dev.ferrum.client.gui.FerrumConfigScreen;
import dev.ferrum.compatibility.Capability;
import dev.ferrum.core.FerrumCommandComponents;
import dev.ferrum.core.FerrumCommonRuntime;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.platform.FerrumPlatform;
import dev.ferrum.profiler.PulseEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * Loader-agnostic client runtime shared verbatim by Fabric and NeoForge client adapters.
 */
public final class FerrumClientRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Client");
    public static final Identifier KEY_CATEGORY_ID = Identifier.fromNamespaceAndPath(FerrumKernel.MOD_ID, "general");

    private static KeyMapping openConfigKey;
    private static KeyMapping togglePulseHudKey;

    private FerrumClientRuntime() {}

    public static FerrumKernel onClientInitialize() {
        FerrumKernel kernel = FerrumCommonRuntime.ensureKernel();
        kernel.markClientEnvironment();
        boolean sodium = kernel.compatibility().isModPresent("sodium");
        LOGGER.info("[Ferrum/Client] Client initialized (loader={}, chunk.render={}, sodium={}, clientNativePolicy={}, boostGuardOnRender={}, hudF3={}, pulseHud={})",
                FerrumPlatform.get().loaderName(),
                kernel.compatibility().entry(Capability.CHUNK_RENDER).decision(), sodium,
                kernel.config().clientNativePolicy(), kernel.config().shouldGuardClientRenderBoost(),
                kernel.config().hudF3InfoEnabled(), kernel.config().hudPulseOverlayEnabled());
        return kernel;
    }

    /**
     * Creates unbound-by-default Ferrum key mappings so large modpacks never experience key conflicts.
     */
    public static KeyMapping[] createKeyMappings(KeyMapping.Category category) {
        if (openConfigKey == null) {
            openConfigKey = new KeyMapping(
                    "key.ferrum.open_config",
                    InputConstants.Type.KEYBOARD,
                    InputConstants.UNKNOWN.getValue(),
                    category
            );
        }
        if (togglePulseHudKey == null) {
            togglePulseHudKey = new KeyMapping(
                    "key.ferrum.toggle_pulse_hud",
                    InputConstants.Type.KEYBOARD,
                    InputConstants.UNKNOWN.getValue(),
                    category
            );
        }
        return new KeyMapping[]{openConfigKey, togglePulseHudKey};
    }

    public static void onClientTick(Minecraft mc) {
        if (mc == null) {
            return;
        }
        if (openConfigKey != null) {
            while (openConfigKey.consumeClick()) {
                openConfigScreen(mc);
            }
        }
        if (togglePulseHudKey != null) {
            while (togglePulseHudKey.consumeClick()) {
                Component feedback = togglePulseOverlay();
                if (mc.level != null) {
                    mc.gui.chatListener().handleSystemMessage(feedback, false);
                }
            }
        }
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

    public static Component formatClientDoctor() {
        FerrumKernel k = FerrumCommonRuntime.ensureKernel();
        return FerrumCommandComponents.formatDoctor(k, k.pulse().captureSnapshot(), "Client");
    }

    public static Component togglePulseOverlay() {
        FerrumKernel k = FerrumCommonRuntime.ensureKernel();
        boolean next = !k.config().hudPulseOverlayEnabled();
        k.config().setHudPulseOverlayEnabled(next);
        k.applyLiveConfig();
        if (k.configPath() != null) {
            try {
                k.config().save(k.configPath());
            } catch (IOException e) {
                LOGGER.warn("[Ferrum/Client] Failed to persist pulse HUD toggle: {}", e.getMessage());
            }
        }
        return Component.translatableWithFallback(
                next ? "ferrum.cmd.hud_enabled" : "ferrum.cmd.hud_disabled",
                next ? "[Ferrum] Pulse Mini-HUD enabled (hides automatically on F1/F3)."
                        : "[Ferrum] Pulse Mini-HUD disabled (zero render overhead)."
        ).withStyle(next ? ChatFormatting.AQUA : ChatFormatting.GRAY);
    }

    public static Component resetClientPulse() {
        FerrumCommonRuntime.ensureKernel().pulse().resetWindow();
        return Component.translatableWithFallback(
                "ferrum.cmd.client_reset",
                "[Ferrum Client] Pulse rolling window reset."
        ).withStyle(ChatFormatting.GREEN);
    }
}
