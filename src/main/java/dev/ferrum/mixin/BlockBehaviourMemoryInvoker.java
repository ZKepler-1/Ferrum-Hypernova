package dev.ferrum.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BlockBehaviour.class)
public interface BlockBehaviourMemoryInvoker {
    @Invoker("getRenderShape")
    RenderShape ferrum$invokeGetRenderShape(BlockState state);

    @Invoker("skipRendering")
    boolean ferrum$invokeSkipRendering(BlockState state, BlockState adjacent, Direction direction);
}
