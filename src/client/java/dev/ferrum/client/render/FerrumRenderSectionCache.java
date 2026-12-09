package dev.ferrum.client.render;

import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.chunk.SectionMesh;

/**
 * Direct volatile {@code SectionMesh} mirror (eliminating the {@code AtomicReference} indirection
 * hop without expanding {@code RenderSection} across extra cache lines) plus full-visibility
 * {@code ChunkSectionInfo} caching for the non-indirect fallback path.
 */
public interface FerrumRenderSectionCache {
    SectionMesh ferrum$directMesh();

    DynamicGpuData.ChunkSectionInfo ferrum$getOrCreateFullInfo(int x, int y, int z);
}
