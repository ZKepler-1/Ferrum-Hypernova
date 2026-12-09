package dev.ferrum.mixin;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.MarsagliaPolarGaussian;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.Xoroshiro128PlusPlus;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lazily instantiates {@link MarsagliaPolarGaussian} inside {@link XoroshiroRandomSource}.
 * Most positional worldgen random instances never call {@link #nextGaussian()}, eliminating
 * an unused heap object on every {@code new XoroshiroRandomSource(...)}.
 */
@Mixin(XoroshiroRandomSource.class)
public abstract class XoroshiroRandomSourceWorldgenMixin {
    /**
     * Shared placeholder returned from {@code @Redirect(NEW)} because SpongeMixin forbids
     * constructor redirects from returning {@code null}. Never mutated or sampled.
     */
    @Unique
    private static final MarsagliaPolarGaussian FERRUM_UNINIT = new MarsagliaPolarGaussian(null);

    @Shadow
    private Xoroshiro128PlusPlus randomNumberGenerator;

    @Shadow
    @Final
    @Mutable
    private MarsagliaPolarGaussian gaussianSource;

    @Redirect(
        method = {
            "<init>(J)V",
            "<init>(Lnet/minecraft/world/level/levelgen/RandomSupport$Seed128bit;)V",
            "<init>(JJ)V",
            "<init>(Lnet/minecraft/world/level/levelgen/Xoroshiro128PlusPlus;)V"
        },
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/util/RandomSource;)Lnet/minecraft/world/level/levelgen/MarsagliaPolarGaussian;"
        )
    )
    private MarsagliaPolarGaussian ferrum$deferGaussianAlloc(RandomSource self) {
        return FERRUM_UNINIT;
    }

    /**
     * @author Ferrum Hypernova
     * @reason Skip reset on sentinel {@link MarsagliaPolarGaussian} plus in-place seed update.
     */
    @Overwrite
    public void setSeed(long seed) {
        RandomSupport.Seed128bit upgraded = RandomSupport.upgradeSeedTo128bit(seed);
        long lo = upgraded.seedLo();
        long hi = upgraded.seedHi();
        if ((lo | hi) == 0L) {
            lo = -7046029254386353131L;
            hi = 7640891576956012809L;
        }
        Xoroshiro128PlusPlus rng = this.randomNumberGenerator;
        rng.seedLo = lo;
        rng.seedHi = hi;
        MarsagliaPolarGaussian g = this.gaussianSource;
        if (g != FERRUM_UNINIT) {
            g.reset();
        }
    }

    /**
     * @author Ferrum Hypernova
     * @reason Lazily allocate {@link MarsagliaPolarGaussian} only when Gaussian sampling is requested.
     */
    @Overwrite
    public double nextGaussian() {
        MarsagliaPolarGaussian g = this.gaussianSource;
        if (g == FERRUM_UNINIT) {
            g = new MarsagliaPolarGaussian((RandomSource) (Object) this);
            this.gaussianSource = g;
        }
        return g.nextGaussian();
    }
}
