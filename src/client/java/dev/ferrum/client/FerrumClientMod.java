package dev.ferrum.client;

import com.mojang.brigadier.Command;
import dev.ferrum.FerrumMod;
import dev.ferrum.cache.BiomeQueryCache;
import dev.ferrum.client.gui.FerrumConfigScreen;
import dev.ferrum.compatibility.Capability;
import dev.ferrum.core.FerrumCommandComponents;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.PulseEngine;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-only Fabric entrypoint for Ferrum Hypernova.
 */
public final class FerrumClientMod implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Client");

    @Override
    public void onInitializeClient() {
        FerrumKernel kernel = FerrumMod.ensureKernel();
        kernel.markClientEnvironment();
        boolean sodium = kernel.compatibility().isModPresent("sodium");
        LOGGER.info("[Ferrum/Client] Client initialized (chunk.render={}, sodium={}, clientNativePolicy={}, boostGuardOnRender={}, hudF3={})",
                kernel.compatibility().entry(Capability.CHUNK_RENDER).decision(), sodium,
                kernel.config().clientNativePolicy(), kernel.config().shouldGuardClientRenderBoost(),
                kernel.config().hudF3InfoEnabled());

        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> BiomeQueryCache.bumpClientEpoch());
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> BiomeQueryCache.bumpClientEpoch());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BiomeQueryCache.clearAll());
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> BiomeQueryCache.clearAll());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("ferrumclient")
                        .then(ClientCommands.literal("config").executes(ctx -> {
                            Minecraft mc = ctx.getSource().getClient();
                            mc.execute(() -> {
                                Screen current = mc.gui.screen();
                                Screen parent = (current instanceof ChatScreen) ? null : current;
                                mc.gui.setScreen(new FerrumConfigScreen(parent));
                            });
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("status").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumCommandComponents.formatStatus(kernel, "Client"));
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("compat").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumCommandComponents.formatCompat(kernel, "Client"));
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("pulse").executes(ctx -> {
                            PulseEngine.Snapshot s = kernel.pulse().captureSnapshot();
                            ctx.getSource().sendFeedback(FerrumCommandComponents.formatClientPulse(s));
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("reset").executes(ctx -> {
                            kernel.pulse().resetWindow();
                            ctx.getSource().sendFeedback(Component.translatableWithFallback(
                                    "ferrum.cmd.client_reset",
                                    "[Ferrum Client] Pulse rolling window reset."
                            ).withStyle(ChatFormatting.GREEN));
                            return Command.SINGLE_SUCCESS;
                        }))));
    }
}
