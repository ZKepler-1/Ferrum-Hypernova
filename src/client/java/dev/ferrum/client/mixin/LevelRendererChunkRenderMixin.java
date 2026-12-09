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
 * Low-overhead per-frame chunk draw-group extraction for Minecraft 26.3's RenderPearl pipeline:
 * - Reads {@link FerrumMeshSliceCache#currentGlobalEpoch()} once per frame under {@code dispatcher.lock()}.
 * - Unrolls the 3 standard chunk section layers against flattened inline fields on {@code CompiledSectionMesh}.
 * - Tracks per-layer local-register MRU {@code (GpuBuffer -> List<IndexedDraw>)} pairs to bypass
 *   virtual {@code hashCode()} and {@code Int2ObjectOpenHashMap.get(key)} in the 99.9% UberGpuBuffer case.
 * - Uses pre-shifted {@code baseVertex} and {@code firstIndex} cached on upload miss.
 * - Reuses pooled {@link ArrayList} draw buffers, {@code ChunkSectionInfo}, and {@code IndexedDraw} records.
 * - Defers {@code section.getRenderOrigin()} until at least one uploaded layer is emitted.
 *
 * Automatically skipped by {@code FerrumClientMixinPlugin} whenever Sodium is installed.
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
    private final FerrumDispatcherSliceAccess.ScratchSlice ferrum$scratchSlice = new FerrumDispatcherSliceAccess.ScratchSlice();

    @Unique private ChunkSectionLayer[] ferrum$layers;
    @Unique private List<LevelRenderer.ChunkDrawGroup>[] ferrum$layerLists;
    @Unique private int[] ferrum$vertexSizes;
    @Unique private int[] ferrum$vertexShifts;
    @Unique private boolean[] ferrum$translucent;
    @Unique private int ferrum$lastTranslucentKey;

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
    private List<DynamicGpuData.IndexedDraw> ferrum$lookupSimpleGroup(
            int li, GpuBuffer vb, boolean sortTranslucent, int sectionCount
    ) {
        int key = 5363 + vb.hashCode();
        LevelRenderer.ChunkDrawGroup group = null;
        if (this.ferrum$translucent[li] && sortTranslucent) {
            List<LevelRenderer.ChunkDrawGroup> tList = this.ferrum$layerLists[li];
            if (key == this.ferrum$lastTranslucentKey && !tList.isEmpty()) {
                group = tList.getLast();
            }
            this.ferrum$lastTranslucentKey = key;
        } else {
            group = this.ferrum$groupMap.get(key);
        }
        if (group == null) {
            int initCap = (li == 0) ? Math.max(64, sectionCount) : Math.max(32, sectionCount >>> 2);
            group = new LevelRenderer.ChunkDrawGroup(vb.slice(), null, null, ferrum$borrowDrawList(initCap));
            this.ferrum$groupMap.put(key, group);
            this.ferrum$layerLists[li].add(group);
        }
        return group.draws;
    }

    @Unique
    private List<DynamicGpuData.IndexedDraw> ferrum$lookupIndexedGroup(
            int li, GpuBuffer vb, GpuBuffer ib, IndexType indexType, boolean sortTranslucent, int sectionCount
    ) {
        int key = ((5363 + vb.hashCode()) * 31 + ib.hashCode()) * 31 + indexType.hashCode();
        LevelRenderer.ChunkDrawGroup group = null;
        if (this.ferrum$translucent[li] && sortTranslucent) {
            List<LevelRenderer.ChunkDrawGroup> tList = this.ferrum$layerLists[li];
            if (key == this.ferrum$lastTranslucentKey && !tList.isEmpty()) {
                group = tList.getLast();
            }
            this.ferrum$lastTranslucentKey = key;
        } else {
            group = this.ferrum$groupMap.get(key);
        }
        if (group == null) {
            int initCap = Math.max(32, sectionCount >>> 2);
            group = new LevelRenderer.ChunkDrawGroup(vb.slice(), ib.slice(), indexType, ferrum$borrowDrawList(initCap));
            this.ferrum$groupMap.put(key, group);
            this.ferrum$layerLists[li].add(group);
        }
        return group.draws;
    }

    @Unique
    private static int ferrum$appendSectionInfo(
            SectionRenderDispatcher.RenderSection section,
            long fadeInMs,
            long nowMs,
            ArrayList<DynamicGpuData.ChunkSectionInfo> fastInfos,
            List<DynamicGpuData.ChunkSectionInfo> sectionInfos
    ) {
        BlockPos origin = section.getRenderOrigin();
        int ox = origin.getX();
        int oy = origin.getY();
        int oz = origin.getZ();
        float visibility = fadeInMs > 0L ? section.getVisibility(nowMs, fadeInMs) : 1.0f;
        DynamicGpuData.ChunkSectionInfo info = (visibility == 1.0f)
                ? ((FerrumRenderSectionCache) section).ferrum$getOrCreateFullInfo(ox, oy, oz)
                : new DynamicGpuData.ChunkSectionInfo(ox, oy, oz, visibility);
        if (fastInfos != null) {
            int idx = fastInfos.size();
            fastInfos.add(info);
            return idx;
        }
        int idx = sectionInfos.size();
        sectionInfos.add(info);
        return idx;
    }

    /**
     * @author Ferrum Hypernova
     * @reason Flatten slice cache accesses and bypass per-section hashing with per-layer MRU groups (skipped when Sodium is loaded).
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

        ArrayList<DynamicGpuData.ChunkSectionInfo> fastInfos = null;
        if (sectionInfos instanceof ArrayList<?> al) {
            fastInfos = (ArrayList<DynamicGpuData.ChunkSectionInfo>) al;
            fastInfos.ensureCapacity(sectionCount);
        }

        ChunkSectionLayer[] layers = this.ferrum$layers;
        if (layers == null) {
            layers = ChunkSectionLayer.values();
            int lc = layers.length;
            this.ferrum$layerLists = new List[lc];
            this.ferrum$vertexSizes = new int[lc];
            this.ferrum$vertexShifts = new int[lc];
            this.ferrum$translucent = new boolean[lc];
            for (int i = 0; i < lc; i++) {
                int vs = layers[i].pipeline(false).getVertexFormatBinding(0).getVertexSize();
                this.ferrum$vertexSizes[i] = vs;
                this.ferrum$vertexShifts[i] = (vs > 0 && (vs & (vs - 1)) == 0) ? Integer.numberOfTrailingZeros(vs) : -1;
                this.ferrum$translucent[i] = layers[i].translucent();
            }
            this.ferrum$layers = layers;
        }

        int layerCount = layers.length;
        List<LevelRenderer.ChunkDrawGroup>[] layerLists = this.ferrum$layerLists;
        for (int i = 0; i < layerCount; i++) {
            layerLists[i] = drawGroups.get(layers[i]);
        }

        this.ferrum$groupMap.clear();
        this.ferrum$drawListPoolCursor = 0;
        this.ferrum$lastTranslucentKey = 0;
        FerrumDispatcherSliceAccess sliceAccess = (FerrumDispatcherSliceAccess) dispatcher;

        int maxIndices = 0;
        dispatcher.lock();
        try {
            int epoch = FerrumMeshSliceCache.currentGlobalEpoch();
            long fadeInMs = Util.toMillis(this.optionsRenderState.chunkSectionFadeInTime);
            long nowMs = fadeInMs > 0L ? Util.getMillis() : 0L;
            Object[] sectionsRaw = this.visibleSections.elements();

            if (layerCount == 3) {
                int vs0 = this.ferrum$vertexSizes[0], sh0 = this.ferrum$vertexShifts[0];
                int vs1 = this.ferrum$vertexSizes[1], sh1 = this.ferrum$vertexShifts[1];
                int vs2 = this.ferrum$vertexSizes[2], sh2 = this.ferrum$vertexShifts[2];
                boolean sort0 = this.ferrum$translucent[0] && sortTranslucent;
                boolean sort1 = this.ferrum$translucent[1] && sortTranslucent;
                boolean sort2 = this.ferrum$translucent[2] && sortTranslucent;

                GpuBuffer lastVb0 = null, lastVb1 = null, lastVb2 = null;
                List<DynamicGpuData.IndexedDraw> lastDraws0 = null, lastDraws1 = null, lastDraws2 = null;

                for (int s = 0; s < sectionCount; s++) {
                    SectionRenderDispatcher.RenderSection section = (SectionRenderDispatcher.RenderSection) sectionsRaw[s];
                    SectionMesh mesh = section.getSectionMesh();
                    if (!(mesh instanceof FerrumMeshSliceCache fm)) {
                        if (mesh.hasRenderableLayers()) {
                            maxIndices = ferrum$extractGenericSection(section, mesh, layers, layerCount, sliceAccess, sortTranslucent, fadeInMs, nowMs, fastInfos, sectionInfos, sectionCount, maxIndices);
                        }
                        continue;
                    }
                    int mask = fm.ferrum$layerMask();
                    if (mask == 0) {
                        continue;
                    }

                    int sectionIndex = -1;

                    // Layer 0 (SOLID)
                    if ((mask & 1) != 0) {
                        GpuBuffer vb = fm.ferrum$vb0(epoch);
                        if (vb == null) {
                            vb = sliceAccess.ferrum$fillVertexSlice(mesh, fm, 0, epoch, vs0, sh0);
                        }
                        if (vb != null) {
                            int ic = fm.ferrum$ic0();
                            int bv = fm.ferrum$bv0();
                            if ((mask & 8) == 0) {
                                if (sectionIndex == -1) {
                                    sectionIndex = ferrum$appendSectionInfo(section, fadeInMs, nowMs, fastInfos, sectionInfos);
                                }
                                if (ic > maxIndices) {
                                    maxIndices = ic;
                                }
                                List<DynamicGpuData.IndexedDraw> dst;
                                if (!sort0 && vb == lastVb0) {
                                    dst = lastDraws0;
                                } else {
                                    dst = ferrum$lookupSimpleGroup(0, vb, sortTranslucent, sectionCount);
                                    if (!sort0) {
                                        lastVb0 = vb;
                                        lastDraws0 = dst;
                                    }
                                }
                                dst.add(fm.ferrum$indexedDraw0(ic, bv, sectionIndex));
                            } else {
                                FerrumMeshSliceCache.CustomIndexSlice idx = fm.ferrum$customIndexSlice(0);
                                if (idx != null && (idx.epoch == epoch || sliceAccess.ferrum$fillIndexSlice(mesh, 0, epoch, idx))) {
                                    if (sectionIndex == -1) {
                                        sectionIndex = ferrum$appendSectionInfo(section, fadeInMs, nowMs, fastInfos, sectionInfos);
                                    }
                                    ferrum$lookupIndexedGroup(0, vb, idx.buffer, idx.indexType, sortTranslucent, sectionCount)
                                            .add(fm.ferrum$indexedDrawCustom(0, ic, idx.firstIndex, bv, sectionIndex));
                                }
                            }
                        }
                    }

                    // Layer 1 (CUTOUT)
                    if ((mask & 2) != 0) {
                        GpuBuffer vb = fm.ferrum$vb1(epoch);
                        if (vb == null) {
                            vb = sliceAccess.ferrum$fillVertexSlice(mesh, fm, 1, epoch, vs1, sh1);
                        }
                        if (vb != null) {
                            int ic = fm.ferrum$ic1();
                            int bv = fm.ferrum$bv1();
                            if ((mask & 16) == 0) {
                                if (sectionIndex == -1) {
                                    sectionIndex = ferrum$appendSectionInfo(section, fadeInMs, nowMs, fastInfos, sectionInfos);
                                }
                                if (ic > maxIndices) {
                                    maxIndices = ic;
                                }
                                List<DynamicGpuData.IndexedDraw> dst;
                                if (!sort1 && vb == lastVb1) {
                                    dst = lastDraws1;
                                } else {
                                    dst = ferrum$lookupSimpleGroup(1, vb, sortTranslucent, sectionCount);
                                    if (!sort1) {
                                        lastVb1 = vb;
                                        lastDraws1 = dst;
                                    }
                                }
                                dst.add(fm.ferrum$indexedDraw1(ic, bv, sectionIndex));
                            } else {
                                FerrumMeshSliceCache.CustomIndexSlice idx = fm.ferrum$customIndexSlice(1);
                                if (idx != null && (idx.epoch == epoch || sliceAccess.ferrum$fillIndexSlice(mesh, 1, epoch, idx))) {
                                    if (sectionIndex == -1) {
                                        sectionIndex = ferrum$appendSectionInfo(section, fadeInMs, nowMs, fastInfos, sectionInfos);
                                    }
                                    ferrum$lookupIndexedGroup(1, vb, idx.buffer, idx.indexType, sortTranslucent, sectionCount)
                                            .add(fm.ferrum$indexedDrawCustom(1, ic, idx.firstIndex, bv, sectionIndex));
                                }
                            }
                        }
                    }

                    // Layer 2 (TRANSLUCENT)
                    if ((mask & 4) != 0) {
                        GpuBuffer vb = fm.ferrum$vb2(epoch);
                        if (vb == null) {
                            vb = sliceAccess.ferrum$fillVertexSlice(mesh, fm, 2, epoch, vs2, sh2);
                        }
                        if (vb != null) {
                            int ic = fm.ferrum$ic2();
                            int bv = fm.ferrum$bv2();
                            if ((mask & 32) == 0) {
                                if (sectionIndex == -1) {
                                    sectionIndex = ferrum$appendSectionInfo(section, fadeInMs, nowMs, fastInfos, sectionInfos);
                                }
                                if (ic > maxIndices) {
                                    maxIndices = ic;
                                }
                                List<DynamicGpuData.IndexedDraw> dst;
                                if (!sort2 && vb == lastVb2) {
                                    dst = lastDraws2;
                                } else {
                                    dst = ferrum$lookupSimpleGroup(2, vb, sortTranslucent, sectionCount);
                                    if (!sort2) {
                                        lastVb2 = vb;
                                        lastDraws2 = dst;
                                    }
                                }
                                dst.add(fm.ferrum$indexedDraw2(ic, 0, bv, sectionIndex));
                            } else {
                                FerrumMeshSliceCache.CustomIndexSlice idx = fm.ferrum$customIndexSlice(2);
                                if (idx != null && (idx.epoch == epoch || sliceAccess.ferrum$fillIndexSlice(mesh, 2, epoch, idx))) {
                                    if (sectionIndex == -1) {
                                        sectionIndex = ferrum$appendSectionInfo(section, fadeInMs, nowMs, fastInfos, sectionInfos);
                                    }
                                    ferrum$lookupIndexedGroup(2, vb, idx.buffer, idx.indexType, sortTranslucent, sectionCount)
                                            .add(fm.ferrum$indexedDraw2(ic, idx.firstIndex, bv, sectionIndex));
                                }
                            }
                        }
                    }
                }
            } else {
                for (int s = 0; s < sectionCount; s++) {
                    SectionRenderDispatcher.RenderSection section = (SectionRenderDispatcher.RenderSection) sectionsRaw[s];
                    SectionMesh mesh = section.getSectionMesh();
                    if (mesh.hasRenderableLayers()) {
                        maxIndices = ferrum$extractGenericSection(section, mesh, layers, layerCount, sliceAccess, sortTranslucent, fadeInMs, nowMs, fastInfos, sectionInfos, sectionCount, maxIndices);
                    }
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

    @Unique
    private int ferrum$extractGenericSection(
            SectionRenderDispatcher.RenderSection section,
            SectionMesh mesh,
            ChunkSectionLayer[] layers,
            int layerCount,
            FerrumDispatcherSliceAccess sliceAccess,
            boolean sortTranslucent,
            long fadeInMs,
            long nowMs,
            ArrayList<DynamicGpuData.ChunkSectionInfo> fastInfos,
            List<DynamicGpuData.ChunkSectionInfo> sectionInfos,
            int sectionCount,
            int maxIndices
    ) {
        FerrumDispatcherSliceAccess.ScratchSlice scratch = this.ferrum$scratchSlice;
        int sectionIndex = -1;
        for (int li = 0; li < layerCount; li++) {
            SectionMesh.SectionDraw draw = mesh.getSectionDraw(layers[li]);
            if (draw == null) {
                continue;
            }
            boolean hasCustomIndex = draw.hasCustomIndexBuffer();
            if (!sliceAccess.ferrum$resolveSlice(mesh, li, hasCustomIndex, scratch)) {
                continue;
            }
            if (sectionIndex == -1) {
                sectionIndex = ferrum$appendSectionInfo(section, fadeInMs, nowMs, fastInfos, sectionInfos);
            }
            int vShift = this.ferrum$vertexShifts[li];
            int bv = vShift >= 0 ? (int) (scratch.vertexOffset >>> vShift) : (int) (scratch.vertexOffset / this.ferrum$vertexSizes[li]);
            int ic = draw.indexCount();
            if (!hasCustomIndex) {
                if (ic > maxIndices) {
                    maxIndices = ic;
                }
                ferrum$lookupSimpleGroup(li, scratch.vertexBuffer, sortTranslucent, sectionCount)
                        .add(new DynamicGpuData.IndexedDraw(ic, 1, 0, bv, sectionIndex));
            } else {
                IndexType indexType = draw.indexType();
                int stride = indexType.bytes;
                int fi = (stride == 2) ? (int) (scratch.indexOffset >>> 1)
                        : (stride == 4) ? (int) (scratch.indexOffset >>> 2)
                        : (int) (scratch.indexOffset / stride);
                ferrum$lookupIndexedGroup(li, scratch.vertexBuffer, scratch.indexBuffer, indexType, sortTranslucent, sectionCount)
                        .add(new DynamicGpuData.IndexedDraw(ic, 1, fi, bv, sectionIndex));
            }
        }
        return maxIndices;
    }
}
