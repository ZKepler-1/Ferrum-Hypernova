package dev.ferrum.mixin;

import dev.ferrum.worldgen.PerlinNoiseEngine;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

/**
 * Packs an all-Perlin NoiseStack once into a contiguous off-heap/primitive struct
 * and evaluates ALL octaves inside a single batched Rust FFM AVX2 call (or adaptive Java fallback),
 * using @Overwrite to avoid CallbackInfo allocation.
 */
@Mixin(NoiseStack.Perlin.class)
public abstract class NoiseStackPerlinWorldgenMixin extends NoiseStack {
    @Unique
    private volatile PerlinNoiseEngine.PackedPerlinStack ferrum$packed;

    @Unique
    private volatile boolean ferrum$packAttempted = false;

    protected NoiseStackPerlinWorldgenMixin() {
        super(null);
    }

    @Unique
    private PerlinNoiseEngine.PackedPerlinStack ferrum$getOrBuildPacked() {
        PerlinNoiseEngine.PackedPerlinStack p = this.ferrum$packed;
        if (p != null || this.ferrum$packAttempted) {
            return p;
        }
        synchronized (this) {
            if (this.ferrum$packAttempted) {
                return this.ferrum$packed;
            }
            NoiseStack.Layer[] ls = this.layers;
            if (ls == null || ls.length == 0) {
                this.ferrum$packAttempted = true;
                return null;
            }
            int n = ls.length;
            byte[][] perms = new byte[n][];
            double[] ox = new double[n];
            double[] oy = new double[n];
            double[] oz = new double[n];
            double[] freqs = new double[n];
            float[] amps = new float[n];
            for (int i = 0; i < n; i++) {
                Noise noise = ls[i].noise();
                if (!(noise instanceof PerlinNoise pn)) {
                    this.ferrum$packAttempted = true;
                    return null;
                }
                perms[i] = pn.perms;
                ox[i] = pn.offsetX;
                oy[i] = pn.offsetY;
                oz[i] = pn.offsetZ;
                freqs[i] = ls[i].frequency();
                amps[i] = ls[i].amplitude();
            }
            p = new PerlinNoiseEngine.PackedPerlinStack(perms, ox, oy, oz, freqs, amps);
            this.ferrum$packed = p;
            this.ferrum$packAttempted = true;
            return p;
        }
    }

    /**
     * @author Ferrum Hypernova
     * @reason Single batched Rust FFM AVX2 / precomputed Java fast-path across all Perlin octaves (0-ULP bit-exact).
     */
    @Overwrite
    public void addToVolume(
            DensityBuffer buffer,
            DensityVolume volume,
            double xzScale,
            double yScale,
            float amplitude
    ) {
        PerlinNoiseEngine.PackedPerlinStack packed = ferrum$getOrBuildPacked();
        if (packed != null) {
            PerlinNoiseEngine.addStackVolume(
                    packed,
                    buffer.values,
                    volume.minBlockX(), volume.minBlockY(), volume.minBlockZ(),
                    volume.stepBlockX(), volume.stepBlockY(), volume.stepBlockZ(),
                    volume.sizeX(), volume.sizeY(), volume.sizeZ(),
                    xzScale, yScale, amplitude
            );
            return;
        }
        for (NoiseStack.Layer layer : this.layers) {
            double freq = layer.frequency();
            layer.noise().addToVolume(buffer, volume, xzScale * freq, yScale * freq, amplitude * layer.amplitude());
        }
    }
}
