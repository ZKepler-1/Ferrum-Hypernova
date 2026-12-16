package dev.ferrum.fabric;

import dev.ferrum.platform.FerrumPlatform;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

/**
 * Fabric Loader platform implementation exposed via {@link java.util.ServiceLoader}.
 * Handles uninitialized-loader JUnit environments safely by falling back to local paths.
 */
public final class FabricPlatformAdapter implements FerrumPlatform.Adapter {
    @Override
    public String loaderName() {
        return "Fabric";
    }

    @Override
    public boolean isModLoaded(String modId) {
        try {
            return FabricLoader.getInstance().isModLoaded(modId);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public String modVersion(String modId) {
        try {
            return FabricLoader.getInstance()
                    .getModContainer(modId)
                    .map(c -> c.getMetadata().getVersion().getFriendlyString())
                    .orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public Path configDir() {
        try {
            Path dir = FabricLoader.getInstance().getConfigDir();
            return dir != null ? dir : Path.of("config");
        } catch (Throwable t) {
            return Path.of("config");
        }
    }

    @Override
    public Path gameDir() {
        try {
            Path dir = FabricLoader.getInstance().getGameDir();
            return dir != null ? dir : Path.of(".");
        } catch (Throwable t) {
            return Path.of(".");
        }
    }
}
