package dev.ferrum.client.mixin;

import dev.ferrum.client.hud.FerrumPulseHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders Ferrum's optional top-left Pulse mini-HUD pill + 48-frame sparkline at the end of HUD extraction.
 * Immediately returns on a single boolean check when {@code hud.pulseOverlay=false} (default),
 * when F1 hides the HUD, or when F3 debug overlay is open.
 */
@Mixin(Hud.class)
public abstract class HudPulseOverlayMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private boolean isHidden;

    @Shadow
    @Final
    private DebugScreenOverlay debugOverlay;

    @Shadow
    public abstract Font getFont();

    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("TAIL")
    )
    private void ferrum$renderPulseOverlay(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!FerrumPulseHud.isOverlayActive()
                || this.isHidden
                || this.debugOverlay.showDebugScreen()
                || this.minecraft.level == null) {
            return;
        }
        FerrumPulseHud.extractRenderState(graphics, this.getFont());
    }
}
