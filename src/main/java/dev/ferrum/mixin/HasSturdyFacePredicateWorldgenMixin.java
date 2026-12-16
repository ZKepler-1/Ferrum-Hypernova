package dev.ferrum.mixin;

import dev.ferrum.worldgen.PredicatePosScratch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.blockpredicates.HasSturdyFacePredicate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Eliminates ~54 MiB / 30s of {@code BlockPos#offset(Vec3i)} immutable allocations inside
 * {@link HasSturdyFacePredicate#test(LevelAccessor, BlockPos)}.
 */
@Mixin(HasSturdyFacePredicate.class)
public abstract class HasSturdyFacePredicateWorldgenMixin {
    @Shadow
    @Final
    private Vec3i offset;

    @Shadow
    @Final
    private Direction direction;

    @Unique
    private boolean ferrum$zeroOffset;

    @Unique
    private int ferrum$ox, ferrum$oy, ferrum$oz;

    @Inject(method = "<init>(Lnet/minecraft/core/Vec3i;Lnet/minecraft/core/Direction;)V", at = @At("TAIL"))
    private void ferrum$cacheOffset(Vec3i offset, Direction direction, CallbackInfo ci) {
        this.ferrum$ox = offset.getX();
        this.ferrum$oy = offset.getY();
        this.ferrum$oz = offset.getZ();
        this.ferrum$zeroOffset = (this.ferrum$ox | this.ferrum$oy | this.ferrum$oz) == 0;
    }

    /**
     * @author Ferrum Hypernova
     * @reason Avoid immutable BlockPos allocation on read-only sturdy-face predicate checks.
     */
    @Overwrite
    public boolean test(LevelAccessor level, BlockPos origin) {
        if (this.ferrum$zeroOffset) {
            return level.getBlockState(origin).isFaceSturdy(level, origin, this.direction);
        }
        BlockPos.MutableBlockPos tmp = PredicatePosScratch.borrow(
                origin.getX() + this.ferrum$ox,
                origin.getY() + this.ferrum$oy,
                origin.getZ() + this.ferrum$oz
        );
        try {
            return level.getBlockState(tmp).isFaceSturdy(level, tmp, this.direction);
        } finally {
            PredicatePosScratch.release(tmp);
        }
    }
}
