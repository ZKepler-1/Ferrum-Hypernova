package dev.ferrum.neoforge;

import com.mojang.brigadier.Command;
import dev.ferrum.client.FerrumClientRuntime;
import dev.ferrum.core.FerrumKernel;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * Thin NeoForge client-only entrypoint delegating 100% of logic to {@link FerrumClientRuntime}
 * and wiring {@code FerrumConfigScreen} directly into NeoForge's native Mods -> Config button.
 */
@Mod(value = FerrumKernel.MOD_ID, dist = Dist.CLIENT)
public final class FerrumNeoForgeClient {
    public FerrumNeoForgeClient(IEventBus modBus, ModContainer container) {
        FerrumClientRuntime.onClientInitialize();

        container.registerExtensionPoint(
                IConfigScreenFactory.class,
                (modContainer, parent) -> FerrumClientRuntime.createConfigScreen(parent)
        );

        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            KeyMapping.Category category = new KeyMapping.Category(FerrumClientRuntime.KEY_CATEGORY_ID);
            event.registerCategory(category);
            for (KeyMapping mapping : FerrumClientRuntime.createKeyMappings(category)) {
                event.register(mapping);
            }
        });

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) ->
                FerrumClientRuntime.onClientTick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> {
            if (event.getLevel().isClientSide()) {
                FerrumClientRuntime.onClientChunkChanged();
            }
        });
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) {
                FerrumClientRuntime.onClientChunkChanged();
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) ->
                FerrumClientRuntime.onClientDisconnectOrStop());

        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
                event.getDispatcher().register(Commands.literal("ferrumclient")
                        .then(Commands.literal("config").executes(ctx -> {
                            FerrumClientRuntime.openConfigScreen(Minecraft.getInstance());
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("status").executes(ctx -> {
                            ctx.getSource().sendSuccess(FerrumClientRuntime::formatClientStatus, false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("compat").executes(ctx -> {
                            ctx.getSource().sendSuccess(FerrumClientRuntime::formatClientCompat, false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("pulse").executes(ctx -> {
                            ctx.getSource().sendSuccess(FerrumClientRuntime::formatClientPulse, false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("doctor").executes(ctx -> {
                            ctx.getSource().sendSuccess(FerrumClientRuntime::formatClientDoctor, false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("hud").executes(ctx -> {
                            ctx.getSource().sendSuccess(FerrumClientRuntime::togglePulseOverlay, false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("reset").executes(ctx -> {
                            ctx.getSource().sendSuccess(FerrumClientRuntime::resetClientPulse, false);
                            return Command.SINGLE_SUCCESS;
                        }))));
    }
}
