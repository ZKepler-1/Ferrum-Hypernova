package dev.ferrum.client.mixin;

import dev.ferrum.client.render.FerrumRenderSectionCache;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Reuses immutable ChunkSectionInfo(x, y, z, 1.0f) records for steady-state visible sections.
 */
@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class RenderSectionChunkRenderMixin implements FerrumRenderSectionCache {
    @Unique
    private DynamicGpuData.ChunkSectionInfo ferrum$cachedFullInfo;

    @Override
    public DynamicGpuData.ChunkSectionInfo ferrum$getOrCreateFullInfo(int x, int y, int z) {
        DynamicGpuData.ChunkSectionInfo cached = this.ferrum$cachedFullInfo;
        if (cached != null && cached.x() == x && cached.y() == y && cached.z() == z) {
            return cached;
        }
        DynamicGpuData.ChunkSectionInfo created = new DynamicGpuData.ChunkSectionInfo(x, y, z, 1.0f);
        this.ferrum$cachedFullInfo = created;
        return created;
    }
}
