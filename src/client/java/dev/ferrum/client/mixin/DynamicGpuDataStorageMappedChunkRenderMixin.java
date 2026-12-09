package dev.ferrum.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.ferrum.client.render.FerrumMappedStorageAccess;
import dev.ferrum.client.render.PrimitiveDrawGroup;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Bulk-copies packed 20-byte indirect draw commands sequentially into mapped GPU ring-buffer
 * memory using {@link MemorySegment#copy}, keeping CPU write-combining buffers full even for
 * reversed translucent draw runs (reversed in a reusable L1/L2 staging {@code int[]} first).
 * Automatically disabled when Sodium is installed.
 */
@Mixin(DynamicGpuDataStorageMapped.class)
public abstract class DynamicGpuDataStorageMappedChunkRenderMixin<T extends DynamicGpuDataStorage.DynamicGpuData>
        implements FerrumMappedStorageAccess {
    @Unique private static final int COMMAND_BYTES = 20;
    @Unique private static final int INTS_PER_COMMAND = 5;
    @Unique private static final int MAX_RETAINED_REV_INTS = 262_144;
    @Unique private static final GpuBufferSlice[] EMPTY_SLICES = new GpuBufferSlice[0];

    @Shadow @Final private int blockSize;
    @Shadow private MappableRingBuffer ringBuffer;
    @Shadow private int nextBlock;
    @Shadow private int capacity;
    @Shadow private T lastData;

    @Shadow
    private void resizeBuffers(int newCapacity) {
        throw new AssertionError();
    }

    @Unique
    private int[] ferrum$reverseScratch = new int[256 * INTS_PER_COMMAND];

    @Override
    public boolean ferrum$supportsCommandPacking() {
        return this.blockSize == COMMAND_BYTES;
    }

    @Override
    public GpuBufferSlice[] ferrum$writePrimitiveCommandGroups(PrimitiveDrawGroup[] groups, int groupCount, int totalDraws) {
        if (groupCount <= 0) {
            return EMPTY_SLICES;
        }
        if (this.blockSize != COMMAND_BYTES) {
            throw new IllegalStateException("Unexpected indirect command blockSize=" + this.blockSize);
        }
        if (this.nextBlock + totalDraws > this.capacity) {
            int newCap = Mth.smallestEncompassingPowerOfTwo(Math.max(this.capacity + 1, totalDraws));
            resizeBuffers(newCap);
        }

        int sliceByteOff = this.nextBlock * COMMAND_BYTES;
        long totalBytes = (long) totalDraws * COMMAND_BYTES;
        GpuBuffer current = this.ringBuffer.currentBuffer();
        GpuBufferSlice[] slices = new GpuBufferSlice[groupCount];

        try (GpuBufferSlice.MappedView mapped = current.slice(sliceByteOff, totalBytes).map(false, true)) {
            ByteBuffer data = mapped.data();
            if (data.order() == ByteOrder.nativeOrder()) {
                MemorySegment dstSeg = MemorySegment.ofBuffer(data);
                long dstByteOff = 0L;
                for (int i = 0; i < groupCount; i++) {
                    PrimitiveDrawGroup g = groups[i];
                    int dc = g.drawCount;
                    int ints = dc * INTS_PER_COMMAND;
                    long groupBytes = (long) dc * COMMAND_BYTES;
                    slices[i] = current.slice(sliceByteOff, groupBytes);
                    if (dc > 0) {
                        int[] src = g.reverseOnUpload ? ferrum$reverseCommands(g.cmds, dc, ints) : g.cmds;
                        MemorySegment.copy(src, 0, dstSeg, ValueLayout.JAVA_INT_UNALIGNED, dstByteOff, ints);
                        dstByteOff += groupBytes;
                        sliceByteOff += (int) groupBytes;
                    }
                }
            } else {
                for (int i = 0; i < groupCount; i++) {
                    PrimitiveDrawGroup g = groups[i];
                    int dc = g.drawCount;
                    int ints = dc * INTS_PER_COMMAND;
                    long groupBytes = (long) dc * COMMAND_BYTES;
                    slices[i] = current.slice(sliceByteOff, groupBytes);
                    int[] src = g.reverseOnUpload ? ferrum$reverseCommands(g.cmds, dc, ints) : g.cmds;
                    for (int k = 0; k < ints; k++) {
                        data.putInt(src[k]);
                    }
                    sliceByteOff += (int) groupBytes;
                }
            }
        }

        this.nextBlock += totalDraws;
        this.lastData = null;
        if (this.ferrum$reverseScratch.length > MAX_RETAINED_REV_INTS) {
            this.ferrum$reverseScratch = new int[256 * INTS_PER_COMMAND];
        }
        return slices;
    }

    @Unique
    private int[] ferrum$reverseCommands(int[] src, int drawCount, int totalInts) {
        int[] dst = this.ferrum$reverseScratch;
        if (dst.length < totalInts) {
            dst = new int[Math.max(totalInts, dst.length << 1)];
            this.ferrum$reverseScratch = dst;
        }
        int sp = (drawCount - 1) * INTS_PER_COMMAND;
        for (int dp = 0; dp < totalInts; dp += INTS_PER_COMMAND, sp -= INTS_PER_COMMAND) {
            dst[dp] = src[sp];
            dst[dp + 1] = src[sp + 1];
            dst[dp + 2] = src[sp + 2];
            dst[dp + 3] = src[sp + 3];
            dst[dp + 4] = src[sp + 4];
        }
        return dst;
    }
}
