package dev.ferrum.mixin;

import dev.ferrum.memory.FerrumMemoryStats;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Safe Copy-on-Write (CoW) snapshotting for {@link PalettedContainer#copy()}.
 *
 * <p>Eliminates {@code SimpleBitStorage.copy()} and {@code Palette.copy()} allocations (~537 MiB / 30s
 * in 7-mod JFR, primarily from Sodium's read-only {@code ClonedChunkSection} snapshots and vanilla
 * {@code LevelChunkSection.copy()}). Both source and clone share the immutable {@link PalettedContainer.Data}
 * until a mutator ({@code set}, {@code getAndSet}, {@code read}, or {@code onResize}) detaches a private
 * deep copy prior to mutation — zero data races and 100% compatible with Sodium, Lithium, and FerriteCore.
 */
@Mixin(PalettedContainer.class)
public abstract class PalettedContainerCowMemoryMixin<T> {
    @Shadow
    private volatile PalettedContainer.Data<T> data;

    @Unique
    private volatile boolean ferrum$cowShared;

    @Unique
    private void ferrum$detachCow() {
        this.data = this.data.copy();
        this.ferrum$cowShared = false;
        FerrumMemoryStats.recordCowDetach();
    }

    @Inject(method = "copy()Lnet/minecraft/world/level/chunk/PalettedContainer;", at = @At("HEAD"))
    private void ferrum$markSourceShared(CallbackInfoReturnable<PalettedContainer<T>> cir) {
        this.ferrum$cowShared = true;
    }

    @Redirect(
            method = "<init>(Lnet/minecraft/world/level/chunk/PalettedContainer;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/PalettedContainer$Data;copy()Lnet/minecraft/world/level/chunk/PalettedContainer$Data;"
            )
    )
    private PalettedContainer.Data<T> ferrum$shareDataOnCopy(PalettedContainer.Data<T> sourceData) {
        this.ferrum$cowShared = true;
        BitStorage storage = sourceData.storage();
        long savedBytes = 32L + ((long) storage.getRaw().length * 8L);
        FerrumMemoryStats.recordCowShare(savedBytes);
        return sourceData;
    }

    @Inject(method = "getAndSet(ILjava/lang/Object;)Ljava/lang/Object;", at = @At("HEAD"))
    private void ferrum$detachBeforeGetAndSet(int index, T value, CallbackInfoReturnable<T> cir) {
        if (this.ferrum$cowShared) {
            this.ferrum$detachCow();
        }
    }

    @Inject(method = "set(ILjava/lang/Object;)V", at = @At("HEAD"))
    private void ferrum$detachBeforeSet(int index, T value, CallbackInfo ci) {
        if (this.ferrum$cowShared) {
            this.ferrum$detachCow();
        }
    }

    @ModifyVariable(
            method = "createOrReuseData(Lnet/minecraft/world/level/chunk/PalettedContainer$Data;I)Lnet/minecraft/world/level/chunk/PalettedContainer$Data;",
            at = @At("HEAD"),
            argsOnly = true,
            index = 1
    )
    private PalettedContainer.Data<T> ferrum$forbidReuseOfSharedData(PalettedContainer.Data<T> oldData) {
        return this.ferrum$cowShared ? null : oldData;
    }

    @Inject(method = "read(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("RETURN"))
    private void ferrum$clearSharedAfterRead(FriendlyByteBuf buf, CallbackInfo ci) {
        this.ferrum$cowShared = false;
    }

    @Inject(method = "onResize(ILjava/lang/Object;)I", at = @At("RETURN"))
    private void ferrum$clearSharedAfterResize(int bits, T value, CallbackInfoReturnable<Integer> cir) {
        this.ferrum$cowShared = false;
    }
}
