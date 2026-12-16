package dev.ferrum.fabric;

import com.mojang.brigadier.Command;
import dev.ferrum.client.FerrumClientRuntime;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;

/**
 * Thin Fabric client entrypoint delegating 100% of logic to {@link FerrumClientRuntime}.
 */
public final class FerrumFabricClientMod implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FerrumClientRuntime.onClientInitialize();

        KeyMapping.Category category = KeyMapping.Category.register(FerrumClientRuntime.KEY_CATEGORY_ID);
        for (KeyMapping mapping : FerrumClientRuntime.createKeyMappings(category)) {
            KeyMappingHelper.registerKeyMapping(mapping);
        }

        ClientTickEvents.END_CLIENT_TICK.register(FerrumClientRuntime::onClientTick);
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
                        .then(ClientCommands.literal("doctor").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumClientRuntime.formatClientDoctor());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("hud").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumClientRuntime.togglePulseOverlay());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(ClientCommands.literal("reset").executes(ctx -> {
                            ctx.getSource().sendFeedback(FerrumClientRuntime.resetClientPulse());
                            return Command.SINGLE_SUCCESS;
                        }))));
    }
}
