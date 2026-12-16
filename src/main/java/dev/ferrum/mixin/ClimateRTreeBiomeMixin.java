package dev.ferrum.mixin;

import dev.ferrum.worldgen.FerrumPrimitiveRTree;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Eliminates both the 7-element {@code long[]} heap allocation inside {@code Climate.RTree#search}
 * and {@code Climate.TargetPoint} record allocations during chunk biome creation via
 * {@link FerrumPrimitiveRTree#ferrum$searchPrimitive}.
 * Remains active alongside Lithium 0.26.x on MC 26.3 (verified disjoint); skipped when opt.biome=false or compat.strictDelegate=true with Lithium.
 */
@Mixin(Climate.RTree.class)
public abstract class ClimateRTreeBiomeMixin<T> implements FerrumPrimitiveRTree<T> {
    @Unique
    private static final ThreadLocal<long[]> FERRUM_TARGET_SCRATCH = ThreadLocal.withInitial(() -> new long[7]);

    @Unique
    @SuppressWarnings("rawtypes")
    private static final Climate.DistanceMetric FERRUM_DEFAULT_METRIC = Climate.RTree.Node::distance;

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
        @SuppressWarnings("unchecked")
        Climate.RTree.Leaf<T> leaf = ((ClimateRTreeNodeBiomeInvoker<T>) (Object) this.root)
                .ferrum$invokeSearch(target, this.lastResult.get(), metric);
        this.lastResult.set(leaf);
        return leaf.value;
    }

    @Override
    @SuppressWarnings("unchecked")
    public T ferrum$searchPrimitive(long temperature, long humidity, long continentalness, long erosion, long depth, long weirdness) {
        long[] target = FERRUM_TARGET_SCRATCH.get();
        target[0] = temperature;
        target[1] = humidity;
        target[2] = continentalness;
        target[3] = erosion;
        target[4] = depth;
        target[5] = weirdness;
        target[6] = 0L;
        Climate.RTree.Leaf<T> leaf = ((ClimateRTreeNodeBiomeInvoker<T>) (Object) this.root)
                .ferrum$invokeSearch(target, this.lastResult.get(), (Climate.DistanceMetric<T>) FERRUM_DEFAULT_METRIC);
        this.lastResult.set(leaf);
        return leaf.value;
    }
}
