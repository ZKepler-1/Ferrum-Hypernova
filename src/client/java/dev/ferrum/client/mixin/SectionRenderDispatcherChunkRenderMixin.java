package dev.ferrum.client.mixin;

import com.mojang.blaze3d.vertex.TlsfAllocator;
import com.mojang.blaze3d.vertex.UberGpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import dev.ferrum.client.render.FerrumDispatcherSliceAccess;
import dev.ferrum.client.render.FerrumMeshSliceCache;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Direct-array UberGpuBuffer access + zero-allocation slice resolution for SectionRenderDispatcher.
 */
@Mixin(SectionRenderDispatcher.class)
public abstract class SectionRenderDispatcherChunkRenderMixin implements FerrumDispatcherSliceAccess {
    @Shadow
    @Final
    private Map<ChunkSectionLayer, SectionRenderDispatcher.SectionUberBuffers> chunkUberBuffers;

    @Unique
    private SectionRenderDispatcher.SectionUberBuffers[] ferrum$buffersByLayer;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$indexUberBuffers(CallbackInfo ci) {
        ChunkSectionLayer[] layers = ChunkSectionLayer.values();
        SectionRenderDispatcher.SectionUberBuffers[] arr =
                new SectionRenderDispatcher.SectionUberBuffers[layers.length];
        for (int i = 0; i < layers.length; i++) {
            arr[i] = this.chunkUberBuffers.get(layers[i]);
        }
        this.ferrum$buffersByLayer = arr;
    }

    @Override
    public boolean ferrum$resolveSlice(SectionMesh mesh, int layerOrdinal, boolean needCustomIndex, ScratchSlice out) {
        int epoch = FerrumMeshSliceCache.currentGlobalEpoch();
        FerrumMeshSliceCache cache = (mesh instanceof FerrumMeshSliceCache c) ? c : null;

        GpuBuffer vb = cache != null ? cache.ferrum$getCachedVertexBuffer(layerOrdinal, epoch) : null;
        long vbOffset;
        if (vb != null) {
            vbOffset = cache.ferrum$getCachedVertexOffset(layerOrdinal);
        } else {
            SectionRenderDispatcher.SectionUberBuffers layerBufs = this.ferrum$buffersByLayer[layerOrdinal];
            UberGpuBuffer<SectionMesh> vUber = layerBufs.vertexBuffer;
            TlsfAllocator.Allocation vAlloc = vUber.getAllocation(mesh);
            if (vAlloc == null) {
                return false;
            }
            vbOffset = vAlloc.getOffsetFromHeap();
            vb = vUber.getGpuBuffer(vAlloc);
            if (cache != null && vb != null) {
                cache.ferrum$cacheVertexSlice(layerOrdinal, epoch, vb, vbOffset);
            }
        }

        out.vertexBuffer = vb;
        out.vertexOffset = vbOffset;

        if (!needCustomIndex) {
            out.indexBuffer = null;
            out.indexOffset = 0L;
            return true;
        }

        GpuBuffer ib = cache != null ? cache.ferrum$getCachedIndexBuffer(layerOrdinal, epoch) : null;
        if (ib != null) {
            out.indexBuffer = ib;
            out.indexOffset = cache.ferrum$getCachedIndexOffset(layerOrdinal);
            return true;
        }

        SectionRenderDispatcher.SectionUberBuffers layerBufs = this.ferrum$buffersByLayer[layerOrdinal];
        UberGpuBuffer<SectionMesh> iUber = layerBufs.indexBuffer;
        TlsfAllocator.Allocation iAlloc = iUber.getAllocation(mesh);
        if (iAlloc == null) {
            out.indexBuffer = null;
            out.indexOffset = 0L;
            return false;
        }
        long ibOffset = iAlloc.getOffsetFromHeap();
        ib = iUber.getGpuBuffer(iAlloc);
        if (ib == null) {
            out.indexBuffer = null;
            out.indexOffset = 0L;
            return false;
        }
        if (cache != null) {
            cache.ferrum$cacheIndexSlice(layerOrdinal, epoch, ib, ibOffset);
        }
        out.indexBuffer = ib;
        out.indexOffset = ibOffset;
        return true;
    }
}
