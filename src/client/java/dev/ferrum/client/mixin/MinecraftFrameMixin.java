package dev.ferrum.client.mixin;

import dev.ferrum.client.benchmark.ClientBenchmarkRunner;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.PulseEngine;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Records inter-frame wall-clock intervals at the tail of Minecraft#renderFrame(boolean).
 * Zero allocations and single-writer release store on the render thread.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftFrameMixin {
    @Unique
    private long ferrum$lastFrameEndNanos = 0L;

    @Inject(method = "renderFrame(Z)V", at = @At("TAIL"))
    private void ferrum$onRenderFrameEnd(boolean renderLevel, CallbackInfo ci) {
        long now = System.nanoTime();
        long prev = ferrum$lastFrameEndNanos;
        ferrum$lastFrameEndNanos = now;
        if (prev <= 0L) {
            return;
        }
        long interval = now - prev;
        PulseEngine pulse = FerrumKernel.pulseOrNull();
        if (pulse != null && pulse.isEnabled()) {
            pulse.recordFrameIntervalNanos(interval);
        }
        if (ClientBenchmarkRunner.isEnabled()) {
            ClientBenchmarkRunner.onFrameEnd((Minecraft) (Object) this, interval);
        }
    }
}
