package dev.ferrum.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import dev.ferrum.client.render.FerrumMeshSliceCache;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.TranslucencyPointOfView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Stores direct-indexed SectionDraw and uploaded GPU buffer slice caches on CompiledSectionMesh,
 * avoiding repeated EnumMap and UberGpuBuffer HashMap lookups every frame.
 */
@Mixin(CompiledSectionMesh.class)
public abstract class CompiledSectionMeshChunkRenderMixin implements FerrumMeshSliceCache {
    @Unique
    private static ChunkSectionLayer[] ferrum$layers;

    @Shadow
    @Final
    private Map<ChunkSectionLayer, SectionMesh.SectionDraw> draws;

    @Unique
    private final SectionMesh.SectionDraw[] ferrum$drawArray = new SectionMesh.SectionDraw[3];
    @Unique
    private final GpuBuffer[] ferrum$vb = new GpuBuffer[3];
    @Unique
    private final long[] ferrum$vbOffset = new long[3];
    @Unique
    private final int[] ferrum$vbEpoch = new int[3];
    @Unique
    private final GpuBuffer[] ferrum$ib = new GpuBuffer[3];
    @Unique
    private final long[] ferrum$ibOffset = new long[3];
    @Unique
    private final int[] ferrum$ibEpoch = new int[3];
    @Unique
    private final DynamicGpuData.IndexedDraw[] ferrum$lastIndexedDraw = new DynamicGpuData.IndexedDraw[3];

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$populateDrawArray(TranslucencyPointOfView pov, SectionCompiler.Results results, long startNs, CallbackInfo ci) {
        ChunkSectionLayer[] layers = ferrum$layers;
        if (layers == null) {
            layers = ChunkSectionLayer.values();
            ferrum$layers = layers;
        }
        int n = Math.min(layers.length, ferrum$drawArray.length);
        for (int i = 0; i < n; i++) {
            ferrum$drawArray[i] = this.draws.get(layers[i]);
        }
    }

    @Inject(method = "close()V", at = @At("HEAD"))
    private void ferrum$clearOnClose(CallbackInfo ci) {
        for (int i = 0; i < ferrum$drawArray.length; i++) {
            ferrum$drawArray[i] = null;
        }
        ferrum$invalidateSlices();
    }

    @Override
    public SectionMesh.SectionDraw ferrum$getDrawFast(int layerOrdinal) {
        return ferrum$drawArray[layerOrdinal];
    }

    @Override
    public GpuBuffer ferrum$getCachedVertexBuffer(int layerOrdinal, int expectedEpoch) {
        return ferrum$vbEpoch[layerOrdinal] == expectedEpoch ? ferrum$vb[layerOrdinal] : null;
    }

    @Override
    public long ferrum$getCachedVertexOffset(int layerOrdinal) {
        return ferrum$vbOffset[layerOrdinal];
    }

    @Override
    public void ferrum$cacheVertexSlice(int layerOrdinal, int epoch, GpuBuffer buffer, long offset) {
        ferrum$vb[layerOrdinal] = buffer;
        ferrum$vbOffset[layerOrdinal] = offset;
        ferrum$vbEpoch[layerOrdinal] = epoch;
    }

    @Override
    public GpuBuffer ferrum$getCachedIndexBuffer(int layerOrdinal, int expectedEpoch) {
        return ferrum$ibEpoch[layerOrdinal] == expectedEpoch ? ferrum$ib[layerOrdinal] : null;
    }

    @Override
    public long ferrum$getCachedIndexOffset(int layerOrdinal) {
        return ferrum$ibOffset[layerOrdinal];
    }

    @Override
    public void ferrum$cacheIndexSlice(int layerOrdinal, int epoch, GpuBuffer buffer, long offset) {
        ferrum$ib[layerOrdinal] = buffer;
        ferrum$ibOffset[layerOrdinal] = offset;
        ferrum$ibEpoch[layerOrdinal] = epoch;
    }

    @Override
    public DynamicGpuData.IndexedDraw ferrum$getOrCreateIndexedDraw(int layerOrdinal, int indexCount, int firstIndex, int baseVertex, int baseInstance) {
        DynamicGpuData.IndexedDraw prev = ferrum$lastIndexedDraw[layerOrdinal];
        if (prev != null
                && prev.baseInstance() == baseInstance
                && prev.baseVertex() == baseVertex
                && prev.firstIndex() == firstIndex
                && prev.indexCount() == indexCount) {
            return prev;
        }
        DynamicGpuData.IndexedDraw created = new DynamicGpuData.IndexedDraw(indexCount, 1, firstIndex, baseVertex, baseInstance);
        ferrum$lastIndexedDraw[layerOrdinal] = created;
        return created;
    }

    @Override
    public void ferrum$invalidateSlices() {
        for (int i = 0; i < ferrum$vb.length; i++) {
            ferrum$vb[i] = null;
            ferrum$vbEpoch[i] = 0;
            ferrum$ib[i] = null;
            ferrum$ibEpoch[i] = 0;
            ferrum$lastIndexedDraw[i] = null;
        }
    }
}
