package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * Duck accessor exposing zero-allocation primitive indirect terrain upload on {@code DynamicGpuData}.
 */
public interface FerrumDynamicGpuDataAccess {
    boolean ferrum$supportsPrimitiveIndirect();

    GpuBufferSlice ferrum$writeChunkSectionsInts(int[] packedXYZW, int sectionCount);

    GpuBufferSlice[] ferrum$writeChunkCommandGroups(PrimitiveDrawGroup[] groups, int groupCount, int totalDraws);
}
