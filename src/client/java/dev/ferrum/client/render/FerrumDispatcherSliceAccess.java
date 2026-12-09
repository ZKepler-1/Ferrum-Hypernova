package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.renderer.chunk.SectionMesh;

/**
 * Zero-allocation slice lookup interface on SectionRenderDispatcher (invoked only under copyLock).
 */
public interface FerrumDispatcherSliceAccess {
    final class ScratchSlice {
        public GpuBuffer vertexBuffer;
        public long vertexOffset;
        public GpuBuffer indexBuffer;
        public long indexOffset;
    }

    boolean ferrum$resolveSlice(SectionMesh mesh, int layerOrdinal, boolean needCustomIndex, ScratchSlice out);
}
