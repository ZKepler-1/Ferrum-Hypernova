package dev.ferrum.client.mixin;

import net.minecraft.client.renderer.DynamicGpuData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Eliminates repeated synchronous GPU buffer reallocations (2 -> 4 -> ... -> 4096)
 * on the render thread during world loading and chunk streaming.
 * Automatically disabled when Sodium is installed.
 */
@Mixin(DynamicGpuData.class)
public abstract class DynamicGpuDataChunkRenderMixin {
    private static final int INITIAL_CHUNK_CAPACITY = 4096;
    private static final int INITIAL_TRANSFORM_CAPACITY = 64;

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
}
