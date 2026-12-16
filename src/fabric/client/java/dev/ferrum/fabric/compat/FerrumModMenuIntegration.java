package dev.ferrum.fabric.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.ferrum.client.FerrumClientRuntime;

/**
 * Optional Mod Menu integration entrypoint (never class-loaded unless Mod Menu is installed).
 */
public final class FerrumModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return FerrumClientRuntime::createConfigScreen;
    }
}
