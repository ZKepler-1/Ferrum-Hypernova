package dev.ferrum.mixin;

import dev.ferrum.worldgen.FerrumSamplerContextAccess;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Releases cached {@link ScopedDensityBuffer} instances held by {@link SamplerContext#cacheCells}
 * back to their owning {@code DensityBufferPool} when the enclosing {@code NoiseChunk} closes.
 */
@Mixin(SamplerContext.class)
public abstract class SamplerContextWorldgenMixin implements FerrumSamplerContextAccess {
    @Shadow
    private SamplerContext.CacheCell[] cacheCells;

    @Override
    public void ferrum$releaseCachedBuffers() {
        SamplerContext.CacheCell[] cells = this.cacheCells;
        if (cells == null) {
            return;
        }
        for (int i = 0; i < cells.length; i++) {
            SamplerContext.CacheCell cell = cells[i];
            if (cell != null) {
                ScopedDensityBuffer buf = cell.buffer;
                if (buf != null) {
                    cell.buffer = null;
                    cell.volume = null;
                    buf.close();
                }
            }
        }
    }
}
