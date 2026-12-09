package dev.ferrum.client.mixin;

import net.minecraft.client.renderer.DynamicGpuData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.nio.ByteBuffer;

/**
 * Eliminates transient {@code Std140Builder} instantiation on the non-indirect chunk section
 * serialization path; writes the exact same 16-byte {@code std140} layout ({@code ivec3 + float}).
 * Automatically disabled when Sodium is installed.
 */
@Mixin(DynamicGpuData.ChunkSectionInfo.class)
public abstract class ChunkSectionInfoChunkRenderMixin {
    @Shadow @Final private int x;
    @Shadow @Final private int y;
    @Shadow @Final private int z;
    @Shadow @Final private float visibility;

    /**
     * @author Ferrum Hypernova
     * @reason Start-relative std140 offsets for ivec3 + float are 0, 4, 8, 12; direct writes avoid allocating Std140Builder.
     */
    @Overwrite
    public void write(ByteBuffer buffer) {
        buffer.putInt(this.x).putInt(this.y).putInt(this.z).putFloat(this.visibility);
    }
}
