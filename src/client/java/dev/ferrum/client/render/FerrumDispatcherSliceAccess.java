package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.renderer.chunk.SectionMesh;

/**
 * Cold-path slice resolution interface on {@code SectionRenderDispatcher} (invoked only under
 * {@code dispatcher.lock()} on cache miss or for non-standard {@link SectionMesh} implementations).
 */
public interface FerrumDispatcherSliceAccess {
    final class ScratchSlice {
        public GpuBuffer vertexBuffer;
        public long vertexOffset;
        public GpuBuffer indexBuffer;
        public long indexOffset;
    }

    /**
     * Resolves and populates the cached vertex buffer and precomputed {@code baseVertex} on {@code cache}.
     * Returns {@code null} if the vertex allocation is not yet present.
     */
    GpuBuffer ferrum$fillVertexSlice(SectionMesh mesh, FerrumMeshSliceCache cache, int layerOrdinal, int epoch, int vertexSize, int vertexShift);

    /**
     * Resolves and populates the cached custom index buffer and precomputed {@code firstIndex} on {@code slot}.
     * Returns {@code false} if the index allocation is not yet present.
     */
    boolean ferrum$fillIndexSlice(SectionMesh mesh, int layerOrdinal, int epoch, FerrumMeshSliceCache.CustomIndexSlice slot);

    /**
     * Generic uncached resolution path used only for custom {@link SectionMesh} implementations
     * or if more than 3 {@code ChunkSectionLayer} entries are registered.
     */
    boolean ferrum$resolveSlice(SectionMesh mesh, int layerOrdinal, boolean needCustomIndex, ScratchSlice out);
}
