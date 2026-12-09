package dev.ferrum.mixin;

import dev.ferrum.worldgen.PerlinNoiseEngine;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * 0-ULP bit-exact {@link SmearedPerlinNoise} volume and point acceleration.
 * Eliminates the remaining {@code 1.81%} JFR CPU hotspot in {@code GradientNoise.permute}
 * by hoisting {@code computeFudgeY} out of the XZ volume loops and removing {@code Gradient}
 * record object dispatch.
 */
@SuppressWarnings("deprecation") // Mixin intentionally targets vanilla MC 26.3 SmearedPerlinNoise
@Mixin(SmearedPerlinNoise.class)
public abstract class SmearedPerlinNoiseWorldgenMixin extends PerlinNoise {
    @Shadow
    @Final
    private double fudgeYScale;

    protected SmearedPerlinNoiseWorldgenMixin() {
        super(null);
    }

    /**
     * @author Ferrum Hypernova
     * @reason Precompute X and smeared-Y axis tables once per volume with flat primitive gradients (0-ULP bit-exact).
     */
    @Overwrite
    public void addToVolume(
            DensityBuffer buffer,
            DensityVolume volume,
            double xzScale,
            double yScale,
            float amplitude
    ) {
        PerlinNoiseEngine.addSmearedVolumeJavaFast(
                this.perms,
                this.offsetX, this.offsetY, this.offsetZ,
                this.fudgeYScale,
                buffer.values,
                volume.minBlockX(), volume.minBlockY(), volume.minBlockZ(),
                volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ(),
                volume.sizeX(), volume.sizeY(), volume.sizeZ(),
                xzScale, yScale, amplitude
        );
    }

    /**
     * @author Ferrum Hypernova
     * @reason Inline flat primitive gradients with zero {@code Gradient} record indirection (0-ULP bit-exact).
     */
    @Overwrite
    public float get(double x, double y, double z) {
        return PerlinNoiseEngine.sampleSmearedPointFast(
                this.perms, this.offsetX, this.offsetY, this.offsetZ, this.fudgeYScale, x, y, z);
    }
}
