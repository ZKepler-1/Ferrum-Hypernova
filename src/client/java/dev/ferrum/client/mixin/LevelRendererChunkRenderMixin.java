package dev.ferrum.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.IndexType;
import dev.ferrum.client.render.FerrumDispatcherSliceAccess;
import dev.ferrum.client.render.FerrumMeshSliceCache;
import dev.ferrum.client.render.FerrumRenderSectionCache;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Streamlined per-frame chunk draw-group extraction for Minecraft 26.3's RenderPearl pipeline:
 * - Reuses Int2ObjectOpenHashMap and scratch slice carrier across frames.
 * - Eliminates per-section ChunkSectionLayer.values() array allocations.
 * - Skips empty meshes and null layer draws BEFORE querying UberGpuBuffer.
 * - Direct-indexes CompiledSectionMesh draws and cached GPU slices (zero HashMap lookups in steady state).
 * - Skips custom index-buffer lookup entirely when !draw.hasCustomIndexBuffer().
 * - Reuses immutable ChunkSectionInfo records once fade-in visibility reaches 1.0f.
 * - Pre-sizes ArrayLists to prevent repeated Arrays.copyOf growth passes every frame.
 * - Hoists vertexSize per layer and uses bit-shifts for power-of-two sizes/index strides.
 *
 * Automatically skipped by FerrumClientMixinPlugin whenever Sodium is installed.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererChunkRenderMixin {
    @Shadow
    @Final
    private OptionsRenderState optionsRenderState;

    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;

    @Shadow
    private SectionRenderDispatcher sectionRenderDispatcher;

    @Unique
    private final Int2ObjectOpenHashMap<LevelRenderer.ChunkDrawGroup> ferrum$groupMap = new Int2ObjectOpenHashMap<>(32);

    @Unique
    private final ArrayList<ArrayList<DynamicGpuData.IndexedDraw>> ferrum$drawListPool = new ArrayList<>(16);

    @Unique
    private int ferrum$drawListPoolCursor = 0;

    @Unique
    private int ferrum$prevDrawListsUsed = 0;

    @Unique
    private ArrayList<DynamicGpuData.IndexedDraw> ferrum$borrowDrawList(int initCap) {
        int idx = this.ferrum$drawListPoolCursor++;
        if (idx < this.ferrum$drawListPool.size()) {
            ArrayList<DynamicGpuData.IndexedDraw> list = this.ferrum$drawListPool.get(idx);
            list.clear();
            return list;
        }
        ArrayList<DynamicGpuData.IndexedDraw> created = new ArrayList<>(initCap);
        if (this.ferrum$drawListPool.size() < 64) {
            this.ferrum$drawListPool.add(created);
        }
        return created;
    }

    @Unique
    private final FerrumDispatcherSliceAccess.ScratchSlice ferrum$scratchSlice = new FerrumDispatcherSliceAccess.ScratchSlice();

    @Unique
    private ChunkSectionLayer[] ferrum$layers;

    @Unique
    private List<LevelRenderer.ChunkDrawGroup>[] ferrum$layerLists;

    @Unique
    private int[] ferrum$vertexSizes;

    @Unique
    private int[] ferrum$vertexShifts;

    /**
     * @author Ferrum Hypernova
     * @reason Eliminate per-frame allocations and redundant HashMap/buffer lookups during chunk draw extraction (gated off when Sodium is present).
     */
    @Overwrite
    @SuppressWarnings("unchecked")
    private int extractSectionDrawGroups(
            boolean sortTranslucent,
            List<DynamicGpuData.ChunkSectionInfo> sectionInfos,
            Map<ChunkSectionLayer, List<LevelRenderer.ChunkDrawGroup>> drawGroups
    ) {
        SectionRenderDispatcher dispatcher = this.sectionRenderDispatcher;
        if (dispatcher == null) {
            return 0;
        }
        int sectionCount = this.visibleSections.size();
        if (sectionCount == 0) {
            return 0;
        }

        if (sectionInfos instanceof ArrayList<?> al) {
            al.ensureCapacity(sectionCount);
        }

        ChunkSectionLayer[] layers = this.ferrum$layers;
        if (layers == null) {
            layers = ChunkSectionLayer.values();
            int lc = layers.length;
            this.ferrum$layerLists = new List[lc];
            this.ferrum$vertexSizes = new int[lc];
            this.ferrum$vertexShifts = new int[lc];
            for (int i = 0; i < lc; i++) {
                int vs = layers[i].pipeline(false).getVertexFormatBinding(0).getVertexSize();
                this.ferrum$vertexSizes[i] = vs;
                this.ferrum$vertexShifts[i] = (vs > 0 && (vs & (vs - 1)) == 0) ? Integer.numberOfTrailingZeros(vs) : -1;
            }
            this.ferrum$layers = layers;
        }

        int layerCount = layers.length;
        List<LevelRenderer.ChunkDrawGroup>[] layerLists = this.ferrum$layerLists;
        for (int i = 0; i < layerCount; i++) {
            layerLists[i] = drawGroups.get(layers[i]);
        }

        Int2ObjectOpenHashMap<LevelRenderer.ChunkDrawGroup> groupMap = this.ferrum$groupMap;
        groupMap.clear();
        // Clear any leftover lists from the previous frame beyond this frame's count at end of method
        this.ferrum$drawListPoolCursor = 0;
        FerrumDispatcherSliceAccess sliceAccess = (FerrumDispatcherSliceAccess) dispatcher;
        FerrumDispatcherSliceAccess.ScratchSlice scratch = this.ferrum$scratchSlice;

        int maxIndices = 0;
        dispatcher.lock();
        try {
            long fadeInMs = Util.toMillis(this.optionsRenderState.chunkSectionFadeInTime);
            long nowMs = fadeInMs > 0L ? Util.getMillis() : 0L;
            int lastTranslucentKey = 0;
            Object[] sectionsRaw = this.visibleSections.elements();

            for (int s = 0; s < sectionCount; s++) {
                SectionRenderDispatcher.RenderSection section = (SectionRenderDispatcher.RenderSection) sectionsRaw[s];
                SectionMesh mesh = section.getSectionMesh();
                if (!mesh.hasRenderableLayers()) {
                    continue;
                }

                FerrumMeshSliceCache fastMesh = (mesh instanceof FerrumMeshSliceCache fm && layerCount <= 3) ? fm : null;
                BlockPos origin = section.getRenderOrigin();
                int sectionIndex = -1;

                for (int li = 0; li < layerCount; li++) {
                    SectionMesh.SectionDraw draw = fastMesh != null
                            ? fastMesh.ferrum$getDrawFast(li)
                            : mesh.getSectionDraw(layers[li]);
                    if (draw == null) {
                        continue;
                    }

                    boolean hasCustomIndex = draw.hasCustomIndexBuffer();
                    if (!sliceAccess.ferrum$resolveSlice(mesh, li, hasCustomIndex, scratch)) {
                        continue;
                    }

                    if (sectionIndex == -1) {
                        sectionIndex = sectionInfos.size();
                        int ox = origin.getX();
                        int oy = origin.getY();
                        int oz = origin.getZ();
                        float visibility = fadeInMs > 0L ? section.getVisibility(nowMs, fadeInMs) : 1.0f;
                        if (visibility == 1.0f) {
                            sectionInfos.add(((FerrumRenderSectionCache) section).ferrum$getOrCreateFullInfo(ox, oy, oz));
                        } else {
                            sectionInfos.add(new DynamicGpuData.ChunkSectionInfo(ox, oy, oz, visibility));
                        }
                    }

                    GpuBuffer vb = scratch.vertexBuffer;
                    int key = 173 * 31 + vb.hashCode();
                    int firstIndex = 0;
                    GpuBuffer ib;
                    IndexType indexType;
                    int indexCount = draw.indexCount();

                    if (!hasCustomIndex) {
                        if (indexCount > maxIndices) {
                            maxIndices = indexCount;
                        }
                        ib = null;
                        indexType = null;
                    } else {
                        ib = scratch.indexBuffer;
                        indexType = draw.indexType();
                        key = (key * 31 + ib.hashCode()) * 31 + indexType.hashCode();
                        int stride = indexType.bytes;
                        firstIndex = (stride == 2) ? (int) (scratch.indexOffset >>> 1)
                                : (stride == 4) ? (int) (scratch.indexOffset >>> 2)
                                : (int) (scratch.indexOffset / stride);
                    }

                    int vShift = this.ferrum$vertexShifts[li];
                    int baseVertex = vShift >= 0
                            ? (int) (scratch.vertexOffset >>> vShift)
                            : (int) (scratch.vertexOffset / this.ferrum$vertexSizes[li]);

                    LevelRenderer.ChunkDrawGroup group = null;
                    ChunkSectionLayer layer = layers[li];
                    if (layer.translucent() && sortTranslucent) {
                        List<LevelRenderer.ChunkDrawGroup> tList = layerLists[li];
                        if (key == lastTranslucentKey && !tList.isEmpty()) {
                            group = tList.getLast();
                        }
                        lastTranslucentKey = key;
                    } else {
                        group = groupMap.get(key);
                    }

                    if (group == null) {
                        int initCap = (li == 0) ? Math.max(64, sectionCount) : Math.max(32, sectionCount >>> 2);
                        group = new LevelRenderer.ChunkDrawGroup(
                                vb.slice(),
                                ib != null ? ib.slice() : null,
                                indexType,
                                ferrum$borrowDrawList(initCap)
                        );
                        groupMap.put(key, group);
                        layerLists[li].add(group);
                    }

                    DynamicGpuData.IndexedDraw drawCmd = fastMesh != null
                            ? fastMesh.ferrum$getOrCreateIndexedDraw(li, indexCount, firstIndex, baseVertex, sectionIndex)
                            : new DynamicGpuData.IndexedDraw(indexCount, 1, firstIndex, baseVertex, sectionIndex);
                    group.draws.add(drawCmd);
                }
            }
        } finally {
            dispatcher.unlock();
            int used = Math.min(this.ferrum$drawListPoolCursor, this.ferrum$drawListPool.size());
            for (int i = used; i < this.ferrum$prevDrawListsUsed && i < this.ferrum$drawListPool.size(); i++) {
                this.ferrum$drawListPool.get(i).clear();
            }
            this.ferrum$prevDrawListsUsed = used;
        }
        return maxIndices;
    }
}
