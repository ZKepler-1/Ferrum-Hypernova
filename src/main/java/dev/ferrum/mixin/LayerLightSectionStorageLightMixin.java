package dev.ferrum.mixin;

import dev.ferrum.light.ColumnShardedLightTable;
import dev.ferrum.light.FerrumVisibleLightMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces vanilla's full-map {@code Long2ObjectOpenHashMap.clone()} / {@code Long2IntOpenHashMap.clone()}
 * during {@link LayerLightSectionStorage#swapSectionMap()} (~8.4% of steady-state flight allocations
 * across Vanilla, Sodium+Ferrum, and the 7-mod stack) with incremental 256-shard column-atomic publication.
 * Automatically skipped when ScalableLux or Starlight is loaded or {@code opt.chunkLight=false}.
 */
@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageLightMixin<M extends DataLayerStorageMap<M>> {
    @Shadow protected volatile M visibleSectionData;
    @Shadow @Final protected M updatingSectionData;
    @Shadow @Final protected LongSet changedSections;

    @Unique private ColumnShardedLightTable ferrum$visibleTable;
    @Unique private boolean ferrum$isSky;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$initVisibleShards(CallbackInfo ci) {
        boolean isSky = (Object) this instanceof SkyLightSectionStorage;
        this.ferrum$isSky = isSky;
        ColumnShardedLightTable table = new ColumnShardedLightTable(isSky);
        Long2ObjectOpenHashMap<DataLayer> raw = ((FerrumVisibleLightMap) this.updatingSectionData).ferrum$rawMap();
        if (!raw.isEmpty()) {
            for (Long2ObjectMap.Entry<DataLayer> e : Long2ObjectMaps.fastIterable(raw)) {
                table.putOrRemoveSection(e.getLongKey(), e.getValue());
            }
        }
        int lowestY = Integer.MAX_VALUE;
        if (isSky && this.updatingSectionData instanceof SkyLightSectionStorage.SkyDataLayerStorageMap sky) {
            lowestY = sky.currentLowestY;
            Long2IntOpenHashMap tops = sky.topSections;
            if (!tops.isEmpty()) {
                for (Long2IntMap.Entry e : Long2IntMaps.fastIterable(tops)) {
                    table.putOrRemoveTopSection(e.getLongKey(), true, e.getIntValue());
                }
            }
        }
        table.publishDirty(lowestY);
        this.ferrum$visibleTable = table;
        ((FerrumVisibleLightMap) this.visibleSectionData).ferrum$attachVisibleTable(table);
    }

    @Inject(method = "swapSectionMap()V", at = @At("HEAD"))
    private void ferrum$publishChangedShards(CallbackInfo ci) {
        LongSet changed = this.changedSections;
        if (changed.isEmpty()) {
            return;
        }
        ColumnShardedLightTable table = this.ferrum$visibleTable;
        if (table == null) {
            return;
        }
        Long2ObjectOpenHashMap<DataLayer> srcMap = ((FerrumVisibleLightMap) this.updatingSectionData).ferrum$rawMap();
        LongIterator it = changed.iterator();
        if (this.ferrum$isSky && this.updatingSectionData instanceof SkyLightSectionStorage.SkyDataLayerStorageMap sky) {
            Long2IntOpenHashMap tops = sky.topSections;
            while (it.hasNext()) {
                long pos = it.nextLong();
                table.putOrRemoveSection(pos, srcMap.get(pos));
                long col = SectionPos.getZeroNode(pos);
                boolean hasTop = tops.containsKey(col);
                table.putOrRemoveTopSection(col, hasTop, hasTop ? tops.get(col) : 0);
            }
            table.publishDirty(sky.currentLowestY);
        } else {
            while (it.hasNext()) {
                long pos = it.nextLong();
                table.putOrRemoveSection(pos, srcMap.get(pos));
            }
            table.publishDirty(Integer.MAX_VALUE);
        }
        // Clearing changedSections suppresses the full-map clone inside vanilla swapSectionMap()
        // while leaving sectionsAffectedByLightUpdates dispatch completely untouched.
        changed.clear();
    }
}
