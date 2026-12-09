package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.chunk.SectionMesh;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Direct-indexed per-layer draw and GPU buffer slice cache attached to CompiledSectionMesh.
 * Invalidated on mesh close, UberGpuBuffer free/add, and global buffer-close epoch bump.
 */
public interface FerrumMeshSliceCache {
    AtomicInteger GLOBAL_BUFFER_EPOCH = new AtomicInteger(1);

    static void bumpGlobalEpoch() {
        GLOBAL_BUFFER_EPOCH.incrementAndGet();
    }

    static int currentGlobalEpoch() {
        return GLOBAL_BUFFER_EPOCH.get();
    }

    SectionMesh.SectionDraw ferrum$getDrawFast(int layerOrdinal);

    GpuBuffer ferrum$getCachedVertexBuffer(int layerOrdinal, int expectedEpoch);

    long ferrum$getCachedVertexOffset(int layerOrdinal);

    void ferrum$cacheVertexSlice(int layerOrdinal, int epoch, GpuBuffer buffer, long offset);

    GpuBuffer ferrum$getCachedIndexBuffer(int layerOrdinal, int expectedEpoch);

    long ferrum$getCachedIndexOffset(int layerOrdinal);

    void ferrum$cacheIndexSlice(int layerOrdinal, int epoch, GpuBuffer buffer, long offset);

    DynamicGpuData.IndexedDraw ferrum$getOrCreateIndexedDraw(int layerOrdinal, int indexCount, int firstIndex, int baseVertex, int baseInstance);

    void ferrum$invalidateSlices();
}
