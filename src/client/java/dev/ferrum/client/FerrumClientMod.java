package dev.ferrum.client;

import com.mojang.brigadier.Command;
import dev.ferrum.FerrumMod;
import dev.ferrum.cache.BiomeQueryCache;
import dev.ferrum.compatibility.Capability;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.PulseEngine;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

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
        LOGGER.info("[Ferrum/Client] Client initialized (chunk.render={}, sodium={}, clientNativePolicy={}, boostGuardOnRender={})",
                kernel.compatibility().entry(Capability.CHUNK_RENDER).decision(), sodium,
                kernel.config().clientNativePolicy(), kernel.config().shouldGuardClientRenderBoost());

        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> BiomeQueryCache.bumpClientEpoch());
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> BiomeQueryCache.bumpClientEpoch());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BiomeQueryCache.clearAll());
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> BiomeQueryCache.clearAll());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("ferrumclient")
                        .then(ClientCommands.literal("pulse").executes(ctx -> {
                            PulseEngine.Snapshot s = kernel.pulse().captureSnapshot();
                            String msg = String.format(Locale.ROOT,
                                    "[Ferrum Client] FPS avg=%.1f med=%.1f 1%%low=%.1f | p95=%.2fms p99=%.2fms | sections=%d (avg=%.2fms) | heap=%d MiB | %s",
                                    s.frameStats().averageFps(), s.frameStats().medianFps(), s.frameStats().onePercentLowFps(),
                                    s.frameStats().p95Ms(), s.frameStats().p99Ms(),
                                    s.totalSectionCompiles(), s.sectionCompileStats().averageMs(),
                                    s.memory().heapUsedMiB(), s.bottleneck());
                            ctx.getSource().sendFeedback(Component.literal(msg));
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("reset").executes(ctx -> {
                            kernel.pulse().resetWindow();
                            ctx.getSource().sendFeedback(Component.literal("[Ferrum Client] Pulse rolling window reset."));
                            return Command.SINGLE_SUCCESS;
                        }))));
    }
}
