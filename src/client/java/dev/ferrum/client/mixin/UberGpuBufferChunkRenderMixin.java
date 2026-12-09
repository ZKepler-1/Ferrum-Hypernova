package dev.ferrum.client.mixin;

import com.mojang.blaze3d.vertex.UberGpuBuffer;
import dev.ferrum.client.render.FerrumMeshSliceCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;

/**
 * Guarantees FerrumMeshSliceCache entries are immediately invalidated whenever
 * a section mesh allocation is added/replaced, freed, or the parent UberGpuBuffer closes.
 */
@Mixin(UberGpuBuffer.class)
public abstract class UberGpuBufferChunkRenderMixin<T> {

    @Inject(method = "addAllocation", at = @At("HEAD"))
    private <U extends T> void ferrum$onAddAllocation(U key, UberGpuBuffer.UploadCallback<U> callback, ByteBuffer data, CallbackInfoReturnable<Boolean> cir) {
        if (key instanceof FerrumMeshSliceCache cache) {
            cache.ferrum$invalidateSlices();
        }
    }

    @Inject(method = "freeAllocation", at = @At("HEAD"))
    private void ferrum$onFreeAllocation(T key, CallbackInfo ci) {
        if (key instanceof FerrumMeshSliceCache cache) {
            cache.ferrum$invalidateSlices();
        }
    }

    @Inject(method = "close()V", at = @At("HEAD"))
    private void ferrum$onClose(CallbackInfo ci) {
        FerrumMeshSliceCache.bumpGlobalEpoch();
    }
}
