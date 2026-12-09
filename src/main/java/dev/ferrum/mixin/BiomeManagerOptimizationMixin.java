package dev.ferrum.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ferrum.cache.BiomeQueryCache;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Leak-free two-tier thread-local biome caching + exact branchless Voronoi fiddle math:
 * - Tier 1: 512-slot block-coord cache via @WrapMethod (zero CallbackInfoReturnable, single hash).
 * - Tier 2: 512-slot quart-coord cache wrapping BiomeResolver#getNoiseBiome inside getBiome,
 *   eliminating redundant chunk/palette lookups on cold streaming sweeps with 0 extra lookups.
 * - Replaces Math.floorMod(seed >> 24, 1024) / 1024.0 with bit-identical bitmask + exact power-of-two multiply.
 * - Never retains a strong reference to BiomeManager or Level (uses monotonic 64-bit ID + global epoch).
 *
 * Automatically skipped when Lithium is installed or opt.biome=false.
 */
@Mixin(BiomeManager.class)
public abstract class BiomeManagerOptimizationMixin {
    @Unique
    private static final double INV_1024 = 1.0 / 1024.0;

    @Unique
    private long ferrum$managerId;

    @org.spongepowered.asm.mixin.injection.Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$assignId(BiomeResolver source, long seed, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        this.ferrum$managerId = BiomeQueryCache.allocateManagerId();
    }

    @SuppressWarnings("unchecked")
    @WrapMethod(method = "getBiome(III)Lnet/minecraft/core/Holder;")
    private Holder<Biome> ferrum$wrapGetBiome(int x, int y, int z, Operation<Holder<Biome>> original) {
        BiomeQueryCache cache = BiomeQueryCache.local();
        long id = this.ferrum$managerId;
        long epoch = BiomeQueryCache.currentEpoch();
        int idx = BiomeQueryCache.slotIndex(id, x, y, z);
        Object hit = cache.probeBlock(idx, id, epoch, x, y, z);
        if (hit != null) {
            return (Holder<Biome>) hit;
        }
        Holder<Biome> computed = original.call(x, y, z);
        cache.storeBlock(idx, id, epoch, x, y, z, computed);
        return computed;
    }

    @SuppressWarnings("unchecked")
    @WrapOperation(
            method = "getBiome(III)Lnet/minecraft/core/Holder;",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/BiomeResolver;getNoiseBiome(III)Lnet/minecraft/core/Holder;"
            )
    )
    private Holder<Biome> ferrum$wrapQuartLookup(BiomeResolver resolver, int qx, int qy, int qz, Operation<Holder<Biome>> original) {
        BiomeQueryCache cache = BiomeQueryCache.local();
        long id = this.ferrum$managerId;
        long epoch = BiomeQueryCache.currentEpoch();
        int idx = BiomeQueryCache.slotIndex(id, qx, qy, qz);
        Object hit = cache.probeQuart(idx, id, epoch, qx, qy, qz);
        if (hit != null) {
            return (Holder<Biome>) hit;
        }
        Holder<Biome> computed = original.call(resolver, qx, qy, qz);
        cache.storeQuart(idx, id, epoch, qx, qy, qz, computed);
        return computed;
    }

    /**
     * @author Ferrum Hypernova
     * @reason For power-of-two divisor 1024, (int)((seed >> 24) & 1023L) is mathematically identical
     *         to Math.floorMod(seed >> 24, 1024) across all signed 64-bit longs, and * (1.0/1024.0) is bit-exact.
     */
    @Overwrite
    private static double getFiddle(long seed) {
        double d = (double) ((int) ((seed >> 24) & 1023L)) * INV_1024;
        return (d - 0.5) * 0.9;
    }
}
