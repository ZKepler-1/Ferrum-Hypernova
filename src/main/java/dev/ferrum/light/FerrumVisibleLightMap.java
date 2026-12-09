package dev.ferrum.light;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * Duck bridge attaching a wait-free {@link ColumnShardedLightTable} to the visible
 * {@code DataLayerStorageMap} snapshot inside {@code LayerLightSectionStorage}.
 */
public interface FerrumVisibleLightMap {
    void ferrum$attachVisibleTable(ColumnShardedLightTable table);

    ColumnShardedLightTable ferrum$visibleTable();

    Long2ObjectOpenHashMap<DataLayer> ferrum$rawMap();
}
