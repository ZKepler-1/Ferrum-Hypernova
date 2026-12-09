package dev.ferrum.mixin;

import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates the 7-element long[] heap allocation inside Climate.RTree#search
 * (1.45% of all client flight allocations in JFR) using a tiny thread-local scratch array.
 * Remains active alongside Lithium 0.26.x on MC 26.3 (verified disjoint); skipped when opt.biome=false or compat.strictDelegate=true with Lithium.
 */
@Mixin(Climate.RTree.class)
public abstract class ClimateRTreeBiomeMixin<T> {
    @Unique
    private static final ThreadLocal<long[]> FERRUM_TARGET_SCRATCH = ThreadLocal.withInitial(() -> new long[7]);

    @Shadow
    @Final
    private Climate.RTree.Node<T> root;

    @Shadow
    @Final
    private ThreadLocal<Climate.RTree.Leaf<T>> lastResult;

    /**
     * @author Ferrum Hypernova
     * @reason Reuse a 56-byte thread-local long[7] scratch buffer instead of allocating TargetPoint#toParameterArray() on every biome lookup.
     */
    @Overwrite
    public T search(Climate.TargetPoint point, Climate.DistanceMetric<T> metric) {
        long[] target = FERRUM_TARGET_SCRATCH.get();
        target[0] = point.temperature();
        target[1] = point.humidity();
        target[2] = point.continentalness();
        target[3] = point.erosion();
        target[4] = point.depth();
        target[5] = point.weirdness();
        target[6] = 0L;
        Climate.RTree.Leaf<T> leaf = this.root.search(target, this.lastResult.get(), metric);
        this.lastResult.set(leaf);
        return leaf.value;
    }
}
