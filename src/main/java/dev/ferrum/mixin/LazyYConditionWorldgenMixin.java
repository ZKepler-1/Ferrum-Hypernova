package dev.ferrum.mixin;

import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Replaces boxed {@link Boolean} caching in {@link MaterialRuleContext.LazyYCondition} with a
 * primitive {@code byte} tri-state ({@code 0 = unset, 1 = false, 2 = true}), eliminating reference
 * dereferences and G1GC post-write card-table barriers inside {@code MaterialSystem.buildSurface}.
 */
@Mixin(MaterialRuleContext.LazyYCondition.class)
public abstract class LazyYConditionWorldgenMixin {
    @Shadow
    @Final
    protected MaterialRuleContext context;

    @Shadow
    private long lastUpdate;

    @Shadow
    protected abstract boolean compute();

    @Unique
    private byte ferrum$state;

    /**
     * @author Ferrum Hypernova
     * @reason Primitive tri-state avoids Boolean field writes (G1GC write barriers) and unboxing per surface block.
     */
    @Overwrite
    public boolean test() {
        long current = this.context.lastUpdateY;
        if (current == this.lastUpdate) {
            byte s = this.ferrum$state;
            if (s == 0) {
                throw new IllegalStateException("Update triggered but the result is null");
            }
            return s == 2;
        }
        this.lastUpdate = current;
        boolean value = this.compute();
        this.ferrum$state = value ? (byte) 2 : (byte) 1;
        return value;
    }
}
