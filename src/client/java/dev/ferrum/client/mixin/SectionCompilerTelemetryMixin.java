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

import java.util.List;

/**
 * Zero-boxing section compile duration telemetry (only applied when Sodium is absent).
 * Supports both vanilla/Fabric 4-arg {@code compile} and NeoForge's 5-arg {@code compile(..., List)} overload.
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerTelemetryMixin {
    @Unique
    private static final ThreadLocal<long[]> FERRUM_START = ThreadLocal.withInitial(() -> new long[1]);

    @Unique
    private static void ferrum$recordStart() {
        PulseEngine pulse = FerrumKernel.pulseOrNull();
        if (pulse != null && pulse.isEnabled()) {
            FERRUM_START.get()[0] = System.nanoTime();
        }
    }

    @Unique
    private static void ferrum$recordEnd() {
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

    @Inject(
            method = "compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;",
            at = @At("HEAD")
    )
    private void ferrum$onCompileHead(
            SectionPos pos,
            RenderSectionRegion region,
            VertexSorting sorting,
            SectionBufferBuilderPack buffers,
            CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        ferrum$recordStart();
    }

    @Inject(
            method = "compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;",
            at = @At("RETURN")
    )
    private void ferrum$onCompileReturn(
            SectionPos pos,
            RenderSectionRegion region,
            VertexSorting sorting,
            SectionBufferBuilderPack buffers,
            CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        ferrum$recordEnd();
    }

    @Inject(
            method = "compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;Ljava/util/List;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;",
            at = @At("HEAD"),
            require = 0
    )
    private void ferrum$onCompileNeoForgeHead(
            SectionPos pos,
            RenderSectionRegion region,
            VertexSorting sorting,
            SectionBufferBuilderPack buffers,
            List<?> additionalRenderers,
            CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        ferrum$recordStart();
    }

    @Inject(
            method = "compile(Lnet/minecraft/core/SectionPos;Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;Lcom/mojang/blaze3d/vertex/VertexSorting;Lnet/minecraft/client/renderer/SectionBufferBuilderPack;Ljava/util/List;)Lnet/minecraft/client/renderer/chunk/SectionCompiler$Results;",
            at = @At("RETURN"),
            require = 0
    )
    private void ferrum$onCompileNeoForgeReturn(
            SectionPos pos,
            RenderSectionRegion region,
            VertexSorting sorting,
            SectionBufferBuilderPack buffers,
            List<?> additionalRenderers,
            CallbackInfoReturnable<SectionCompiler.Results> cir
    ) {
        ferrum$recordEnd();
    }
}
