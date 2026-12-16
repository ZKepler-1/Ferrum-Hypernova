package dev.ferrum.mixin;

import dev.ferrum.worldgen.FerrumPrimitiveRTree;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates the remaining {@code Climate.TargetPoint} record allocations inside
 * {@link MultiNoiseBiomeSource#createResolver(Climate.Sampler)} (used by structure placement
 * and single-point biome queries) by resolving {@code Climate.RTree} once and invoking
 * {@link FerrumPrimitiveRTree#ferrum$searchPrimitive}.
 */
@Mixin(MultiNoiseBiomeSource.class)
public abstract class MultiNoiseBiomeSourceBiomeMixin {
    @Shadow
    protected abstract Climate.ParameterList<Holder<Biome>> parameters();

    @Shadow
    public abstract Holder<Biome> getNoiseBiome(Climate.TargetPoint targetPoint);

    /**
     * @author Ferrum Hypernova
     * @reason Hoist RTree resolution out of the resolver lambda and bypass Climate.TargetPoint allocation.
     */
    @Overwrite
    public BiomeResolver createResolver(Climate.Sampler climate) {
        if (((Object) this).getClass() == MultiNoiseBiomeSource.class) {
            Climate.RTree<Holder<Biome>> rtree = this.parameters().index;
            if (((Object) rtree) instanceof FerrumPrimitiveRTree<?> rawPrim) {
                @SuppressWarnings("unchecked")
                FerrumPrimitiveRTree<Holder<Biome>> primTree = (FerrumPrimitiveRTree<Holder<Biome>>) rawPrim;
                DensitySampler.Bound temp = climate.temperature();
                DensitySampler.Bound hum = climate.humidity();
                DensitySampler.Bound cont = climate.continentalness();
                DensitySampler.Bound eros = climate.erosion();
                DensitySampler.Bound depth = climate.depth();
                DensitySampler.Bound weird = climate.weirdness();
                return (qx, qy, qz) -> {
                    int bx = QuartPos.toBlock(qx);
                    int by = QuartPos.toBlock(qy);
                    int bz = QuartPos.toBlock(qz);
                    return primTree.ferrum$searchPrimitive(
                            Climate.quantizeCoord(temp.sampleValue(bx, by, bz)),
                            Climate.quantizeCoord(hum.sampleValue(bx, by, bz)),
                            Climate.quantizeCoord(cont.sampleValue(bx, by, bz)),
                            Climate.quantizeCoord(eros.sampleValue(bx, by, bz)),
                            Climate.quantizeCoord(depth.sampleValue(bx, by, bz)),
                            Climate.quantizeCoord(weird.sampleValue(bx, by, bz))
                    );
                };
            }
        }
        return (qx, qy, qz) -> this.getNoiseBiome(climate.sample(qx, qy, qz));
    }
}
