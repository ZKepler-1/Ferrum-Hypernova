package dev.ferrum.fabric;

import dev.ferrum.core.FerrumCommonRuntime;
import dev.ferrum.platform.FerrumPlatform;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/**
 * Thin Fabric common entrypoint delegating 100% of logic to {@link FerrumCommonRuntime}.
 */
public final class FerrumFabricMod implements ModInitializer {
    @Override
    public void onInitialize() {
        FerrumPlatform.register(new FabricPlatformAdapter());
        FerrumCommonRuntime.ensureKernel();

        ServerChunkEvents.CHUNK_LOAD.register((world, chunk, generated) ->
                FerrumCommonRuntime.onServerChunkLoad(generated));
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) ->
                FerrumCommonRuntime.onServerChunkUnload());
        ServerLifecycleEvents.SERVER_STARTED.register(FerrumCommonRuntime::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> FerrumCommonRuntime.onServerStopped());

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                FerrumCommonRuntime.registerServerCommands(dispatcher));
    }
}
