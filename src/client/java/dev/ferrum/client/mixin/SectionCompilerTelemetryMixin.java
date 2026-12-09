package dev.ferrum.client.mixin;

import com.mojang.blaze3d.vertex.VertexSorting;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.PulseEngine;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Zero-boxing section compile duration telemetry (only applied when Sodium is absent).
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerTelemetryMixin {
    @Unique
    private static final ThreadLocal<long[]> FERRUM_START = ThreadLocal.withInitial(() -> new long[1]);

    @Inject(method = "compile", at = @At("HEAD"))
    private void ferrum$onCompileHead(
            SectionPos pos,
            RenderSectionRegion region,
            VertexSorting sorting,
            SectionBufferBuilderPack buffers,
            CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        PulseEngine pulse = FerrumKernel.pulseOrNull();
        if (pulse != null && pulse.isEnabled()) {
            FERRUM_START.get()[0] = System.nanoTime();
        }
    }

    @Inject(method = "compile", at = @At("RETURN"))
    private void ferrum$onCompileReturn(
            SectionPos pos,
            RenderSectionRegion region,
            VertexSorting sorting,
            SectionBufferBuilderPack buffers,
            CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        PulseEngine pulse = FerrumKernel.pulseOrNull();
        if (pulse != null && pulse.isEnabled()) {
            long[] slot = FERRUM_START.get();
            long start = slot[0];
            if (start > 0L) {
                slot[0] = 0L;
                pulse.recordSectionCompileNanos(System.nanoTime() - start);
            }
        }
    }
}
