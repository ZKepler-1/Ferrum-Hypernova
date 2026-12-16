package dev.ferrum.neoforge;

import dev.ferrum.platform.FerrumPlatform;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

import java.nio.file.Path;

/**
 * NeoForge platform implementation exposed via {@link java.util.ServiceLoader}.
 * Works both during early Mixin plugin bootstrap (via {@link LoadingModList}) and after mod init.
 */
public final class NeoForgePlatformAdapter implements FerrumPlatform.Adapter {
    @Override
    public String loaderName() {
        return "NeoForge";
    }

    @Override
    @SuppressWarnings("removal")
    public boolean isModLoaded(String modId) {
        try {
            ModList modList = ModList.get();
            if (modList != null) {
                return modList.isLoaded(modId);
            }
        } catch (Throwable ignored) {}
        try {
            LoadingModList loading = LoadingModList.get();
            return loading != null && loading.getModFileById(modId) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    @SuppressWarnings("removal")
    public String modVersion(String modId) {
        try {
            ModList modList = ModList.get();
            if (modList != null) {
                return modList.getModContainerById(modId)
                        .map(c -> c.getModInfo().getVersion().toString())
                        .orElse(null);
            }
        } catch (Throwable ignored) {}
        try {
            LoadingModList loading = LoadingModList.get();
            if (loading == null) return null;
            ModFileInfo info = loading.getModFileById(modId);
            if (info == null) return null;
            for (IModInfo mod : info.getMods()) {
                if (modId.equals(mod.getModId())) {
                    return mod.getVersion().toString();
                }
            }
            return "installed";
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public Path configDir() {
        try {
            Path p = FMLPaths.CONFIGDIR.get();
            return p != null ? p : Path.of("config");
        } catch (Throwable t) {
            return Path.of("config");
        }
    }

    @Override
    public Path gameDir() {
        try {
            Path p = FMLPaths.GAMEDIR.get();
            return p != null ? p : Path.of(".");
        } catch (Throwable t) {
            return Path.of(".");
        }
    }
}
