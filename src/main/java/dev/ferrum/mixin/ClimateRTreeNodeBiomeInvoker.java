package dev.ferrum.mixin;

import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Climate.RTree.Node.class)
public interface ClimateRTreeNodeBiomeInvoker<T> {
    @Invoker("search")
    Climate.RTree.Leaf<T> ferrum$invokeSearch(long[] target, Climate.RTree.Leaf<T> candidate, Climate.DistanceMetric<T> metric);
}
