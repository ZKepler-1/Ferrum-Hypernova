package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * Duck accessor for bulk-writing packed 20-byte {@code DrawElementsIndirectCommand} int buffers
 * directly into {@code DynamicGpuDataStorageMapped}'s mapped ring buffer.
 */
public interface FerrumMappedStorageAccess {
    boolean ferrum$supportsCommandPacking();

    GpuBufferSlice[] ferrum$writePrimitiveCommandGroups(PrimitiveDrawGroup[] groups, int groupCount, int totalDraws);
}
