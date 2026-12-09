package dev.ferrum.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ferrum.cache.ShapeQueryCache;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

/**
 * Single-probe thread-local reference-identity cache for pure {@link VoxelShape} queries.
 * Handles trivial full-cube, empty-shape, and identity cases inline without invoking MixinExtras
 * varargs {@code Operation.call(Object...)}, eliminating the {@code 1.14%} JFR allocation site
 * caused by boxing trivial {@code Shapes.faceShapeOccludes} calls during meshing and lighting.
 * Automatically skipped by {@code FerrumMixinPlugin} when Lithium is installed or {@code opt.shapeCache=false}.
 */
@Mixin(Shapes.class)
public abstract class ShapesOptimizationMixin {
    @Unique private static final byte KIND_BLOCK_OCCLUDES = 1;
    @Unique private static final byte KIND_FACE_OCCLUDES = 2;
    @Unique private static final byte KIND_JOIN_NOT_EMPTY = 3;
    @Unique private static final byte KIND_MERGED_FACE_OCCLUDES = 4;

    @WrapMethod(method = "blockOccludes")
    private static boolean ferrum$wrapBlockOccludes(VoxelShape a, VoxelShape b, Direction dir, Operation<Boolean> original) {
        VoxelShape full = Shapes.block();
        if (a == full && b == full) {
            return true;
        }
        if (b.isEmpty()) {
            return false;
        }
        ShapeQueryCache cache = ShapeQueryCache.local();
        int idx = ShapeQueryCache.slotIndex(KIND_BLOCK_OCCLUDES, a, b, dir);
        int hit = cache.probeAt(idx, KIND_BLOCK_OCCLUDES, a, b, dir);
        if (hit >= 0) {
            return hit == 1;
        }
        boolean res = original.call(a, b, dir);
        cache.storeAt(idx, KIND_BLOCK_OCCLUDES, a, b, dir, res);
        return res;
    }

    /**
     * @author Ferrum Hypernova
     * @reason Pure zero-boxing fast path + thread-local identity cache (eliminates MixinExtras varargs allocation).
     */
    @Overwrite
    public static boolean faceShapeOccludes(VoxelShape a, VoxelShape b) {
        VoxelShape full = Shapes.block();
        if (a == full || b == full) {
            return true;
        }
        if (a.isEmpty() && b.isEmpty()) {
            return false;
        }
        ShapeQueryCache cache = ShapeQueryCache.local();
        int idx = ShapeQueryCache.slotIndex(KIND_FACE_OCCLUDES, a, b, null);
        int hit = cache.probeAt(idx, KIND_FACE_OCCLUDES, a, b, null);
        if (hit >= 0) {
            return hit == 1;
        }
        boolean res = !Shapes.joinIsNotEmpty(full, Shapes.joinUnoptimized(a, b, BooleanOp.OR), BooleanOp.ONLY_FIRST);
        cache.storeAt(idx, KIND_FACE_OCCLUDES, a, b, null, res);
        return res;
    }

    @WrapMethod(method = "joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z")
    private static boolean ferrum$wrapJoinIsNotEmpty(VoxelShape a, VoxelShape b, BooleanOp op, Operation<Boolean> original) {
        if (op.apply(false, false)) {
            return original.call(a, b, op);
        }
        if (a == b) {
            return !a.isEmpty() && op.apply(true, true);
        }
        boolean aEmpty = a.isEmpty();
        boolean bEmpty = b.isEmpty();
        if (aEmpty || bEmpty) {
            return op.apply(!aEmpty, !bEmpty);
        }
        ShapeQueryCache cache = ShapeQueryCache.local();
        int idx = ShapeQueryCache.slotIndex(KIND_JOIN_NOT_EMPTY, a, b, op);
        int hit = cache.probeAt(idx, KIND_JOIN_NOT_EMPTY, a, b, op);
        if (hit >= 0) {
            return hit == 1;
        }
        boolean res = original.call(a, b, op);
        cache.storeAt(idx, KIND_JOIN_NOT_EMPTY, a, b, op, res);
        return res;
    }

    @WrapMethod(method = "mergedFaceOccludes")
    private static boolean ferrum$wrapMergedFaceOccludes(VoxelShape a, VoxelShape b, Direction dir, Operation<Boolean> original) {
        VoxelShape full = Shapes.block();
        if (a == full || b == full) {
            return true;
        }
        ShapeQueryCache cache = ShapeQueryCache.local();
        int idx = ShapeQueryCache.slotIndex(KIND_MERGED_FACE_OCCLUDES, a, b, dir);
        int hit = cache.probeAt(idx, KIND_MERGED_FACE_OCCLUDES, a, b, dir);
        if (hit >= 0) {
            return hit == 1;
        }
        boolean res = original.call(a, b, dir);
        cache.storeAt(idx, KIND_MERGED_FACE_OCCLUDES, a, b, dir, res);
        return res;
    }
}
