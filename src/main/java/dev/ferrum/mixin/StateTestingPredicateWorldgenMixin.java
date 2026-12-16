package dev.ferrum.mixin;

import dev.ferrum.worldgen.PredicatePosScratch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.blockpredicates.StateTestingPredicate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates ~305 MiB / 30s of {@code BlockPos#offset(Vec3i)} immutable allocations inside
 * {@link StateTestingPredicate#test(LevelAccessor, BlockPos)} during feature/environment-scan placement.
 */
@Mixin(StateTestingPredicate.class)
public abstract class StateTestingPredicateWorldgenMixin {
    @Shadow
    @Final
    protected Vec3i offset;

    @Shadow
    protected abstract boolean test(BlockState state);

    @Unique
    private boolean ferrum$zeroOffset;

    @Unique
    private int ferrum$ox, ferrum$oy, ferrum$oz;

    @Inject(method = "<init>(Lnet/minecraft/core/Vec3i;)V", at = @At("TAIL"))
    private void ferrum$cacheOffset(Vec3i offset, CallbackInfo ci) {
        this.ferrum$ox = offset.getX();
        this.ferrum$oy = offset.getY();
        this.ferrum$oz = offset.getZ();
        this.ferrum$zeroOffset = (this.ferrum$ox | this.ferrum$oy | this.ferrum$oz) == 0;
    }

    /**
     * @author Ferrum Hypernova
     * @reason Avoid immutable BlockPos allocation on zero or non-zero read-only offset lookups.
     */
    @Overwrite
    public final boolean test(LevelAccessor level, BlockPos origin) {
        if (this.ferrum$zeroOffset) {
            return this.test(level.getBlockState(origin));
        }
        BlockPos.MutableBlockPos tmp = PredicatePosScratch.borrow(
                origin.getX() + this.ferrum$ox,
                origin.getY() + this.ferrum$oy,
                origin.getZ() + this.ferrum$oz
        );
        try {
            return this.test(level.getBlockState(tmp));
        } finally {
            PredicatePosScratch.release(tmp);
        }
    }
}
