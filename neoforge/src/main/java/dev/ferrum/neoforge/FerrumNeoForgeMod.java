package dev.ferrum.neoforge;

import dev.ferrum.core.FerrumCommonRuntime;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.platform.FerrumPlatform;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Thin NeoForge common entrypoint delegating 100% of logic to {@link FerrumCommonRuntime}.
 */
@Mod(FerrumKernel.MOD_ID)
public final class FerrumNeoForgeMod {
    public FerrumNeoForgeMod(IEventBus modBus, ModContainer container) {
        FerrumPlatform.register(new NeoForgePlatformAdapter());
        FerrumCommonRuntime.ensureKernel();

        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) ->
                FerrumCommonRuntime.registerServerCommands(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> {
            if (!event.getLevel().isClientSide()) {
                FerrumCommonRuntime.onServerChunkLoad(event.isNewChunk());
            }
        });
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event) -> {
            if (!event.getLevel().isClientSide()) {
                FerrumCommonRuntime.onServerChunkUnload();
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) ->
                FerrumCommonRuntime.onServerStarted(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) ->
                FerrumCommonRuntime.onServerStopped());
    }
}
