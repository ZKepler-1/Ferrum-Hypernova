package dev.ferrum.mixin;

import dev.ferrum.worldgen.MaterialRuleCompiler;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.List;

/**
 * Flattens nested {@link SequenceRule} and {@link MaterialRule.HolderHolder} chains during
 * material-rule compilation, cutting deep recursive interface dispatch in {@code Worker-Main}.
 */
@Mixin(SequenceRule.class)
public abstract class SequenceRuleWorldgenMixin {
    @Shadow
    @Final
    private List<MaterialRule> sequence;

    /**
     * @author Ferrum Hypernova
     * @reason Flatten nested SequenceRule trees into a single contiguous array evaluator.
     */
    @Overwrite
    public RuleEvaluator compile(MaterialRuleContext ctx) {
        return MaterialRuleCompiler.compileSequence(this.sequence, ctx);
    }
}
