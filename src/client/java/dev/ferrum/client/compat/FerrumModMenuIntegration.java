package dev.ferrum.client.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.ferrum.client.gui.FerrumConfigScreen;

/**
 * Strictly optional Mod Menu entrypoint. Only loaded by Fabric Loader when Mod Menu is installed.
 */
public final class FerrumModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return FerrumConfigScreen::new;
    }
}
