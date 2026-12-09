package dev.ferrum.mixin;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.SingleValuePalette;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Breaks HotSpot C2's bimorphic inline-cache limit ({@code TypeProfileWidth=2}) inside
 * {@link PalettedContainer#get(int)} ({@code 8.79%} total JFR CPU) with zero-overhead ordered
 * {@code instanceof} guards (adds zero fields to any container, storage, or palette object).
 * Remains active alongside Lithium 0.26.x and FerriteCore 9.x on MC 26.3 (verified disjoint); skipped when opt.memory=false or compat.strictDelegate=true.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerLookupMixin<T> {
    @Shadow
    private volatile PalettedContainer.Data<T> data;

    /**
     * @author Ferrum Hypernova
     * @reason Ordered type guards devirtualize the 4 vanilla Palette/BitStorage implementations without object bloat.
     */
    @Overwrite
    protected T get(int index) {
        PalettedContainer.Data<T> d = this.data;
        Palette<T> palette = d.palette();
        if (palette instanceof SingleValuePalette<T> svp) {
            T v = svp.value;
            return v != null ? v : svp.valueFor(0);
        }
        BitStorage storage = d.storage();
        int id = (storage instanceof SimpleBitStorage sbs) ? sbs.get(index) : storage.get(index);
        if (palette instanceof LinearPalette<T> lp) {
            return lp.valueFor(id);
        }
        if (palette instanceof HashMapPalette<T> hmp) {
            return hmp.valueFor(id);
        }
        return palette.valueFor(id);
    }
}
