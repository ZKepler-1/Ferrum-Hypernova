package dev.ferrum.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import dev.ferrum.client.render.FerrumMeshSliceCache;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.TranslucencyPointOfView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Stores flattened inline per-layer draw counts, pre-shifted vertex slices, and cached
 * {@link DynamicGpuData.IndexedDraw} records directly on {@link CompiledSectionMesh}, avoiding
 * 8 separate 3-element heap arrays and dependent cache misses during frame draw extraction.
 */
@Mixin(CompiledSectionMesh.class)
public abstract class CompiledSectionMeshChunkRenderMixin implements FerrumMeshSliceCache {
    @Unique
    private static ChunkSectionLayer[] ferrum$layers;

    @Shadow
    @Final
    private Map<ChunkSectionLayer, SectionMesh.SectionDraw> draws;

    @Unique private int ferrum$layerMask;

    @Unique private int ferrum$ic0;
    @Unique private GpuBuffer ferrum$vb0;
    @Unique private int ferrum$bv0;
    @Unique private int ferrum$ve0;
    @Unique private DynamicGpuData.IndexedDraw ferrum$id0;

    @Unique private int ferrum$ic1;
    @Unique private GpuBuffer ferrum$vb1;
    @Unique private int ferrum$bv1;
    @Unique private int ferrum$ve1;
    @Unique private DynamicGpuData.IndexedDraw ferrum$id1;

    @Unique private int ferrum$ic2;
    @Unique private GpuBuffer ferrum$vb2;
    @Unique private int ferrum$bv2;
    @Unique private int ferrum$ve2;
    @Unique private DynamicGpuData.IndexedDraw ferrum$id2;

    /** Allocated lazily only when at least one layer carries a custom index buffer (e.g., sorted translucency). */
    @Unique private CustomIndexSlice[] ferrum$customIdx;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ferrum$populateDrawFields(TranslucencyPointOfView pov, SectionCompiler.Results results, long startNs, CallbackInfo ci) {
        if (this.draws.isEmpty()) {
            this.ferrum$layerMask = 0;
            return;
        }
        ChunkSectionLayer[] layers = ferrum$layers;
        if (layers == null) {
            layers = ChunkSectionLayer.values();
            ferrum$layers = layers;
        }
        int n = Math.min(layers.length, 3);
        int mask = 0;
        CustomIndexSlice[] custom = null;
        for (int i = 0; i < n; i++) {
            SectionMesh.SectionDraw draw = this.draws.get(layers[i]);
            if (draw == null) {
                continue;
            }
            mask |= (1 << i);
            int ic = draw.indexCount();
            if (i == 0) {
                this.ferrum$ic0 = ic;
            } else if (i == 1) {
                this.ferrum$ic1 = ic;
            } else {
                this.ferrum$ic2 = ic;
            }
            if (draw.hasCustomIndexBuffer()) {
                mask |= (1 << (i + 3));
                if (custom == null) {
                    custom = new CustomIndexSlice[3];
                }
                custom[i] = new CustomIndexSlice(draw.indexType());
            }
        }
        this.ferrum$customIdx = custom;
        this.ferrum$layerMask = mask;
    }

    @Inject(method = "close()V", at = @At("HEAD"))
    private void ferrum$clearOnClose(CallbackInfo ci) {
        this.ferrum$layerMask = 0;
        this.ferrum$customIdx = null;
        ferrum$invalidateSlices();
    }

    /**
     * @author Ferrum Hypernova
     * @reason Single integer field test avoids chasing {@code EnumMap} when skipping empty meshes.
     */
    @Overwrite
    public boolean hasRenderableLayers() {
        ChunkSectionLayer[] layers = ferrum$layers;
        if (layers != null && layers.length <= 3) {
            return this.ferrum$layerMask != 0;
        }
        return !this.draws.isEmpty();
    }

    @Override public int ferrum$layerMask() { return this.ferrum$layerMask; }

    @Override public int ferrum$ic0() { return this.ferrum$ic0; }
    @Override public int ferrum$ic1() { return this.ferrum$ic1; }
    @Override public int ferrum$ic2() { return this.ferrum$ic2; }

    @Override public GpuBuffer ferrum$vb0(int expectedEpoch) { return this.ferrum$ve0 == expectedEpoch ? this.ferrum$vb0 : null; }
    @Override public GpuBuffer ferrum$vb1(int expectedEpoch) { return this.ferrum$ve1 == expectedEpoch ? this.ferrum$vb1 : null; }
    @Override public GpuBuffer ferrum$vb2(int expectedEpoch) { return this.ferrum$ve2 == expectedEpoch ? this.ferrum$vb2 : null; }

    @Override public int ferrum$bv0() { return this.ferrum$bv0; }
    @Override public int ferrum$bv1() { return this.ferrum$bv1; }
    @Override public int ferrum$bv2() { return this.ferrum$bv2; }

    @Override
    public void ferrum$cacheVertexSlice(int layerOrdinal, int epoch, GpuBuffer buffer, int baseVertex) {
        if (layerOrdinal == 0) {
            this.ferrum$vb0 = buffer;
            this.ferrum$bv0 = baseVertex;
            this.ferrum$ve0 = epoch;
        } else if (layerOrdinal == 1) {
            this.ferrum$vb1 = buffer;
            this.ferrum$bv1 = baseVertex;
            this.ferrum$ve1 = epoch;
        } else {
            this.ferrum$vb2 = buffer;
            this.ferrum$bv2 = baseVertex;
            this.ferrum$ve2 = epoch;
        }
    }

    @Override
    public CustomIndexSlice ferrum$customIndexSlice(int layerOrdinal) {
        CustomIndexSlice[] arr = this.ferrum$customIdx;
        return arr != null ? arr[layerOrdinal] : null;
    }

    @Override
    public DynamicGpuData.IndexedDraw ferrum$indexedDraw0(int indexCount, int baseVertex, int baseInstance) {
        DynamicGpuData.IndexedDraw prev = this.ferrum$id0;
        if (prev != null && prev.baseInstance() == baseInstance && prev.baseVertex() == baseVertex
                && prev.firstIndex() == 0 && prev.indexCount() == indexCount) {
            return prev;
        }
        DynamicGpuData.IndexedDraw created = new DynamicGpuData.IndexedDraw(indexCount, 1, 0, baseVertex, baseInstance);
        this.ferrum$id0 = created;
        return created;
    }

    @Override
    public DynamicGpuData.IndexedDraw ferrum$indexedDraw1(int indexCount, int baseVertex, int baseInstance) {
        DynamicGpuData.IndexedDraw prev = this.ferrum$id1;
        if (prev != null && prev.baseInstance() == baseInstance && prev.baseVertex() == baseVertex
                && prev.firstIndex() == 0 && prev.indexCount() == indexCount) {
            return prev;
        }
        DynamicGpuData.IndexedDraw created = new DynamicGpuData.IndexedDraw(indexCount, 1, 0, baseVertex, baseInstance);
        this.ferrum$id1 = created;
        return created;
    }

    @Override
    public DynamicGpuData.IndexedDraw ferrum$indexedDraw2(int indexCount, int firstIndex, int baseVertex, int baseInstance) {
        DynamicGpuData.IndexedDraw prev = this.ferrum$id2;
        if (prev != null && prev.baseInstance() == baseInstance && prev.baseVertex() == baseVertex
                && prev.firstIndex() == firstIndex && prev.indexCount() == indexCount) {
            return prev;
        }
        DynamicGpuData.IndexedDraw created = new DynamicGpuData.IndexedDraw(indexCount, 1, firstIndex, baseVertex, baseInstance);
        this.ferrum$id2 = created;
        return created;
    }

    @Override
    public DynamicGpuData.IndexedDraw ferrum$indexedDrawCustom(int layerOrdinal, int indexCount, int firstIndex, int baseVertex, int baseInstance) {
        DynamicGpuData.IndexedDraw prev = (layerOrdinal == 0) ? this.ferrum$id0 : (layerOrdinal == 1) ? this.ferrum$id1 : this.ferrum$id2;
        if (prev != null && prev.baseInstance() == baseInstance && prev.baseVertex() == baseVertex
                && prev.firstIndex() == firstIndex && prev.indexCount() == indexCount) {
            return prev;
        }
        DynamicGpuData.IndexedDraw created = new DynamicGpuData.IndexedDraw(indexCount, 1, firstIndex, baseVertex, baseInstance);
        if (layerOrdinal == 0) {
            this.ferrum$id0 = created;
        } else if (layerOrdinal == 1) {
            this.ferrum$id1 = created;
        } else {
            this.ferrum$id2 = created;
        }
        return created;
    }

    @Override
    public void ferrum$invalidateSlices() {
        this.ferrum$vb0 = null;
        this.ferrum$ve0 = 0;
        this.ferrum$id0 = null;
        this.ferrum$vb1 = null;
        this.ferrum$ve1 = 0;
        this.ferrum$id1 = null;
        this.ferrum$vb2 = null;
        this.ferrum$ve2 = 0;
        this.ferrum$id2 = null;
        CustomIndexSlice[] arr = this.ferrum$customIdx;
        if (arr != null) {
            for (int i = 0; i < arr.length; i++) {
                CustomIndexSlice slot = arr[i];
                if (slot != null) {
                    slot.buffer = null;
                    slot.epoch = 0;
                }
            }
        }
    }
}
