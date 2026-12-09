package dev.ferrum.mixin;

import dev.ferrum.light.ColumnShardedLightTable;
import dev.ferrum.light.FerrumVisibleLightMap;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

/**
 * Two-stage cache for DataLayerStorageMap#getLayer (1.28% client JFR CPU):
 *  - L0: 1-entry inline MRU check (zero hash multiply for consecutive same-section block reads).
 *  - L1: 8-slot direct-mapped cache indexed by HashCommon.mix(key) (eliminates 2-slot neighbor thrash).
 * Automatically skipped when ScalableLux or Starlight is installed.
 */
@Mixin(DataLayerStorageMap.class)
public abstract class DataLayerStorageMapLightMixin implements FerrumVisibleLightMap {
    @Unique private static final int FERRUM_CACHE_SIZE = 8;
    @Unique private static final int FERRUM_CACHE_MASK = FERRUM_CACHE_SIZE - 1;
    @Unique private static final long FERRUM_EMPTY_KEY = Long.MAX_VALUE;

    @Shadow private boolean cacheEnabled;
    @Shadow @Final protected Long2ObjectOpenHashMap<DataLayer> map;

    @Unique private long ferrum$lastKey0 = FERRUM_EMPTY_KEY;
    @Unique private DataLayer ferrum$lastVal0 = null;
    @Unique private final long[] ferrum$keys = new long[FERRUM_CACHE_SIZE];
    @Unique private final DataLayer[] ferrum$vals = new DataLayer[FERRUM_CACHE_SIZE];
    @Unique private ColumnShardedLightTable ferrum$visibleTable;

    @Override
    public void ferrum$attachVisibleTable(ColumnShardedLightTable table) {
        this.ferrum$visibleTable = table;
    }

    @Override
    public ColumnShardedLightTable ferrum$visibleTable() {
        return this.ferrum$visibleTable;
    }

    @Override
    public Long2ObjectOpenHashMap<DataLayer> ferrum$rawMap() {
        return this.map;
    }

    @Inject(method = "hasLayer(J)Z", at = @At("HEAD"), cancellable = true)
    private void ferrum$hasLayerVisible(long sectionPos, CallbackInfoReturnable<Boolean> cir) {
        ColumnShardedLightTable visible = this.ferrum$visibleTable;
        if (visible != null) {
            cir.setReturnValue(visible.getSection(sectionPos) != null);
        }
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$initCache(Long2ObjectOpenHashMap<DataLayer> map, CallbackInfo ci) {
        Arrays.fill(this.ferrum$keys, FERRUM_EMPTY_KEY);
    }

    /**
     * @author Ferrum Hypernova
     * @reason Inline MRU hit avoids hash multiply on same-section loops; 8-slot L1 stops neighbor thrashing.
     */
    @Overwrite
    public DataLayer getLayer(long sectionPos) {
        if (this.cacheEnabled) {
            if (this.ferrum$lastKey0 == sectionPos) {
                return this.ferrum$lastVal0;
            }
            int slot = (int) HashCommon.mix(sectionPos) & FERRUM_CACHE_MASK;
            if (this.ferrum$keys[slot] == sectionPos) {
                DataLayer hit = this.ferrum$vals[slot];
                this.ferrum$lastKey0 = sectionPos;
                this.ferrum$lastVal0 = hit;
                return hit;
            }
            DataLayer layer = this.map.get(sectionPos);
            if (layer != null) {
                this.ferrum$lastKey0 = sectionPos;
                this.ferrum$lastVal0 = layer;
                this.ferrum$keys[slot] = sectionPos;
                this.ferrum$vals[slot] = layer;
            }
            return layer;
        }
        ColumnShardedLightTable visible = this.ferrum$visibleTable;
        if (visible != null) {
            return (DataLayer) visible.getSection(sectionPos);
        }
        return this.map.get(sectionPos);
    }

    @Inject(method = "clearCache()V", at = @At("HEAD"))
    private void ferrum$clearDirectCache(CallbackInfo ci) {
        this.ferrum$lastKey0 = FERRUM_EMPTY_KEY;
        this.ferrum$lastVal0 = null;
        Arrays.fill(this.ferrum$keys, FERRUM_EMPTY_KEY);
        Arrays.fill(this.ferrum$vals, null);
    }

    @Inject(method = "setLayer(JLnet/minecraft/world/level/chunk/DataLayer;)V", at = @At("TAIL"))
    private void ferrum$onSetLayer(long sectionPos, DataLayer layer, CallbackInfo ci) {
        if (this.cacheEnabled) {
            int slot = (int) HashCommon.mix(sectionPos) & FERRUM_CACHE_MASK;
            if (layer != null) {
                this.ferrum$lastKey0 = sectionPos;
                this.ferrum$lastVal0 = layer;
                this.ferrum$keys[slot] = sectionPos;
                this.ferrum$vals[slot] = layer;
            } else {
                if (this.ferrum$lastKey0 == sectionPos) {
                    this.ferrum$lastKey0 = FERRUM_EMPTY_KEY;
                    this.ferrum$lastVal0 = null;
                }
                if (this.ferrum$keys[slot] == sectionPos) {
                    this.ferrum$keys[slot] = FERRUM_EMPTY_KEY;
                    this.ferrum$vals[slot] = null;
                }
            }
        }
    }

    @Inject(method = "removeLayer(J)Lnet/minecraft/world/level/chunk/DataLayer;", at = @At("TAIL"))
    private void ferrum$onRemoveLayer(long sectionPos, CallbackInfoReturnable<DataLayer> cir) {
        if (this.ferrum$lastKey0 == sectionPos) {
            this.ferrum$lastKey0 = FERRUM_EMPTY_KEY;
            this.ferrum$lastVal0 = null;
        }
        int slot = (int) HashCommon.mix(sectionPos) & FERRUM_CACHE_MASK;
        if (this.ferrum$keys[slot] == sectionPos) {
            this.ferrum$keys[slot] = FERRUM_EMPTY_KEY;
            this.ferrum$vals[slot] = null;
        }
    }
}
