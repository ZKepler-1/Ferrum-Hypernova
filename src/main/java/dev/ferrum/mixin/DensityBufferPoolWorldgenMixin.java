package dev.ferrum.mixin;

import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.List;

/**
 * Bounds {@link DensityBufferPool} retention strictly and replaces O(n) {@code ArrayList.remove(int)}
 * element shifting with O(1) swap-with-last removal inside {@code tryTakeBest}.
 */
@Mixin(DensityBufferPool.class)
public abstract class DensityBufferPoolWorldgenMixin {
    @Unique
    private static final int FERRUM_MAX_POOLED_BUFFERS = 96;

    @Shadow
    @Final
    private List<ScopedDensityBuffer> buffers;

    /**
     * @author Ferrum Hypernova
     * @reason O(1) swap-remove avoids shifting tail elements when reusing pooled density buffers.
     */
    @Overwrite
    private ScopedDensityBuffer tryTakeBest(int minCapacity, int maxCapacity) {
        List<ScopedDensityBuffer> list = this.buffers;
        int n = list.size();
        if (n == 0) {
            return null;
        }
        int bestIdx = -1;
        int bestCap = maxCapacity + 1;
        for (int i = n - 1; i >= 0; i--) {
            ScopedDensityBuffer buf = list.get(i);
            int cap = buf.capacity();
            if (cap == minCapacity) {
                int last = n - 1;
                if (i != last) {
                    list.set(i, list.get(last));
                }
                list.remove(last);
                return buf;
            }
            if (cap > minCapacity && cap < bestCap) {
                bestIdx = i;
                bestCap = cap;
            }
        }
        if (bestIdx == -1) {
            return null;
        }
        ScopedDensityBuffer best = list.get(bestIdx);
        int last = n - 1;
        if (bestIdx != last) {
            list.set(bestIdx, list.get(last));
        }
        list.remove(last);
        return best;
    }

    /**
     * @author Ferrum Hypernova
     * @reason Enforce a strict upper bound per pool so reclaimed buffers cannot grow unboundedly.
     */
    @Overwrite
    public void release(ScopedDensityBuffer buffer) {
        if (this.buffers.size() < FERRUM_MAX_POOLED_BUFFERS) {
            this.buffers.add(buffer);
        }
    }
}
