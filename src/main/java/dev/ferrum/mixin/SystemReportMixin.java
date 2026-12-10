package dev.ferrum.mixin;

import dev.ferrum.core.FerrumDiagnostics;
import net.minecraft.SystemReport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a compact, crash-safe "Ferrum Hypernova" entry to Minecraft's {@link SystemReport}.
 * Always active (including passthrough mode) with zero runtime frame/tick cost.
 */
@Mixin(SystemReport.class)
public abstract class SystemReportMixin {
    @Shadow
    public abstract void setDetail(String identifier, String value);

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$appendSystemReportDetail(CallbackInfo ci) {
        this.setDetail("Ferrum Hypernova", FerrumDiagnostics.formatSystemReportEntry());
    }
}
