package dev.ferrum.mixin;

import dev.ferrum.worldgen.MaterialDensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.MaterialRules;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reuses scoped zero-initialized {@link DensityBuffer} instances inside {@link MaterialRuleContext}
 * (~7.8% of steady-state flight allocations in JFR) and specializes unit-step chunk density reads
 * with direct unsigned bounds checks and raw {@code float[]} indexing (~2.1% worker CPU in
 * {@code DensityVolume.indexOfBlock}).
 */
@Mixin(MaterialRuleContext.class)
public abstract class MaterialRuleContextWorldgenMixin {
    @Shadow @Final private DensityVolume expectedVolume;
    @Shadow @Final private DensitySamplerSet densitySamplers;
    @Shadow private int blockX;
    @Shadow private int blockY;
    @Shadow private int blockZ;

    @Redirect(
            method = "getMinSurfaceLevel()I",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;createUnpooled(I)Lnet/minecraft/world/level/levelgen/densityfunction/DensityBuffer;"
            )
    )
    private DensityBuffer ferrum$borrowPreliminarySurfaceBuffer(int size) {
        return MaterialDensityBufferPool.borrowIfScoped(size);
    }

    /**
     * @author Ferrum Hypernova
     * @reason Borrow scoped pooled DensityBuffer and avoid repeated DensityVolume#indexOfBlock step dispatch for unit-step volumes.
     */
    @Overwrite
    public MaterialRules.DensityGetter getDensitiesInChunk(DensityFunction function, boolean cached) {
        DensitySampler.Bound bound = this.densitySamplers.get(function);
        if (cached) {
            DensityVolume vol = this.expectedVolume;
            DensityBuffer buffer = MaterialDensityBufferPool.borrowIfScoped(vol.size());
            bound.sampleVolume(buffer, vol);
            if (vol.stepBlockX() == 1 && vol.stepBlockY() == 1 && vol.stepBlockZ() == 1) {
                final int minX = vol.minBlockX();
                final int minY = vol.minBlockY();
                final int minZ = vol.minBlockZ();
                final int sizeX = vol.sizeX();
                final int sizeY = vol.sizeY();
                final int sizeZ = vol.sizeZ();
                final float[] values = buffer.values;
                return () -> {
                    int bx = this.blockX;
                    int by = this.blockY;
                    int bz = this.blockZ;
                    int dx = bx - minX;
                    int dy = by - minY;
                    int dz = bz - minZ;
                    if (Integer.compareUnsigned(dx, sizeX) < 0
                            && Integer.compareUnsigned(dy, sizeY) < 0
                            && Integer.compareUnsigned(dz, sizeZ) < 0) {
                        return values[dy + (dx + dz * sizeX) * sizeY];
                    }
                    return bound.sampleValue(bx, by, bz);
                };
            }
            return () -> {
                int idx = vol.indexOfBlock(this.blockX, this.blockY, this.blockZ);
                return idx == -1 ? bound.sampleValue(this.blockX, this.blockY, this.blockZ) : buffer.get(idx);
            };
        }
        return () -> bound.sampleValue(this.blockX, this.blockY, this.blockZ);
    }
}
