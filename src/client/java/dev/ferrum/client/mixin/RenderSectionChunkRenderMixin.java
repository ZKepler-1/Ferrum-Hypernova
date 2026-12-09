package dev.ferrum.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ferrum.client.render.FerrumRenderSectionCache;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Mirrors {@code sectionMesh} in a single volatile field on {@link SectionRenderDispatcher.RenderSection}
 * to skip the dependent {@code AtomicReference} wrapper dereference on every visible section without
 * bloating {@code ViewArea} working-set footprint.
 * Automatically skipped when Sodium is installed.
 */
@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class RenderSectionChunkRenderMixin implements FerrumRenderSectionCache {
    @Shadow @Final private AtomicReference<SectionMesh> sectionMesh;

    @Unique private volatile SectionMesh ferrum$directMesh;
    @Unique private DynamicGpuData.ChunkSectionInfo ferrum$cachedFullInfo;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$initMirror(CallbackInfo ci) {
        this.ferrum$directMesh = this.sectionMesh.get();
    }

    @WrapMethod(method = "setSectionMesh(Lnet/minecraft/client/renderer/chunk/SectionMesh;)Lnet/minecraft/client/renderer/chunk/SectionMesh;")
    private SectionMesh ferrum$mirrorSetSectionMesh(SectionMesh mesh, Operation<SectionMesh> original) {
        synchronized (this.sectionMesh) {
            SectionMesh prev = original.call(mesh);
            this.ferrum$directMesh = mesh;
            return prev;
        }
    }

    @WrapMethod(method = "reset()V")
    private void ferrum$mirrorReset(Operation<Void> original) {
        synchronized (this.sectionMesh) {
            original.call();
            this.ferrum$directMesh = this.sectionMesh.get();
        }
    }

    @Override
    public SectionMesh ferrum$directMesh() {
        return this.ferrum$directMesh;
    }

    @Override
    public DynamicGpuData.ChunkSectionInfo ferrum$getOrCreateFullInfo(int x, int y, int z) {
        DynamicGpuData.ChunkSectionInfo cached = this.ferrum$cachedFullInfo;
        if (cached != null && cached.x() == x && cached.y() == y && cached.z() == z) {
            return cached;
        }
        DynamicGpuData.ChunkSectionInfo created = new DynamicGpuData.ChunkSectionInfo(x, y, z, 1.0f);
        this.ferrum$cachedFullInfo = created;
        return created;
    }
}
