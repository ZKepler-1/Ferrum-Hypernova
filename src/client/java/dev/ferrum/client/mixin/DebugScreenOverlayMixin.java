package dev.ferrum.client.mixin;

import dev.ferrum.client.hud.FerrumF3Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Appends Ferrum Hypernova's cached single-line status string to the left F3 column
 * when the debug overlay is visible and {@code hud.f3Info=true}.
 * Zero work and zero allocations when F3 is closed or the option is disabled.
 */
@Mixin(DebugScreenOverlay.class)
public abstract class DebugScreenOverlayMixin {
    @Shadow
    public abstract boolean showDebugScreen();

    @Inject(
            method = "extractLines(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/util/List;ZI)V",
            at = @At("HEAD")
    )
    private void ferrum$appendF3Line(GuiGraphicsExtractor graphics, List<String> lines, boolean left, int width, CallbackInfo ci) {
        if (left && this.showDebugScreen()) {
            String line = FerrumF3Hud.lineOrNull();
            if (line != null) {
                lines.add(line);
            }
        }
    }
}
