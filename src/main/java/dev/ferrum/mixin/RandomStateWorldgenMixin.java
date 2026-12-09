package dev.ferrum.mixin;

import dev.ferrum.worldgen.DensityPoolBudget;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBufferPool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Extends idle {@link DensityBufferPool} retention in {@link RandomState} from 20 ticks (1s)
 * to 100 ticks (5s) so bursty chunk-streaming workers do not repeatedly drop and re-allocate
 * 384 KiB terrain density buffers across brief 1-second lulls, while still reclaiming all idle
 * buffers automatically 5 seconds after generation ceases.
 */
@Mixin(RandomState.class)
public abstract class RandomStateWorldgenMixin {
    @Redirect(
        method = "acquireDensityBufferPool",
        at = @At(
            value = "NEW",
            target = "(I)Lnet/minecraft/world/level/levelgen/densityfunction/DensityBufferPool;"
        )
    )
    private DensityBufferPool ferrum$createLongerRetentionPool(int vanillaMaxAge) {
        return new DensityBufferPool(Math.max(vanillaMaxAge, DensityPoolBudget.retentionTicks()));
    }
}
