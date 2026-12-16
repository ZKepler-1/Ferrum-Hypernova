package dev.ferrum.mixin;

import dev.ferrum.worldgen.BulkSectionAccessPool;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reuses bounded per-thread {@link Long2ObjectOpenHashMap} instances across short-lived
 * {@link BulkSectionAccess} try-with-resources scopes (~174 MiB / 30s in 7-mod JFR).
 */
@Mixin(BulkSectionAccess.class)
public abstract class BulkSectionAccessWorldgenMixin {
    @Shadow
    @Final
    private Long2ObjectMap<LevelChunkSection> acquiredSections;

    @Unique
    private boolean ferrum$returned;

    @Redirect(
            method = "<init>(Lnet/minecraft/world/level/LevelAccessor;)V",
            at = @At(
                    value = "NEW",
                    target = "()Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;"
            )
    )
    private Long2ObjectOpenHashMap<LevelChunkSection> ferrum$borrowSectionMap() {
        return BulkSectionAccessPool.borrow();
    }

    @Inject(method = "close()V", at = @At("TAIL"))
    private void ferrum$releaseSectionMap(CallbackInfo ci) {
        if (!this.ferrum$returned && this.acquiredSections instanceof Long2ObjectOpenHashMap<LevelChunkSection> map) {
            this.ferrum$returned = true;
            BulkSectionAccessPool.release(map);
        }
    }
}
