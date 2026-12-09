package dev.ferrum.mixin;

import dev.ferrum.worldgen.XoroshiroFastMath;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Reuses a single per-{@link Aquifer.NoiseBasedAquifer} {@link XoroshiroRandomSource} scratch
 * instance inside {@code computeSubstance} instead of allocating a fresh RNG triple on every
 * aquifer grid cell cache miss. Each {@code NoiseBasedAquifer} instance is already strictly
 * single-threaded (owned by one {@code NoiseChunk} with unsynchronized cell caches).
 */
@Mixin(Aquifer.NoiseBasedAquifer.class)
public abstract class AquiferWorldgenMixin {
    @Unique
    private XoroshiroRandomSource ferrum$scratchRng;

    @Redirect(
        method = "computeSubstance(IIID)Lnet/minecraft/world/level/block/state/BlockState;",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;at(III)Lnet/minecraft/util/RandomSource;"
        )
    )
    private RandomSource ferrum$reuseAquiferRng(PositionalRandomFactory factory, int gx, int gy, int gz) {
        if (factory instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory xorFactory) {
            XoroshiroRandomSource scratch = this.ferrum$scratchRng;
            if (scratch == null) {
                scratch = new XoroshiroRandomSource(1L, 1L);
                this.ferrum$scratchRng = scratch;
            }
            XoroshiroFastMath.reseedPositional(scratch, xorFactory.seedLo, xorFactory.seedHi, gx, gy, gz);
            return scratch;
        }
        return factory.at(gx, gy, gz);
    }
}
