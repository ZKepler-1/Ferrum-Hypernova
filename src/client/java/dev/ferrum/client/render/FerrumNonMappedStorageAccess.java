package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * Duck accessor for bulk-writing packed 16-byte chunk section info records {@code [x, y, z, visBits]}
 * directly into {@code DynamicGpuDataStorageNonMapped}'s staging {@code ByteBuffer}.
 */
public interface FerrumNonMappedStorageAccess {
    boolean ferrum$supportsSectionPacking();

    GpuBufferSlice ferrum$writePrimitiveSections(int[] packedXYZW, int sectionCount);
}
