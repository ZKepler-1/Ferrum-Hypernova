package dev.ferrum.mixin;

import dev.ferrum.worldgen.XoroshiroFastMath;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.synth.Noise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates per-column {@link XoroshiroRandomSource} allocation in
 * {@link MaterialSystem#getSurfaceDepth(int, int)} using bit-exact stateless Xoroshiro128++ math.
 */
@Mixin(MaterialSystem.class)
public abstract class MaterialSystemWorldgenMixin {
    @Shadow
    @Final
    private Noise surfaceNoise;

    @Shadow
    @Final
    private PositionalRandomFactory noiseRandom;

    /**
     * @author Ferrum Hypernova
     * @reason Compute exact first {@code nextDouble()} without allocating a positional RNG per column.
     */
    @Overwrite
    protected int getSurfaceDepth(int blockX, int blockZ) {
        double sample = this.surfaceNoise.get(blockX, 0.0, blockZ);
        double jitter;
        PositionalRandomFactory factory = this.noiseRandom;
        if (factory instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory xorFactory) {
            jitter = XoroshiroFastMath.firstNextDouble(xorFactory.seedLo, xorFactory.seedHi, blockX, 0, blockZ);
        } else {
            jitter = factory.at(blockX, 0, blockZ).nextDouble();
        }
        return (int) (sample * 2.75 + 3.0 + jitter * 0.25);
    }
}
