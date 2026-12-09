package dev.ferrum.mixin;

import dev.ferrum.worldgen.XoroshiroFastMath;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.VerticalGradientCondition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates per-block {@link XoroshiroRandomSource} heap allocations inside
 * {@link VerticalGradientCondition} (bedrock & deepslate transition gradients during
 * {@code MaterialSystem.buildSurface}), computing the exact same first {@code nextFloat()}
 * via stateless 64-bit arithmetic (0-ULP bit-exact).
 */
@Mixin(VerticalGradientCondition.class)
public abstract class VerticalGradientConditionWorldgenMixin {
    @Shadow
    @Final
    private Identifier randomName;

    @Shadow
    @Final
    private VerticalAnchor trueAtAndBelow;

    @Shadow
    @Final
    private VerticalAnchor falseAtAndAbove;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void ferrum$compileZeroAlloc(MaterialRuleContext ctx, CallbackInfoReturnable<ConditionEvaluator> cir) {
        PositionalRandomFactory factory = ctx.getOrCreateRandomFactory(this.randomName);
        if (!(factory instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory xorFactory)) {
            return;
        }
        final int trueY = ctx.resolveAnchorY(this.trueAtAndBelow);
        final int falseY = ctx.resolveAnchorY(this.falseAtAndAbove);
        final long seedLo = xorFactory.seedLo;
        final long seedHi = xorFactory.seedHi;
        cir.setReturnValue(new MaterialRuleContext.LazyYCondition(ctx) {
            @Override
            protected boolean compute() {
                int y = this.context.blockY();
                if (y <= trueY) {
                    return true;
                }
                if (y >= falseY) {
                    return false;
                }
                double threshold = Mth.map((double) y, (double) trueY, (double) falseY, 1.0, 0.0);
                float roll = XoroshiroFastMath.firstNextFloat(
                    seedLo, seedHi, this.context.blockX(), y, this.context.blockZ());
                return (double) roll < threshold;
            }
        });
    }
}
