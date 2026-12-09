package dev.ferrum.mixin;

import dev.ferrum.light.ColumnShardedLightTable;
import dev.ferrum.light.FerrumVisibleLightMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reads concurrent visible sky-light queries ({@code cached == false}) from a single acquire-loaded
 * column-atomic {@link ColumnShardedLightTable.Shard} containing both {@code topSections} and all
 * vertical {@link DataLayer} entries for that chunk column.
 * Automatically skipped when ScalableLux or Starlight is loaded or {@code opt.chunkLight=false}.
 */
@Mixin(SkyLightSectionStorage.class)
public abstract class SkyLightSectionStorageLightMixin
        extends LayerLightSectionStorage<SkyLightSectionStorage.SkyDataLayerStorageMap> {
    protected SkyLightSectionStorageLightMixin(LightChunkGetter chunkSource) {
        super(null, chunkSource, null);
    }

    @Inject(method = "getLightValue(JZ)I", at = @At("HEAD"), cancellable = true)
    private void ferrum$getVisibleSkyLight(long blockPos, boolean cached, CallbackInfoReturnable<Integer> cir) {
        if (cached) {
            return;
        }
        ColumnShardedLightTable table = ((FerrumVisibleLightMap) (Object) this.visibleSectionData).ferrum$visibleTable();
        if (table == null) {
            return;
        }
        long sectionPos = SectionPos.blockToSection(blockPos);
        int sectionY = SectionPos.y(sectionPos);
        long zeroNode = SectionPos.getZeroNode(sectionPos);
        ColumnShardedLightTable.Shard shard = table.shardForColumn(zeroNode);
        int lowestY = table.currentLowestY();
        int topY = shard.getTopSection(zeroNode, lowestY);
        if (topY == lowestY || sectionY >= topY) {
            cir.setReturnValue(15);
            return;
        }
        DataLayer layer = (DataLayer) shard.getSection(sectionPos);
        if (layer == null) {
            blockPos = BlockPos.getFlatIndex(blockPos);
            while (layer == null) {
                sectionY++;
                if (sectionY >= topY) {
                    cir.setReturnValue(15);
                    return;
                }
                sectionPos = SectionPos.offset(sectionPos, Direction.UP);
                layer = (DataLayer) shard.getSection(sectionPos);
            }
        }
        cir.setReturnValue(layer.get(
                SectionPos.sectionRelative(BlockPos.getX(blockPos)),
                SectionPos.sectionRelative(BlockPos.getY(blockPos)),
                SectionPos.sectionRelative(BlockPos.getZ(blockPos))
        ));
    }
}
