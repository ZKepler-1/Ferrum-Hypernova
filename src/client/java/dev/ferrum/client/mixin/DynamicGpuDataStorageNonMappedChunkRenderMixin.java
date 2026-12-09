package dev.ferrum.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.ferrum.client.render.FerrumNonMappedStorageAccess;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageNonMapped;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Bulk-copies packed 16-byte chunk section info records {@code [x, y, z, floatToRawIntBits(visibility)]}
 * directly into {@link DynamicGpuDataStorageNonMapped}'s off-heap staging buffer in a single
 * vectorized {@link MemorySegment#copy}, bypassing per-section {@code Std140Builder} instantiation.
 * Automatically disabled when Sodium is installed.
 */
@Mixin(DynamicGpuDataStorageNonMapped.class)
public abstract class DynamicGpuDataStorageNonMappedChunkRenderMixin<T extends DynamicGpuDataStorage.DynamicGpuData>
        implements FerrumNonMappedStorageAccess {
    @Unique private static final int SECTION_BYTES = 16;
    @Unique private static final GpuBufferSlice EMPTY_SLICE = new GpuBufferSlice(null, 0L, 0L);

    @Shadow @Final private int blockSize;
    @Shadow private GpuBuffer gpuBuffer;
    @Shadow private ByteBuffer cpuBuffer;
    @Shadow private int nextBlock;
    @Shadow private int capacity;

    @Shadow
    private void resizeBuffers(int newCapacity) {
        throw new AssertionError();
    }

    @Unique private ByteBuffer ferrum$cachedCpuOwner;
    @Unique private int ferrum$cachedCpuCap;
    @Unique private MemorySegment ferrum$cachedCpuSeg;

    @Override
    public boolean ferrum$supportsSectionPacking() {
        ByteBuffer buf = this.cpuBuffer;
        return this.blockSize == SECTION_BYTES && buf != null && buf.isDirect() && buf.order() == ByteOrder.nativeOrder();
    }

    @Override
    public GpuBufferSlice ferrum$writePrimitiveSections(int[] packedXYZW, int sectionCount) {
        if (sectionCount <= 0) {
            return EMPTY_SLICE;
        }
        if (this.blockSize != SECTION_BYTES) {
            throw new IllegalStateException("Unexpected chunk section blockSize=" + this.blockSize);
        }
        if (this.nextBlock + sectionCount > this.capacity) {
            int newCap = Mth.smallestEncompassingPowerOfTwo(Math.max(this.capacity + 1, sectionCount));
            resizeBuffers(newCap);
        }

        int byteOffset = this.nextBlock << 4;
        int byteLen = sectionCount << 4;
        ByteBuffer buf = this.cpuBuffer;
        if (buf.order() == ByteOrder.nativeOrder()) {
            MemorySegment seg = this.ferrum$cachedCpuSeg;
            int cap = buf.capacity();
            if (seg == null || this.ferrum$cachedCpuOwner != buf || this.ferrum$cachedCpuCap != cap) {
                seg = MemorySegment.ofBuffer(buf);
                this.ferrum$cachedCpuOwner = buf;
                this.ferrum$cachedCpuCap = cap;
                this.ferrum$cachedCpuSeg = seg;
            }
            MemorySegment.copy(packedXYZW, 0, seg, ValueLayout.JAVA_INT_UNALIGNED, byteOffset, sectionCount << 2);
        } else {
            buf.position(byteOffset);
            int intLen = sectionCount << 2;
            for (int i = 0; i < intLen; i++) {
                buf.putInt(packedXYZW[i]);
            }
        }

        ByteBuffer uploadView = buf.slice(byteOffset, byteLen);
        GpuBufferSlice gpuSlice = this.gpuBuffer.slice(byteOffset, byteLen);
        RenderSystem.getDevice().createCommandEncoder().writeToBuffer(gpuSlice, uploadView);
        this.nextBlock += sectionCount;
        return gpuSlice;
    }

    @Inject(method = "close()V", at = @At("HEAD"))
    private void ferrum$clearCachedSegment(CallbackInfo ci) {
        this.ferrum$cachedCpuOwner = null;
        this.ferrum$cachedCpuCap = 0;
        this.ferrum$cachedCpuSeg = null;
    }
}
