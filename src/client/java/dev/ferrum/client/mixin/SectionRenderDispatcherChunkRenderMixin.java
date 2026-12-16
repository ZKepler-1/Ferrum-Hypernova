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
 * Direct-array {@link UberGpuBuffer} access + cold-path slice cache population for
 * {@link SectionRenderDispatcher}.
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
    public GpuBuffer ferrum$fillVertexSlice(SectionMesh mesh, FerrumMeshSliceCache cache, int layerOrdinal, int epoch, int vertexSize, int vertexShift) {
        UberGpuBuffer<SectionMesh> vUber = this.ferrum$buffersByLayer[layerOrdinal].vertexBuffer();
        TlsfAllocator.Allocation vAlloc = vUber.getAllocation(mesh);
        if (vAlloc == null) {
            return null;
        }
        long offset = vAlloc.getOffsetFromHeap();
        GpuBuffer vb = vUber.getGpuBuffer(vAlloc);
        if (vb == null) {
            return null;
        }
        int baseVertex = vertexShift >= 0 ? (int) (offset >>> vertexShift) : (int) (offset / vertexSize);
        cache.ferrum$cacheVertexSlice(layerOrdinal, epoch, vb, baseVertex);
        return vb;
    }

    @Override
    public boolean ferrum$fillIndexSlice(SectionMesh mesh, int layerOrdinal, int epoch, FerrumMeshSliceCache.CustomIndexSlice slot) {
        UberGpuBuffer<SectionMesh> iUber = this.ferrum$buffersByLayer[layerOrdinal].indexBuffer();
        TlsfAllocator.Allocation iAlloc = iUber.getAllocation(mesh);
        if (iAlloc == null) {
            return false;
        }
        long offset = iAlloc.getOffsetFromHeap();
        GpuBuffer ib = iUber.getGpuBuffer(iAlloc);
        if (ib == null) {
            return false;
        }
        int stride = slot.indexType.bytes;
        slot.firstIndex = (stride == 2) ? (int) (offset >>> 1)
                : (stride == 4) ? (int) (offset >>> 2)
                : (int) (offset / stride);
        slot.buffer = ib;
        slot.epoch = epoch;
        return true;
    }

    @Override
    public boolean ferrum$resolveSlice(SectionMesh mesh, int layerOrdinal, boolean needCustomIndex, ScratchSlice out) {
        SectionRenderDispatcher.SectionUberBuffers layerBufs = this.ferrum$buffersByLayer[layerOrdinal];
        UberGpuBuffer<SectionMesh> vUber = layerBufs.vertexBuffer();
        TlsfAllocator.Allocation vAlloc = vUber.getAllocation(mesh);
        if (vAlloc == null) {
            return false;
        }
        GpuBuffer vb = vUber.getGpuBuffer(vAlloc);
        if (vb == null) {
            return false;
        }
        out.vertexBuffer = vb;
        out.vertexOffset = vAlloc.getOffsetFromHeap();
        if (!needCustomIndex) {
            out.indexBuffer = null;
            out.indexOffset = 0L;
            return true;
        }
        UberGpuBuffer<SectionMesh> iUber = layerBufs.indexBuffer();
        TlsfAllocator.Allocation iAlloc = iUber.getAllocation(mesh);
        if (iAlloc == null) {
            return false;
        }
        GpuBuffer ib = iUber.getGpuBuffer(iAlloc);
        if (ib == null) {
            return false;
        }
        out.indexBuffer = ib;
        out.indexOffset = iAlloc.getOffsetFromHeap();
        return true;
    }
}
