package dev.ferrum.mixin;

import dev.ferrum.worldgen.FerrumSamplerContextAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes a vanilla MC 26.3 pool leak where {@link NoiseChunk#close()} returned {@code bufferPool}
 * to {@code RandomState} without closing the {@code ScopedDensityBuffer}s stored inside
 * {@code SamplerContext.cacheCells}, causing repeated multi-hundred-kilobyte {@code float[]}
 * allocations on every generated chunk ({@code 11.42%} of vanilla flight allocation pressure).
 */
@Mixin(NoiseChunk.class)
public abstract class NoiseChunkWorldgenMixin {
    @Unique
    private SamplerContext ferrum$samplerContext;

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/densityfunction/SamplerContext$Builder;build()Lnet/minecraft/world/level/levelgen/densityfunction/SamplerContext;"
        )
    )
    private SamplerContext ferrum$captureSamplerContext(SamplerContext.Builder builder) {
        SamplerContext ctx = builder.build();
        this.ferrum$samplerContext = ctx;
        return ctx;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ferrum$releaseCachedBuffersBeforePoolReturn(CallbackInfo ci) {
        SamplerContext ctx = this.ferrum$samplerContext;
        if (ctx != null) {
            this.ferrum$samplerContext = null;
            ((FerrumSamplerContextAccess) (Object) ctx).ferrum$releaseCachedBuffers();
        }
    }
}
