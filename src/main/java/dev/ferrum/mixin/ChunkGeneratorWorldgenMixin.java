package dev.ferrum.mixin;

import dev.ferrum.worldgen.FerrumPrimitiveRTree;
import dev.ferrum.worldgen.FerrumSamplerContextAccess;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Fixes the second vanilla MC 26.3 {@link DensityBufferPool} leak inside
 * {@link ChunkGenerator#doCreateBiomes}: releases {@link SamplerContext} cached buffers before
 * returning {@code pool} to {@link RandomState}, and for exact {@link MultiNoiseBiomeSource}
 * instances acquires the 6 synchronous climate volume buffers from {@code pool} instead of
 * calling {@code DensityBuffer.createUnpooled(int)} (~36 KiB/chunk).
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorWorldgenMixin {
    @Shadow
    @Final
    protected BiomeSource biomeSource;

    @Shadow
    protected abstract BiomeResolver decorateBiomeResolver(Blender blender, ChunkAccess chunk, BiomeResolver resolver);

    /**
     * @author Ferrum Hypernova
     * @reason Recycle both {@code SamplerContext} cache buffers and the 6 chunk biome climate buffers via {@code pool}.
     */
    @Overwrite
    private void doCreateBiomes(Blender blender, RandomState randomState, ChunkAccess chunk) {
        DensityBufferPool pool = randomState.acquireDensityBufferPool();
        SamplerContext ctx = SamplerContext.builder().enableCaches().useBufferArena(pool).build();
        try {
            Climate.Sampler climate = randomState.createClimateSampler(ctx);
            ChunkPos pos = chunk.getPos();
            int minQx = QuartPos.fromBlock(pos.getMinBlockX());
            int minQy = QuartPos.fromBlock(chunk.getMinY());
            int minQz = QuartPos.fromBlock(pos.getMinBlockZ());
            int sizeX = QuartPos.fromBlock(16);
            int sizeY = QuartPos.fromBlock(chunk.getHeight());
            int sizeZ = QuartPos.fromBlock(16);

            if (this.biomeSource.getClass() == MultiNoiseBiomeSource.class) {
                MultiNoiseBiomeSource multiNoise = (MultiNoiseBiomeSource) this.biomeSource;
                DensityVolume volume = new DensityVolume(
                    sizeX, sizeY, sizeZ,
                    QuartPos.toBlock(minQx), QuartPos.toBlock(minQy), QuartPos.toBlock(minQz),
                    4, 4, 4
                );
                int count = volume.size();
                try (ScopedDensityBuffer temperature = pool.acquire(count);
                     ScopedDensityBuffer humidity = pool.acquire(count);
                     ScopedDensityBuffer continentalness = pool.acquire(count);
                     ScopedDensityBuffer erosion = pool.acquire(count);
                     ScopedDensityBuffer depth = pool.acquire(count);
                     ScopedDensityBuffer weirdness = pool.acquire(count)) {
                    climate.temperature().sampleVolume(temperature, volume);
                    climate.humidity().sampleVolume(humidity, volume);
                    climate.continentalness().sampleVolume(continentalness, volume);
                    climate.erosion().sampleVolume(erosion, volume);
                    climate.depth().sampleVolume(depth, volume);
                    climate.weirdness().sampleVolume(weirdness, volume);
                    Climate.RTree<Holder<Biome>> rtree = multiNoise.parameters().index;
                    BiomeResolver resolver;
                    if (((Object) rtree) instanceof FerrumPrimitiveRTree<?> rawPrim) {
                        @SuppressWarnings("unchecked")
                        FerrumPrimitiveRTree<Holder<Biome>> primTree = (FerrumPrimitiveRTree<Holder<Biome>>) rawPrim;
                        resolver = (qx, qy, qz) -> {
                            int idx = volume.indexUnchecked(qx - minQx, qy - minQy, qz - minQz);
                            return primTree.ferrum$searchPrimitive(
                                Climate.quantizeCoord(temperature.get(idx)),
                                Climate.quantizeCoord(humidity.get(idx)),
                                Climate.quantizeCoord(continentalness.get(idx)),
                                Climate.quantizeCoord(erosion.get(idx)),
                                Climate.quantizeCoord(depth.get(idx)),
                                Climate.quantizeCoord(weirdness.get(idx))
                            );
                        };
                    } else {
                        resolver = (qx, qy, qz) -> {
                            int idx = volume.indexUnchecked(qx - minQx, qy - minQy, qz - minQz);
                            return multiNoise.getNoiseBiome(Climate.target(
                                temperature.get(idx),
                                humidity.get(idx),
                                continentalness.get(idx),
                                erosion.get(idx),
                                depth.get(idx),
                                weirdness.get(idx)
                            ));
                        };
                    }
                    chunk.fillBiomesFromNoise(this.decorateBiomeResolver(blender, chunk, resolver));
                }
            } else {
                BiomeResolver resolver = this.biomeSource.createResolverForChunk(
                    climate, minQx, minQy, minQz, sizeX, sizeY, sizeZ);
                chunk.fillBiomesFromNoise(this.decorateBiomeResolver(blender, chunk, resolver));
            }
        } finally {
            ((FerrumSamplerContextAccess) (Object) ctx).ferrum$releaseCachedBuffers();
            randomState.releaseDensityBufferPool(pool);
        }
    }
}
