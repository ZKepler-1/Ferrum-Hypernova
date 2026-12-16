package dev.ferrum.worldgen;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;

import java.util.ArrayList;
import java.util.List;

/**
 * Specialized compiler for Minecraft 26.3's {@code MaterialSystem} rules:
 * <ol>
 *   <li>Flattens nested {@link SequenceRule} and {@link MaterialRule.HolderHolder} wrappers into a
 *       single flat {@code RuleEvaluator[]} array, eliminating deep recursive lambda chains.</li>
 *   <li>Fuses {@link ConditionRule} wrapping {@link BlockRule} or nested {@link ConditionRule}s into
 *       monomorphic final evaluators while preserving exact short-circuit evaluation order.</li>
 * </ol>
 */
public final class MaterialRuleCompiler {
    private static final RuleEvaluator EMPTY = (x, y, z) -> null;

    private MaterialRuleCompiler() {}

    public static MaterialRule unwrap(MaterialRule rule) {
        MaterialRule cur = rule;
        while (cur instanceof MaterialRule.HolderHolder hh) {
            cur = hh.holder().value();
        }
        return cur;
    }

    public static RuleEvaluator compileSequence(List<MaterialRule> rules, MaterialRuleContext ctx) {
        if (rules.isEmpty()) {
            return EMPTY;
        }
        if (rules.size() == 1) {
            return compileRule(rules.getFirst(), ctx);
        }
        ArrayList<RuleEvaluator> flat = new ArrayList<>(rules.size() + 4);
        collectFlattened(rules, ctx, flat);
        int n = flat.size();
        if (n == 0) {
            return EMPTY;
        }
        if (n == 1) {
            return flat.getFirst();
        }
        return new FlatSequenceEvaluator(flat.toArray(new RuleEvaluator[0]));
    }

    private static RuleEvaluator compileRule(MaterialRule rule, MaterialRuleContext ctx) {
        MaterialRule unwrapped = unwrap(rule);
        if (unwrapped instanceof SequenceRule seq) {
            return compileSequence(seq.sequence(), ctx);
        }
        if (unwrapped instanceof ConditionRule cr) {
            return compileCondition(cr.ifTrue(), cr.thenRun(), ctx);
        }
        return unwrapped.compile(ctx);
    }

    private static void collectFlattened(List<MaterialRule> rules, MaterialRuleContext ctx, ArrayList<RuleEvaluator> out) {
        for (int i = 0, n = rules.size(); i < n; i++) {
            MaterialRule unwrapped = unwrap(rules.get(i));
            if (unwrapped instanceof SequenceRule seq) {
                collectFlattened(seq.sequence(), ctx, out);
            } else {
                RuleEvaluator compiled = (unwrapped instanceof ConditionRule cr)
                        ? compileCondition(cr.ifTrue(), cr.thenRun(), ctx)
                        : unwrapped.compile(ctx);
                if (compiled == EMPTY) {
                    continue;
                }
                if (compiled instanceof FlatSequenceEvaluator nested) {
                    RuleEvaluator[] arr = nested.evaluators;
                    for (int j = 0; j < arr.length; j++) {
                        out.add(arr[j]);
                    }
                } else {
                    out.add(compiled);
                }
                // An unconditional BlockRule always returns a non-null state; later rules are unreachable.
                if (unwrapped instanceof BlockRule) {
                    break;
                }
            }
        }
    }

    public static RuleEvaluator compileCondition(MaterialCondition firstCond, MaterialRule thenRun, MaterialRuleContext ctx) {
        ConditionEvaluator c0 = firstCond.compile(ctx);
        MaterialRule target = unwrap(thenRun);
        if (target instanceof BlockRule br) {
            return new Cond1BlockEvaluator(c0, br.resultState());
        }
        if (target instanceof ConditionRule cr2) {
            ConditionEvaluator c1 = cr2.ifTrue().compile(ctx);
            MaterialRule target2 = unwrap(cr2.thenRun());
            if (target2 instanceof BlockRule br2) {
                return new Cond2BlockEvaluator(c0, c1, br2.resultState());
            }
            if (target2 instanceof ConditionRule cr3) {
                ConditionEvaluator c2 = cr3.ifTrue().compile(ctx);
                MaterialRule target3 = unwrap(cr3.thenRun());
                if (target3 instanceof BlockRule br3) {
                    return new Cond3BlockEvaluator(c0, c1, c2, br3.resultState());
                }
                return new Cond3RuleEvaluator(c0, c1, c2, target3.compile(ctx));
            }
            return new Cond2RuleEvaluator(c0, c1, target2.compile(ctx));
        }
        return new Cond1RuleEvaluator(c0, target.compile(ctx));
    }

    public static final class FlatSequenceEvaluator implements RuleEvaluator {
        final RuleEvaluator[] evaluators;

        FlatSequenceEvaluator(RuleEvaluator[] evaluators) {
            this.evaluators = evaluators;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            RuleEvaluator[] arr = this.evaluators;
            for (int i = 0, len = arr.length; i < len; i++) {
                BlockState s = arr[i].tryApply(x, y, z);
                if (s != null) {
                    return s;
                }
            }
            return null;
        }
    }

    public static final class Cond1BlockEvaluator implements RuleEvaluator {
        private final ConditionEvaluator cond;
        private final BlockState state;

        Cond1BlockEvaluator(ConditionEvaluator cond, BlockState state) {
            this.cond = cond;
            this.state = state;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            return this.cond.test() ? this.state : null;
        }
    }

    public static final class Cond2BlockEvaluator implements RuleEvaluator {
        private final ConditionEvaluator c0;
        private final ConditionEvaluator c1;
        private final BlockState state;

        Cond2BlockEvaluator(ConditionEvaluator c0, ConditionEvaluator c1, BlockState state) {
            this.c0 = c0;
            this.c1 = c1;
            this.state = state;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            return (this.c0.test() && this.c1.test()) ? this.state : null;
        }
    }

    public static final class Cond3BlockEvaluator implements RuleEvaluator {
        private final ConditionEvaluator c0;
        private final ConditionEvaluator c1;
        private final ConditionEvaluator c2;
        private final BlockState state;

        Cond3BlockEvaluator(ConditionEvaluator c0, ConditionEvaluator c1, ConditionEvaluator c2, BlockState state) {
            this.c0 = c0;
            this.c1 = c1;
            this.c2 = c2;
            this.state = state;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            return (this.c0.test() && this.c1.test() && this.c2.test()) ? this.state : null;
        }
    }

    public static final class Cond1RuleEvaluator implements RuleEvaluator {
        private final ConditionEvaluator cond;
        private final RuleEvaluator next;

        Cond1RuleEvaluator(ConditionEvaluator cond, RuleEvaluator next) {
            this.cond = cond;
            this.next = next;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            return this.cond.test() ? this.next.tryApply(x, y, z) : null;
        }
    }

    public static final class Cond2RuleEvaluator implements RuleEvaluator {
        private final ConditionEvaluator c0;
        private final ConditionEvaluator c1;
        private final RuleEvaluator next;

        Cond2RuleEvaluator(ConditionEvaluator c0, ConditionEvaluator c1, RuleEvaluator next) {
            this.c0 = c0;
            this.c1 = c1;
            this.next = next;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            return (this.c0.test() && this.c1.test()) ? this.next.tryApply(x, y, z) : null;
        }
    }

    public static final class Cond3RuleEvaluator implements RuleEvaluator {
        private final ConditionEvaluator c0;
        private final ConditionEvaluator c1;
        private final ConditionEvaluator c2;
        private final RuleEvaluator next;

        Cond3RuleEvaluator(ConditionEvaluator c0, ConditionEvaluator c1, ConditionEvaluator c2, RuleEvaluator next) {
            this.c0 = c0;
            this.c1 = c1;
            this.c2 = c2;
            this.next = next;
        }

        @Override
        public BlockState tryApply(int x, int y, int z) {
            return (this.c0.test() && this.c1.test() && this.c2.test()) ? this.next.tryApply(x, y, z) : null;
        }
    }
}
