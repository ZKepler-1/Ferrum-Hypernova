package dev.ferrum.client.render;

import net.minecraft.client.renderer.DynamicGpuData;

/**
 * Caches immutable full-visibility ChunkSectionInfo records on RenderSection
 * once fade-in completes, eliminating thousands of record allocations per frame.
 */
public interface FerrumRenderSectionCache {
    DynamicGpuData.ChunkSectionInfo ferrum$getOrCreateFullInfo(int x, int y, int z);
}
