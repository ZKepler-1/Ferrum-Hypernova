package dev.ferrum.mixin;

import dev.ferrum.cache.BiomeQueryCache;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Zero-boxing, leak-free two-tier thread-local biome cache + bit-exact Voronoi fiddle math.
 * Uses pure @Overwrite instead of MixinExtras @WrapMethod/@WrapOperation to eliminate the
 * 1.37% JFR Object[] / Integer argument boxing hotspot on cold misses.
 *
 * Remains active alongside Lithium 0.26.x on MC 26.3 (verified disjoint); skipped when opt.biome=false or compat.strictDelegate=true with Lithium.
 */
@Mixin(BiomeManager.class)
public abstract class BiomeManagerOptimizationMixin {
    @Unique
    private static final double INV_1024 = 1.0 / 1024.0;

    @Shadow @Final private BiomeResolver noiseBiomeSource;
    @Shadow @Final private long biomeZoomSeed;

    @Shadow
    private static double getFiddledDistance(long seed, int qx, int qy, int qz, double fx, double fy, double fz) {
        throw new AssertionError();
    }

    @Unique
    private long ferrum$managerId;

    @Unique
    private boolean ferrum$clientSide;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$assignId(BiomeResolver source, long seed, CallbackInfo ci) {
        this.ferrum$managerId = BiomeQueryCache.allocateManagerId();
        this.ferrum$clientSide = source instanceof LevelReader reader && reader.isClientSide();
    }

    @Inject(method = "withDifferentSource", at = @At("RETURN"))
    private void ferrum$propagateSide(BiomeResolver source, CallbackInfoReturnable<BiomeManager> cir) {
        if (!(source instanceof LevelReader) && this.ferrum$clientSide) {
            ((BiomeManagerOptimizationMixin) (Object) cir.getReturnValue()).ferrum$clientSide = true;
        }
    }

    /**
     * @author Ferrum Hypernova
     * @reason Single ThreadLocal.get() two-tier (block + quart) leak-free cache with zero Object[]/Integer boxing.
     */
    @Overwrite
    @SuppressWarnings("unchecked")
    public Holder<Biome> getBiome(int x, int y, int z) {
        BiomeQueryCache cache = BiomeQueryCache.local();
        long id = this.ferrum$managerId;
        long epoch = BiomeQueryCache.currentEpoch(this.ferrum$clientSide);

        int bIdx = cache.indexFor(id, x, y, z);
        Object bHit = cache.probeBlock(bIdx, id, epoch, x, y, z);
        if (bHit != null) {
            return (Holder<Biome>) bHit;
        }

        int i = x - 2;
        int j = y - 2;
        int k = z - 2;
        int qx = i >> 2;
        int qy = j >> 2;
        int qz = k >> 2;
        double fx = (double) (i & 3) * 0.25;
        double fy = (double) (j & 3) * 0.25;
        double fz = (double) (k & 3) * 0.25;
        double fx1 = fx - 1.0;
        double fy1 = fy - 1.0;
        double fz1 = fz - 1.0;
        long seed = this.biomeZoomSeed;

        int best = 0;
        double bestDist = getFiddledDistance(seed, qx, qy, qz, fx, fy, fz);

        double d = getFiddledDistance(seed, qx, qy, qz + 1, fx, fy, fz1);
        if (bestDist > d) { best = 1; bestDist = d; }
        d = getFiddledDistance(seed, qx, qy + 1, qz, fx, fy1, fz);
        if (bestDist > d) { best = 2; bestDist = d; }
        d = getFiddledDistance(seed, qx, qy + 1, qz + 1, fx, fy1, fz1);
        if (bestDist > d) { best = 3; bestDist = d; }
        d = getFiddledDistance(seed, qx + 1, qy, qz, fx1, fy, fz);
        if (bestDist > d) { best = 4; bestDist = d; }
        d = getFiddledDistance(seed, qx + 1, qy, qz + 1, fx1, fy, fz1);
        if (bestDist > d) { best = 5; bestDist = d; }
        d = getFiddledDistance(seed, qx + 1, qy + 1, qz, fx1, fy1, fz);
        if (bestDist > d) { best = 6; bestDist = d; }
        d = getFiddledDistance(seed, qx + 1, qy + 1, qz + 1, fx1, fy1, fz1);
        if (bestDist > d) { best = 7; }

        int rx = (best & 4) == 0 ? qx : qx + 1;
        int ry = (best & 2) == 0 ? qy : qy + 1;
        int rz = (best & 1) == 0 ? qz : qz + 1;

        int qIdx = cache.indexFor(id, rx, ry, rz);
        Object qHit = cache.probeQuart(qIdx, id, epoch, rx, ry, rz);
        Holder<Biome> result;
        if (qHit != null) {
            result = (Holder<Biome>) qHit;
        } else {
            result = this.noiseBiomeSource.getNoiseBiome(rx, ry, rz);
            cache.storeQuart(qIdx, id, epoch, rx, ry, rz, result);
        }
        cache.storeBlock(bIdx, id, epoch, x, y, z, result);
        return result;
    }

    /**
     * @author Ferrum Hypernova
     * @reason For power-of-two divisor 1024, (int)((seed >> 24) & 1023L) is bit-identical to Math.floorMod.
     */
    @Overwrite
    private static double getFiddle(long seed) {
        double d = (double) ((int) ((seed >> 24) & 1023L)) * INV_1024;
        return (d - 0.5) * 0.9;
    }
}
