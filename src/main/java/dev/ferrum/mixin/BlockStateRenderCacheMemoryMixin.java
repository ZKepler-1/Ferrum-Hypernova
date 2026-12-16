package dev.ferrum.mixin;

import dev.ferrum.memory.BlockBehaviourFastPath;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Caches two immutable render flags in a single packed byte on {@link BlockBehaviour.BlockStateBase}
 * during {@link BlockBehaviour.BlockStateBase#initCache()}:
 * <ul>
 *   <li>{@code RenderShape} ({@code MODEL} vs {@code INVISIBLE}) — cuts ~111 CPU samples in chunk meshing.</li>
 *   <li>Default {@code skipRendering -> false} fast path — cuts ~393 CPU samples in Sodium/vanilla face culling.</li>
 * </ul>
 * Uses only 1 byte (fits inside existing object alignment padding) and has zero conflict with Sodium,
 * Lithium, or FerriteCore.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateRenderCacheMemoryMixin {
    @Unique private static final byte FLAG_SHAPE_CACHED = 0x01;
    @Unique private static final byte FLAG_SHAPE_MODEL = 0x02;
    @Unique private static final byte FLAG_DEFAULT_SKIP_FALSE = 0x04;

    @Unique
    private byte ferrum$renderFlags;

    @Shadow
    public abstract Block getBlock();

    @Shadow
    protected abstract BlockState asState();

    @Inject(method = "initCache()V", at = @At("TAIL"))
    private void ferrum$cacheRenderFlags(CallbackInfo ci) {
        Block block = this.getBlock();
        byte flags = 0;
        RenderShape shape = ((BlockBehaviourMemoryInvoker) block).ferrum$invokeGetRenderShape(this.asState());
        if (shape == RenderShape.MODEL) {
            flags |= FLAG_SHAPE_CACHED | FLAG_SHAPE_MODEL;
        } else if (shape == RenderShape.INVISIBLE) {
            flags |= FLAG_SHAPE_CACHED;
        }
        if (BlockBehaviourFastPath.usesDefaultSkipRendering(block.getClass())) {
            flags |= FLAG_DEFAULT_SKIP_FALSE;
        }
        this.ferrum$renderFlags = flags;
    }

    /**
     * @author Ferrum Hypernova
     * @reason Return cached RenderShape via 1-byte bit test instead of megamorphic Block virtual dispatch.
     */
    @Overwrite
    public RenderShape getRenderShape() {
        byte f = this.ferrum$renderFlags;
        if ((f & FLAG_SHAPE_CACHED) != 0) {
            return (f & FLAG_SHAPE_MODEL) != 0 ? RenderShape.MODEL : RenderShape.INVISIBLE;
        }
        return ((BlockBehaviourMemoryInvoker) this.getBlock()).ferrum$invokeGetRenderShape(this.asState());
    }

    /**
     * @author Ferrum Hypernova
     * @reason Short-circuit unmodified BlockBehaviour#skipRendering -> false via 1-byte bit test.
     */
    @Overwrite
    public boolean skipRendering(BlockState adjacent, Direction direction) {
        if ((this.ferrum$renderFlags & FLAG_DEFAULT_SKIP_FALSE) != 0) {
            return false;
        }
        return ((BlockBehaviourMemoryInvoker) this.getBlock()).ferrum$invokeSkipRendering(this.asState(), adjacent, direction);
    }
}
