package dev.ferrum.fabric;

import com.mojang.brigadier.Command;
import dev.ferrum.client.FerrumClientRuntime;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

/**
 * Thin Fabric client entrypoint delegating 100% of logic to {@link FerrumClientRuntime}.
 */
public final class FerrumFabricClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FerrumClientRuntime.onClientInitialize();

        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> FerrumClientRuntime.onClientChunkChanged());
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> FerrumClientRuntime.onClientChunkChanged());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> FerrumClientRuntime.onClientDisconnectOrStop());
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> FerrumClientRuntime.onClientDisconnectOrStop());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("ferrumclient")
                        .then(ClientCommands.literal("config").executes(ctx -> {
                            FerrumClientRuntime.openConfigScreen(ctx.getSource().getClient());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("status").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumClientRuntime.formatClientStatus());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("compat").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumClientRuntime.formatClientCompat());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("pulse").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumClientRuntime.formatClientPulse());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("reset").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumClientRuntime.resetClientPulse());
                            return Command.SINGLE_SUCCESS;
                        }))));
    }
}
