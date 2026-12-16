package dev.ferrum.mixin;

import dev.ferrum.worldgen.MaterialRuleCompiler;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Specializes {@link ConditionRule#compile} into fused monomorphic evaluators for
 * {@code Condition -> BlockRule} and nested {@code Condition -> Condition -> ...} chains.
 */
@Mixin(ConditionRule.class)
public abstract class ConditionRuleWorldgenMixin {
    @Shadow
    @Final
    private MaterialCondition ifTrue;

    @Shadow
    @Final
    private MaterialRule thenRun;

    /**
     * @author Ferrum Hypernova
     * @reason Fuse condition chains and constant BlockRule leaves while preserving exact short-circuit order.
     */
    @Overwrite
    public RuleEvaluator compile(MaterialRuleContext ctx) {
        return MaterialRuleCompiler.compileCondition(this.ifTrue, this.thenRun, ctx);
    }
}
