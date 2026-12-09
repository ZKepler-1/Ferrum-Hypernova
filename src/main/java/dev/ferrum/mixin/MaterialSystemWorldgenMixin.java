package dev.ferrum.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ferrum.worldgen.MaterialDensityBufferPool;
import dev.ferrum.worldgen.XoroshiroFastMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.synth.Noise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Surface-builder optimizations on {@link MaterialSystem}:
 * <ul>
 *   <li>Eliminates per-column {@link XoroshiroRandomSource} allocation in {@link #getSurfaceDepth(int, int)}.</li>
 *   <li>Opens a scoped {@link MaterialDensityBufferPool} lifetime around {@code buildSurface} and
 *       {@code topMaterial} (1 call per chunk) so unpooled 384 KiB chunk density buffers in
 *       {@code MaterialRuleContext} are safely reused across chunks with zero escaping references.</li>
 * </ul>
 */
@Mixin(MaterialSystem.class)
public abstract class MaterialSystemWorldgenMixin {
    @Shadow
    @Final
    private Noise surfaceNoise;

    @Shadow
    @Final
    private PositionalRandomFactory noiseRandom;

    @WrapMethod(method = "buildSurface")
    private void ferrum$scopeBuildSurfaceBuffers(
            RandomState randomState,
            BiomeManager biomeManager,
            WorldGenerationContext context,
            ChunkAccess chunk,
            NoiseChunk noiseChunk,
            MaterialRule rule,
            Set<Holder<Biome>> possibleBiomes,
            Operation<Void> original
    ) {
        MaterialDensityBufferPool.enterScope();
        try {
            original.call(randomState, biomeManager, context, chunk, noiseChunk, rule, possibleBiomes);
        } finally {
            MaterialDensityBufferPool.exitScope();
        }
    }

    @WrapMethod(method = "topMaterial")
    private Optional<BlockState> ferrum$scopeTopMaterialBuffers(
            MaterialRule rule,
            RandomState randomState,
            WorldGenerationContext context,
            Function<BlockPos, Holder<Biome>> biomeGetter,
            ChunkAccess chunk,
            DensitySamplerSet densitySamplers,
            BlockPos pos,
            boolean hasFluid,
            Operation<Optional<BlockState>> original
    ) {
        MaterialDensityBufferPool.enterScope();
        try {
            return original.call(rule, randomState, context, biomeGetter, chunk, densitySamplers, pos, hasFluid);
        } finally {
            MaterialDensityBufferPool.exitScope();
        }
    }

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
