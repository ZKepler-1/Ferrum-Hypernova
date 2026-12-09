package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.IndexType;
import net.minecraft.client.renderer.DynamicGpuData;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Contiguous inline per-layer draw metadata and GPU buffer slice cache attached to
 * {@code CompiledSectionMesh}. Replaces 8 separate 3-element arrays with flat fields on the mesh
 * object (-228 B/mesh, zero extra array allocations for solid/cutout meshes) and eliminates
 * repeated dependent pointer chases during {@code LevelRenderer.extractSectionDrawGroups}.
 *
 * <p>Layer mask encoding:
 * <ul>
 *   <li>Bits 0..2: layer ordinal {@code i} has a draw.</li>
 *   <li>Bits 3..5: layer ordinal {@code i} uses a custom index buffer.</li>
 * </ul>
 */
public interface FerrumMeshSliceCache {
    AtomicInteger GLOBAL_BUFFER_EPOCH = new AtomicInteger(1);

    final class CustomIndexSlice {
        public final IndexType indexType;
        public GpuBuffer buffer;
        public int firstIndex;
        public int epoch;

        public CustomIndexSlice(IndexType indexType) {
            this.indexType = indexType;
        }
    }

    static void bumpGlobalEpoch() {
        GLOBAL_BUFFER_EPOCH.incrementAndGet();
    }

    static int currentGlobalEpoch() {
        return GLOBAL_BUFFER_EPOCH.get();
    }

    int ferrum$layerMask();

    int ferrum$ic0();
    int ferrum$ic1();
    int ferrum$ic2();

    GpuBuffer ferrum$vb0(int expectedEpoch);
    GpuBuffer ferrum$vb1(int expectedEpoch);
    GpuBuffer ferrum$vb2(int expectedEpoch);

    int ferrum$bv0();
    int ferrum$bv1();
    int ferrum$bv2();

    void ferrum$cacheVertexSlice(int layerOrdinal, int epoch, GpuBuffer buffer, int baseVertex);

    CustomIndexSlice ferrum$customIndexSlice(int layerOrdinal);

    DynamicGpuData.IndexedDraw ferrum$indexedDraw0(int indexCount, int baseVertex, int baseInstance);
    DynamicGpuData.IndexedDraw ferrum$indexedDraw1(int indexCount, int baseVertex, int baseInstance);
    DynamicGpuData.IndexedDraw ferrum$indexedDraw2(int indexCount, int firstIndex, int baseVertex, int baseInstance);

    DynamicGpuData.IndexedDraw ferrum$indexedDrawCustom(int layerOrdinal, int indexCount, int firstIndex, int baseVertex, int baseInstance);

    void ferrum$invalidateSlices();
}
