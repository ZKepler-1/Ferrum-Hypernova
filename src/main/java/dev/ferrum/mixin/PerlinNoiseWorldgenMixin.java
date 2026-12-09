package dev.ferrum.mixin;

import dev.ferrum.worldgen.PerlinNoiseEngine;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.GradientNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * 0-ULP bit-exact PerlinNoise acceleration using @Overwrite (zero CallbackInfo or Float boxing):
 * - addToVolume: precomputes X/Y axis tables once per volume and dispatches via AdaptiveExecutionEngine
 *   to Rust FFM AVX2 SIMD or inline-gradient Java fast path.
 * - get(x, y, z): inline primitive gradient arrays with zero Gradient record object dispatch.
 */
@Mixin(PerlinNoise.class)
public abstract class PerlinNoiseWorldgenMixin extends GradientNoise {
    protected PerlinNoiseWorldgenMixin() {
        super(null);
    }

    /**
     * @author Ferrum Hypernova
     * @reason Precomputed X/Y axis tables + adaptive Rust AVX2 SIMD / Java fast path (0-ULP bit-exact).
     */
    @Overwrite
    public void addToVolume(
            DensityBuffer buffer,
            DensityVolume volume,
            double xzScale,
            double yScale,
            float amplitude
    ) {
        PerlinNoiseEngine.addSingleVolume(
                this.perms,
                this.offsetX, this.offsetY, this.offsetZ,
                buffer.values,
                volume.minBlockX(), volume.minBlockY(), volume.minBlockZ(),
                volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ(),
                volume.sizeX(), volume.sizeY(), volume.sizeZ(),
                xzScale, yScale, amplitude
        );
    }

    /**
     * @author Ferrum Hypernova
     * @reason Inline flat primitive gradients with zero CallbackInfo or Float boxing (0-ULP bit-exact).
     */
    @Overwrite
    public float get(double x, double y, double z) {
        return PerlinNoiseEngine.samplePointFast(this.perms, this.offsetX, this.offsetY, this.offsetZ, x, y, z);
    }
}
