package dev.ferrum.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.ferrum.client.render.FerrumDynamicGpuDataAccess;
import dev.ferrum.client.render.FerrumMappedStorageAccess;
import dev.ferrum.client.render.FerrumNonMappedStorageAccess;
import dev.ferrum.client.render.PrimitiveDrawGroup;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;
import net.minecraft.client.renderer.DynamicGpuDataStorageNonMapped;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.nio.ByteOrder;

/**
 * Pre-sizes dynamic terrain GPU buffers (2 -> 4096) to avoid synchronous reallocation stalls
 * during chunk streaming, and provides direct primitive array upload paths for indirect chunk
 * rendering (bypassing per-element record iteration and {@code Std140Builder} allocations).
 * Automatically disabled when Sodium is installed.
 */
@Mixin(DynamicGpuData.class)
public abstract class DynamicGpuDataChunkRenderMixin implements FerrumDynamicGpuDataAccess {
    @Unique private static final int INITIAL_CHUNK_CAPACITY = 4096;
    @Unique private static final int INITIAL_TRANSFORM_CAPACITY = 64;
    @Unique private static final int USAGE_STORAGE_BUFFER = 32;
    @Unique private static final int USAGE_INDIRECT_BUFFER = 512;
    @Unique private static final GpuBufferSlice EMPTY_SLICE = new GpuBufferSlice(null, 0L, 0L);
    @Unique private static final GpuBufferSlice[] EMPTY_SLICES = new GpuBufferSlice[0];

    @Shadow @Final public static int CHUNK_SECTION_UBO_SIZE;
    @Shadow private DynamicGpuDataStorage<DynamicGpuData.ChunkSectionInfo> chunkSections;
    @Shadow private DynamicGpuDataStorageMapped<DynamicGpuData.IndexedDraw> chunkSectionsCommandBuffer;

    @ModifyArg(
            method = "<init>()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DynamicGpuDataStorageMapped;<init>(Ljava/lang/String;III)V",
                    ordinal = 0
            ),
            index = 3
    )
    private int ferrum$presizeTransforms(int originalCapacity) {
        return Math.max(originalCapacity, INITIAL_TRANSFORM_CAPACITY);
    }

    @ModifyArg(
            method = "writeChunkSectionsInstanced(Ljava/util/List;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DynamicGpuDataStorageNonMapped;<init>(Ljava/lang/String;III)V"
            ),
            index = 3
    )
    private int ferrum$presizeChunkSectionsInstanced(int originalCapacity) {
        return Math.max(originalCapacity, INITIAL_CHUNK_CAPACITY);
    }

    @ModifyArg(
            method = "writeChunkSectionCommands(Ljava/util/List;)[Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DynamicGpuDataStorageMapped;<init>(Ljava/lang/String;III)V"
            ),
            index = 3
    )
    private int ferrum$presizeChunkSectionCommands(int originalCapacity) {
        return Math.max(originalCapacity, INITIAL_CHUNK_CAPACITY);
    }

    @Override
    public boolean ferrum$supportsPrimitiveIndirect() {
        return CHUNK_SECTION_UBO_SIZE == 16 && ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
    }

    @Override
    public GpuBufferSlice ferrum$writeChunkSectionsInts(int[] packedXYZW, int sectionCount) {
        if (sectionCount <= 0) {
            return EMPTY_SLICE;
        }
        if (this.chunkSections != null && (this.chunkSections.usage() & USAGE_STORAGE_BUFFER) == 0) {
            this.chunkSections.close();
            this.chunkSections = null;
        }
        if (this.chunkSections == null) {
            this.chunkSections = new DynamicGpuDataStorageNonMapped<>(
                    "Chunk Sections Instanced",
                    CHUNK_SECTION_UBO_SIZE,
                    USAGE_STORAGE_BUFFER,
                    INITIAL_CHUNK_CAPACITY
            );
        }
        return ((FerrumNonMappedStorageAccess) this.chunkSections).ferrum$writePrimitiveSections(packedXYZW, sectionCount);
    }

    @Override
    public GpuBufferSlice[] ferrum$writeChunkCommandGroups(PrimitiveDrawGroup[] groups, int groupCount, int totalDraws) {
        if (groupCount <= 0) {
            return EMPTY_SLICES;
        }
        if (this.chunkSectionsCommandBuffer == null) {
            this.chunkSectionsCommandBuffer = new DynamicGpuDataStorageMapped<>(
                    "Chunk Sections Command Buffer",
                    20,
                    USAGE_INDIRECT_BUFFER,
                    INITIAL_CHUNK_CAPACITY
            );
        }
        return ((FerrumMappedStorageAccess) this.chunkSectionsCommandBuffer)
                .ferrum$writePrimitiveCommandGroups(groups, groupCount, totalDraws);
    }
}
