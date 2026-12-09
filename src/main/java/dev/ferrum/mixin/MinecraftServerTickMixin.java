package dev.ferrum.mixin;

import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.PulseEngine;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/**
 * Records exact server tick durations with zero heap allocation on the server thread.
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerTickMixin {
    @Unique
    private long ferrum$tickStartNanos = 0L;

    @Inject(method = "tickServer(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"))
    private void ferrum$onTickStart(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        PulseEngine pulse = FerrumKernel.pulseOrNull();
        if (pulse != null && pulse.isEnabled()) {
            ferrum$tickStartNanos = System.nanoTime();
        }
    }

    @Inject(method = "tickServer(Ljava/util/function/BooleanSupplier;)V", at = @At("RETURN"))
    private void ferrum$onTickEnd(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        long start = ferrum$tickStartNanos;
        if (start > 0L) {
            ferrum$tickStartNanos = 0L;
            PulseEngine pulse = FerrumKernel.pulseOrNull();
            if (pulse != null && pulse.isEnabled()) {
                pulse.recordTickNanos(System.nanoTime() - start);
            }
        }
    }
}
