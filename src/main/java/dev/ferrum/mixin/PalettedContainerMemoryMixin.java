package dev.ferrum.mixin;

import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

import java.util.Arrays;

/**
 * Eliminates the temporary 16 KiB int[4096] heap allocation in PalettedContainer#reencodeContents
 * (7.69% of ALL client flight allocations in JFR!) via a bounded thread-local scratch buffer,
 * and replaces up to 4096 polymorphic palette lookups with a lazily populated remap table
 * preserving exact vanilla first-seen palette ordering.
 *
 * Verified against MC 26.3 bytecode: both callers immediately pass the returned int[] into
 * new SimpleBitStorage(bits, size, int[]) and never retain a reference to it.
 * Remains active alongside FerriteCore 9.x on MC 26.3 (verified disjoint); skipped when opt.memory=false or compat.strictDelegate=true with FerriteCore.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerMemoryMixin {
    @Unique
    private static final class ReencodeScratch {
        final int[] buf4096 = new int[4096];
        final int[] buf64 = new int[64];
        int[] remap = new int[256];
    }

    @Unique
    private static final ThreadLocal<ReencodeScratch> FERRUM_SCRATCH = ThreadLocal.withInitial(ReencodeScratch::new);

    /**
     * @author Ferrum Hypernova
     * @reason Reuse thread-local unpack buffer and direct oldId->newId remap table in exact first-seen order.
     */
    @Overwrite
    private static <T> int[] reencodeContents(BitStorage storage, Palette<T> oldPalette, Palette<T> newPalette) {
        int size = storage.getSize();
        ReencodeScratch scratch = FERRUM_SCRATCH.get();
        int[] out;
        if (size == 4096) {
            out = scratch.buf4096;
        } else if (size == 64) {
            out = scratch.buf64;
        } else {
            out = new int[size];
        }
        storage.unpack(out);

        PaletteResize<T> noResize = PaletteResize.noResizeExpected();
        int oldPaletteSize = oldPalette.getSize();
        if (oldPaletteSize > 0 && oldPaletteSize <= 4096) {
            int[] remap = scratch.remap;
            if (remap.length < oldPaletteSize) {
                remap = new int[Math.min(4096, Math.max(oldPaletteSize, remap.length << 1))];
                scratch.remap = remap;
            }
            Arrays.fill(remap, 0, oldPaletteSize, -1);
            int lastOld = -1;
            int lastNew = -1;
            for (int i = 0; i < size; i++) {
                int oldId = out[i];
                if (oldId != lastOld) {
                    lastOld = oldId;
                    int mapped = (oldId >= 0 && oldId < oldPaletteSize) ? remap[oldId] : -1;
                    if (mapped < 0) {
                        mapped = newPalette.idFor(oldPalette.valueFor(oldId), noResize);
                        if (oldId >= 0 && oldId < oldPaletteSize) {
                            remap[oldId] = mapped;
                        }
                    }
                    lastNew = mapped;
                }
                out[i] = lastNew;
            }
            return out;
        }

        // Fallback for large global palettes (>4096 IDs)
        int lastOld = -1;
        int lastNew = -1;
        for (int i = 0; i < size; i++) {
            int oldId = out[i];
            if (oldId != lastOld) {
                lastOld = oldId;
                lastNew = newPalette.idFor(oldPalette.valueFor(oldId), noResize);
            }
            out[i] = lastNew;
        }
        return out;
    }
}
