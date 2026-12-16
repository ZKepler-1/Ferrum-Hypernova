package dev.ferrum.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.ferrum.client.render.FerrumDispatcherSliceAccess;
import dev.ferrum.client.render.FerrumDynamicGpuDataAccess;
import dev.ferrum.client.render.FerrumMeshSliceCache;
import dev.ferrum.client.render.FerrumRenderSectionCache;
import dev.ferrum.client.render.PrimitiveDrawGroup;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Direct primitive indirect chunk render preparation for Minecraft 26.3's RenderPearl pipeline:
 * <ul>
 *   <li>Packs visible section descriptors {@code [x, y, z, visBits]} into a single pre-sized reusable
 *       {@code int[]} with zero per-section {@code ChunkSectionInfo} lookups or {@code Std140Builder} allocations.</li>
 *   <li>Packs {@code DrawElementsIndirectCommand} records {@code [indexCount, 1, firstIndex, baseVertex, baseInstance]}
 *       directly into reusable per-layer {@link PrimitiveDrawGroup} {@code int[]} buffers and bulk-copies them
 *       into the mapped GPU command buffer via {@code MemorySegment.copy} (zero {@code IndexedDraw} records,
 *       zero G1GC write barriers on {@code CompiledSectionMesh}).</li>
 *   <li>Replaces the legacy 32-bit hash-keyed {@code ferrum$groupMap} with strict per-layer reference-identity
 *       matching {@code (vb == g.vb && ib == g.ib && indexType == g.indexType)} in both the indirect and
 *       fallback {@code extractSectionDrawGroups} paths, completely eliminating hash-collision and cross-layer
 *       draw-group aliasing hazards.</li>
 * </ul>
 * Automatically skipped by {@code FerrumClientMixinPlugin} whenever Sodium is installed.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererChunkRenderMixin {
    @Unique private static final int VISIBILITY_ONE_BITS = Float.floatToRawIntBits(1.0f);
    @Unique private static final int MAX_RETAINED_SECTION_INTS = 262_144; // 65,536 sections (1 MiB)

    @Shadow @Final private TextureManager textureManager;
    @Shadow @Final private OptionsRenderState optionsRenderState;
    @Shadow @Final private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;
    @Shadow private SectionRenderDispatcher sectionRenderDispatcher;

    // Reusable primitive staging buffers for prepareChunkRendersIndirect
    @Unique private final ArrayList<PrimitiveDrawGroup> ferrum$primGroupPool = new ArrayList<>(16);
    @Unique private int ferrum$primGroupPoolCursor = 0;
    @Unique private PrimitiveDrawGroup[][] ferrum$layerGroups;
    @Unique private int[] ferrum$layerGroupCounts;
    @Unique private PrimitiveDrawGroup[] ferrum$uploadGroups = new PrimitiveDrawGroup[16];
    @Unique private int[] ferrum$sectionData = new int[4096 * 4];

    // Fallback draw-list pool (only used if a driver invokes non-indirect prepareChunkRenders)
    @Unique private final ArrayList<ArrayList<DynamicGpuData.IndexedDraw>> ferrum$drawListPool = new ArrayList<>(16);
    @Unique private int ferrum$drawListPoolCursor = 0;
    @Unique private int ferrum$prevDrawListsUsed = 0;
    @Unique private final FerrumDispatcherSliceAccess.ScratchSlice ferrum$scratchSlice = new FerrumDispatcherSliceAccess.ScratchSlice();

    // Lazily cached ChunkSectionLayer metadata (never touched during <clinit> per ADR-007)
    @Unique private ChunkSectionLayer[] ferrum$layers;
    @Unique private List<LevelRenderer.ChunkDrawGroup>[] ferrum$layerLists;
    @Unique private int[] ferrum$vertexSizes;
    @Unique private int[] ferrum$vertexShifts;
    @Unique private boolean[] ferrum$translucent;

    @Unique
    @SuppressWarnings("unchecked")
    private ChunkSectionLayer[] ferrum$ensureLayers() {
        ChunkSectionLayer[] layers = this.ferrum$layers;
        if (layers == null) {
            layers = ChunkSectionLayer.values();
            int lc = layers.length;
            this.ferrum$layerLists = new List[lc];
            this.ferrum$layerGroups = new PrimitiveDrawGroup[lc][];
            this.ferrum$layerGroupCounts = new int[lc];
            this.ferrum$vertexSizes = new int[lc];
            this.ferrum$vertexShifts = new int[lc];
            this.ferrum$translucent = new boolean[lc];
            for (int i = 0; i < lc; i++) {
                this.ferrum$layerGroups[i] = new PrimitiveDrawGroup[4];
                int vs = layers[i].pipeline(false).getVertexFormatBinding(0).getVertexSize();
                this.ferrum$vertexSizes[i] = vs;
                this.ferrum$vertexShifts[i] = (vs > 0 && (vs & (vs - 1)) == 0) ? Integer.numberOfTrailingZeros(vs) : -1;
                this.ferrum$translucent[i] = layers[i].translucent();
            }
            this.ferrum$layers = layers;
        }
        return layers;
    }

    @Unique
    private PrimitiveDrawGroup ferrum$borrowPrimGroup(int li, GpuBuffer vb, GpuBuffer ib, IndexType indexType, int sectionCount) {
        int idx = this.ferrum$primGroupPoolCursor++;
        PrimitiveDrawGroup g;
        if (idx < this.ferrum$primGroupPool.size()) {
            g = this.ferrum$primGroupPool.get(idx);
        } else {
            int initDraws = (li == 0 && ib == null) ? Math.max(64, sectionCount) : Math.max(32, sectionCount >>> 2);
            g = new PrimitiveDrawGroup(initDraws);
            if (this.ferrum$primGroupPool.size() < 64) {
                this.ferrum$primGroupPool.add(g);
            }
        }
        g.init(vb, ib, indexType);
        return g;
    }

    @Unique
    private PrimitiveDrawGroup ferrum$acquirePrimGroup(
            int li, GpuBuffer vb, GpuBuffer ib, IndexType indexType, boolean sortLayer, int sectionCount
    ) {
        PrimitiveDrawGroup[] arr = this.ferrum$layerGroups[li];
        int count = this.ferrum$layerGroupCounts[li];
        if (sortLayer) {
            if (count > 0) {
                PrimitiveDrawGroup tail = arr[count - 1];
                if (tail.matches(vb, ib, indexType)) {
                    return tail;
                }
            }
        } else {
            for (int i = 0; i < count; i++) {
                PrimitiveDrawGroup existing = arr[i];
                if (existing.matches(vb, ib, indexType)) {
                    return existing;
                }
            }
        }
        PrimitiveDrawGroup created = ferrum$borrowPrimGroup(li, vb, ib, indexType, sectionCount);
        if (count == arr.length) {
            arr = Arrays.copyOf(arr, arr.length << 1);
            this.ferrum$layerGroups[li] = arr;
        }
        arr[count] = created;
        this.ferrum$layerGroupCounts[li] = count + 1;
        return created;
    }

    @Unique
    private static int ferrum$writeSectionInts(
            int[] secData, int emittedSections, SectionRenderDispatcher.RenderSection section, long fadeInMs, long nowMs
    ) {
        BlockPos origin = section.getRenderOrigin();
        int off = emittedSections << 2;
        secData[off] = origin.getX();
        secData[off + 1] = origin.getY();
        secData[off + 2] = origin.getZ();
        secData[off + 3] = fadeInMs > 0L
                ? Float.floatToRawIntBits(section.getVisibility(nowMs, fadeInMs))
                : VISIBILITY_ONE_BITS;
        return emittedSections;
    }

    @SuppressWarnings("deprecation") // TextureAtlas.LOCATION_BLOCKS is the authoritative vanilla terrain atlas lookup
    @Inject(method = "prepareChunkRendersIndirect(Lorg/joml/Matrix4fc;Z)Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;", at = @At("HEAD"), cancellable = true)
    private void ferrum$prepareChunkRendersIndirectFast(
            Matrix4fc modelView, boolean sortTranslucent, CallbackInfoReturnable<ChunkSectionsToRender> cir
    ) {
        SectionRenderDispatcher dispatcher = this.sectionRenderDispatcher;
        if (dispatcher == null) {
            return;
        }
        DynamicGpuData dynamicUniforms = RenderSystem.getDynamicUniforms();
        if (!(dynamicUniforms instanceof FerrumDynamicGpuDataAccess fastGpu) || !fastGpu.ferrum$supportsPrimitiveIndirect()) {
            return;
        }
        ChunkSectionLayer[] layers = ferrum$ensureLayers();
        if (layers.length != 3) {
            return;
        }

        GpuTextureView atlasView = this.textureManager.getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
        int atlasW = atlasView.getWidth(0);
        int atlasH = atlasView.getHeight(0);

        int sectionCount = this.visibleSections.size();
        int requiredSecInts = sectionCount << 2;
        int[] secData = this.ferrum$sectionData;
        if (secData.length < requiredSecInts) {
            int newCap = Math.max(requiredSecInts, secData.length << 1);
            secData = new int[newCap];
            this.ferrum$sectionData = secData;
        }

        this.ferrum$primGroupPoolCursor = 0;
        this.ferrum$layerGroupCounts[0] = 0;
        this.ferrum$layerGroupCounts[1] = 0;
        this.ferrum$layerGroupCounts[2] = 0;

        int emittedSections = 0;
        int maxIndices = 0;
        int totalGroups = 0;
        try {
            if (sectionCount > 0) {
                FerrumDispatcherSliceAccess sliceAccess = (FerrumDispatcherSliceAccess) dispatcher;
                int vs0 = this.ferrum$vertexSizes[0], sh0 = this.ferrum$vertexShifts[0];
                int vs1 = this.ferrum$vertexSizes[1], sh1 = this.ferrum$vertexShifts[1];
                int vs2 = this.ferrum$vertexSizes[2], sh2 = this.ferrum$vertexShifts[2];
                boolean sort0 = this.ferrum$translucent[0] && sortTranslucent;
                boolean sort1 = this.ferrum$translucent[1] && sortTranslucent;
                boolean sort2 = this.ferrum$translucent[2] && sortTranslucent;

                GpuBuffer lastVb0 = null, lastVb1 = null, lastVb2 = null;
                PrimitiveDrawGroup lastGrp0 = null, lastGrp1 = null, lastGrp2 = null;

                dispatcher.lock();
                try {
                    int epoch = FerrumMeshSliceCache.currentGlobalEpoch();
                    long fadeInMs = Util.toMillis(this.optionsRenderState.chunkSectionFadeInTime);
                    long nowMs = fadeInMs > 0L ? Util.getMillis() : 0L;
                    Object[] sectionsRaw = this.visibleSections.elements();

                    for (int s = 0; s < sectionCount; s++) {
                        SectionRenderDispatcher.RenderSection section = (SectionRenderDispatcher.RenderSection) sectionsRaw[s];
                        SectionMesh mesh = ((FerrumRenderSectionCache) section).ferrum$directMesh();
                        if (!(mesh instanceof FerrumMeshSliceCache fm)) {
                            if (mesh.hasRenderableLayers()) {
                                int packed = ferrum$extractGenericSectionPrimitive(
                                        section, mesh, layers, sliceAccess, sortTranslucent, fadeInMs, nowMs,
                                        secData, emittedSections, sectionCount, maxIndices
                                );
                                if (packed < 0) {
                                    emittedSections++;
                                    maxIndices = packed & Integer.MAX_VALUE;
                                } else {
                                    maxIndices = packed;
                                }
                                lastVb0 = null;
                                lastVb1 = null;
                                lastVb2 = null;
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
                                        sectionIndex = ferrum$writeSectionInts(secData, emittedSections++, section, fadeInMs, nowMs);
                                    }
                                    if (ic > maxIndices) {
                                        maxIndices = ic;
                                    }
                                    PrimitiveDrawGroup dst;
                                    if (vb == lastVb0) {
                                        dst = lastGrp0;
                                    } else {
                                        dst = ferrum$acquirePrimGroup(0, vb, null, null, sort0, sectionCount);
                                        lastVb0 = vb;
                                        lastGrp0 = dst;
                                    }
                                    dst.append(ic, 0, bv, sectionIndex);
                                } else {
                                    FerrumMeshSliceCache.CustomIndexSlice idx = fm.ferrum$customIndexSlice(0);
                                    if (idx != null && (idx.epoch == epoch || sliceAccess.ferrum$fillIndexSlice(mesh, 0, epoch, idx))) {
                                        if (sectionIndex == -1) {
                                            sectionIndex = ferrum$writeSectionInts(secData, emittedSections++, section, fadeInMs, nowMs);
                                        }
                                        ferrum$acquirePrimGroup(0, vb, idx.buffer, idx.indexType, sort0, sectionCount)
                                                .append(ic, idx.firstIndex, bv, sectionIndex);
                                        if (sort0) {
                                            lastVb0 = null;
                                        }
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
                                        sectionIndex = ferrum$writeSectionInts(secData, emittedSections++, section, fadeInMs, nowMs);
                                    }
                                    if (ic > maxIndices) {
                                        maxIndices = ic;
                                    }
                                    PrimitiveDrawGroup dst;
                                    if (vb == lastVb1) {
                                        dst = lastGrp1;
                                    } else {
                                        dst = ferrum$acquirePrimGroup(1, vb, null, null, sort1, sectionCount);
                                        lastVb1 = vb;
                                        lastGrp1 = dst;
                                    }
                                    dst.append(ic, 0, bv, sectionIndex);
                                } else {
                                    FerrumMeshSliceCache.CustomIndexSlice idx = fm.ferrum$customIndexSlice(1);
                                    if (idx != null && (idx.epoch == epoch || sliceAccess.ferrum$fillIndexSlice(mesh, 1, epoch, idx))) {
                                        if (sectionIndex == -1) {
                                            sectionIndex = ferrum$writeSectionInts(secData, emittedSections++, section, fadeInMs, nowMs);
                                        }
                                        ferrum$acquirePrimGroup(1, vb, idx.buffer, idx.indexType, sort1, sectionCount)
                                                .append(ic, idx.firstIndex, bv, sectionIndex);
                                        if (sort1) {
                                            lastVb1 = null;
                                        }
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
                                        sectionIndex = ferrum$writeSectionInts(secData, emittedSections++, section, fadeInMs, nowMs);
                                    }
                                    if (ic > maxIndices) {
                                        maxIndices = ic;
                                    }
                                    PrimitiveDrawGroup dst;
                                    if (vb == lastVb2) {
                                        dst = lastGrp2;
                                    } else {
                                        dst = ferrum$acquirePrimGroup(2, vb, null, null, sort2, sectionCount);
                                        lastVb2 = vb;
                                        lastGrp2 = dst;
                                    }
                                    dst.append(ic, 0, bv, sectionIndex);
                                } else {
                                    FerrumMeshSliceCache.CustomIndexSlice idx = fm.ferrum$customIndexSlice(2);
                                    if (idx != null && (idx.epoch == epoch || sliceAccess.ferrum$fillIndexSlice(mesh, 2, epoch, idx))) {
                                        if (sectionIndex == -1) {
                                            sectionIndex = ferrum$writeSectionInts(secData, emittedSections++, section, fadeInMs, nowMs);
                                        }
                                        ferrum$acquirePrimGroup(2, vb, idx.buffer, idx.indexType, sort2, sectionCount)
                                                .append(ic, idx.firstIndex, bv, sectionIndex);
                                        if (sort2) {
                                            lastVb2 = null;
                                        }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    dispatcher.unlock();
                }
            }

            int c0 = this.ferrum$layerGroupCounts[0];
            int c1 = this.ferrum$layerGroupCounts[1];
            int c2 = this.ferrum$layerGroupCounts[2];
            totalGroups = c0 + c1 + c2;
            PrimitiveDrawGroup[] upload = this.ferrum$uploadGroups;
            if (upload.length < totalGroups) {
                upload = new PrimitiveDrawGroup[Math.max(totalGroups, upload.length << 1)];
                this.ferrum$uploadGroups = upload;
            }
            int cursor = 0;
            int totalDraws = 0;
            for (int li = 0; li < 3; li++) {
                int count = this.ferrum$layerGroupCounts[li];
                if (count == 0) {
                    continue;
                }
                PrimitiveDrawGroup[] arr = this.ferrum$layerGroups[li];
                boolean reverse = this.ferrum$translucent[li] && sortTranslucent;
                if (reverse) {
                    for (int i = count - 1; i >= 0; i--) {
                        PrimitiveDrawGroup g = arr[i];
                        g.reverseOnUpload = true;
                        upload[cursor++] = g;
                        totalDraws += g.drawCount;
                    }
                } else {
                    for (int i = 0; i < count; i++) {
                        PrimitiveDrawGroup g = arr[i];
                        g.reverseOnUpload = false;
                        upload[cursor++] = g;
                        totalDraws += g.drawCount;
                    }
                }
            }

            GpuBufferSlice[] cmdSlices = fastGpu.ferrum$writeChunkCommandGroups(upload, totalGroups, totalDraws);

            EnumMap<ChunkSectionLayer, List<ChunkSectionsToRender.GpuMultiDrawIndexedIndirect>> multiDraws =
                    new EnumMap<>(ChunkSectionLayer.class);
            int sliceCursor = 0;
            for (int li = 0; li < 3; li++) {
                int count = this.ferrum$layerGroupCounts[li];
                List<ChunkSectionsToRender.GpuMultiDrawIndexedIndirect> outList = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    PrimitiveDrawGroup g = upload[sliceCursor];
                    outList.add(new ChunkSectionsToRender.GpuMultiDrawIndexedIndirect(
                            g.vbSlice, g.ibSlice, g.indexType, cmdSlices[sliceCursor], g.drawCount
                    ));
                    sliceCursor++;
                }
                multiDraws.put(layers[li], outList);
            }

            GpuBufferSlice terrainTransform = dynamicUniforms.writeTerrainTransform(modelView, atlasW, atlasH);
            GpuBufferSlice sectionInfosSlice = fastGpu.ferrum$writeChunkSectionsInts(secData, emittedSections);
            if (maxIndices != 0) {
                RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(maxIndices);
            }
            cir.setReturnValue(new ChunkSectionsToRender.DrawIndirect(terrainTransform, multiDraws, maxIndices, sectionInfosSlice));
        } finally {
            int used = Math.min(this.ferrum$primGroupPoolCursor, this.ferrum$primGroupPool.size());
            for (int i = 0; i < used; i++) {
                this.ferrum$primGroupPool.get(i).resetRefs();
            }
            PrimitiveDrawGroup[] upload = this.ferrum$uploadGroups;
            for (int i = 0; i < totalGroups; i++) {
                upload[i] = null;
            }
            for (int li = 0; li < 3; li++) {
                PrimitiveDrawGroup[] arr = this.ferrum$layerGroups[li];
                int c = this.ferrum$layerGroupCounts[li];
                for (int i = 0; i < c; i++) {
                    arr[i] = null;
                }
                this.ferrum$layerGroupCounts[li] = 0;
            }
            if (this.ferrum$sectionData.length > MAX_RETAINED_SECTION_INTS) {
                this.ferrum$sectionData = new int[4096 * 4];
            }
        }
    }

    @Unique
    private int ferrum$extractGenericSectionPrimitive(
            SectionRenderDispatcher.RenderSection section,
            SectionMesh mesh,
            ChunkSectionLayer[] layers,
            FerrumDispatcherSliceAccess sliceAccess,
            boolean sortTranslucent,
            long fadeInMs,
            long nowMs,
            int[] secData,
            int emittedSections,
            int sectionCount,
            int maxIndices
    ) {
        FerrumDispatcherSliceAccess.ScratchSlice scratch = this.ferrum$scratchSlice;
        int sectionIndex = -1;
        for (int li = 0; li < layers.length; li++) {
            SectionMesh.SectionDraw draw = mesh.getSectionDraw(layers[li]);
            if (draw == null) {
                continue;
            }
            boolean hasCustomIndex = draw.hasCustomIndexBuffer();
            if (!sliceAccess.ferrum$resolveSlice(mesh, li, hasCustomIndex, scratch)) {
                continue;
            }
            if (sectionIndex == -1) {
                sectionIndex = ferrum$writeSectionInts(secData, emittedSections, section, fadeInMs, nowMs);
            }
            int vShift = this.ferrum$vertexShifts[li];
            int bv = vShift >= 0 ? (int) (scratch.vertexOffset >>> vShift) : (int) (scratch.vertexOffset / this.ferrum$vertexSizes[li]);
            int ic = draw.indexCount();
            boolean sortLayer = this.ferrum$translucent[li] && sortTranslucent;
            if (!hasCustomIndex) {
                if (ic > maxIndices) {
                    maxIndices = ic;
                }
                ferrum$acquirePrimGroup(li, scratch.vertexBuffer, null, null, sortLayer, sectionCount)
                        .append(ic, 0, bv, sectionIndex);
            } else {
                IndexType indexType = draw.indexType();
                int stride = indexType.bytes;
                int fi = (stride == 2) ? (int) (scratch.indexOffset >>> 1)
                        : (stride == 4) ? (int) (scratch.indexOffset >>> 2)
                        : (int) (scratch.indexOffset / stride);
                ferrum$acquirePrimGroup(li, scratch.vertexBuffer, scratch.indexBuffer, indexType, sortLayer, sectionCount)
                        .append(ic, fi, bv, sectionIndex);
            }
        }
        return sectionIndex != -1 ? (maxIndices | Integer.MIN_VALUE) : maxIndices;
    }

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
    private static boolean ferrum$groupMatches(LevelRenderer.ChunkDrawGroup group, GpuBuffer vb, GpuBuffer ib, IndexType indexType) {
        if (group.vertexBuffer().buffer() != vb || group.indexType() != indexType) {
            return false;
        }
        GpuBufferSlice existingIb = group.indexBuffer();
        return ib == null ? existingIb == null : (existingIb != null && existingIb.buffer() == ib);
    }

    @Unique
    private List<DynamicGpuData.IndexedDraw> ferrum$lookupGroupIdentity(
            int li, GpuBuffer vb, GpuBuffer ib, IndexType indexType, boolean sortTranslucent, int sectionCount
    ) {
        List<LevelRenderer.ChunkDrawGroup> list = this.ferrum$layerLists[li];
        if (this.ferrum$translucent[li] && sortTranslucent) {
            if (!list.isEmpty()) {
                LevelRenderer.ChunkDrawGroup tail = list.getLast();
                if (ferrum$groupMatches(tail, vb, ib, indexType)) {
                    return tail.draws();
                }
            }
        } else {
            for (int i = 0, n = list.size(); i < n; i++) {
                LevelRenderer.ChunkDrawGroup existing = list.get(i);
                if (ferrum$groupMatches(existing, vb, ib, indexType)) {
                    return existing.draws();
                }
            }
        }
        int initCap = (li == 0 && ib == null) ? Math.max(64, sectionCount) : Math.max(32, sectionCount >>> 2);
        LevelRenderer.ChunkDrawGroup created = new LevelRenderer.ChunkDrawGroup(
                vb.slice(),
                ib != null ? ib.slice() : null,
                indexType,
                ferrum$borrowDrawList(initCap)
        );
        list.add(created);
        return created.draws();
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
     * @reason Collision-free per-layer identity draw-group extraction for non-indirect RenderPearl fallback paths (skipped when Sodium is loaded).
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

        ChunkSectionLayer[] layers = ferrum$ensureLayers();
        int layerCount = layers.length;
        List<LevelRenderer.ChunkDrawGroup>[] layerLists = this.ferrum$layerLists;
        for (int i = 0; i < layerCount; i++) {
            layerLists[i] = drawGroups.get(layers[i]);
        }
        this.ferrum$drawListPoolCursor = 0;
        FerrumDispatcherSliceAccess sliceAccess = (FerrumDispatcherSliceAccess) dispatcher;
        FerrumDispatcherSliceAccess.ScratchSlice scratch = this.ferrum$scratchSlice;

        int maxIndices = 0;
        dispatcher.lock();
        try {
            long fadeInMs = Util.toMillis(this.optionsRenderState.chunkSectionFadeInTime);
            long nowMs = fadeInMs > 0L ? Util.getMillis() : 0L;
            Object[] sectionsRaw = this.visibleSections.elements();
            for (int s = 0; s < sectionCount; s++) {
                SectionRenderDispatcher.RenderSection section = (SectionRenderDispatcher.RenderSection) sectionsRaw[s];
                SectionMesh mesh = section.getSectionMesh();
                if (!mesh.hasRenderableLayers()) {
                    continue;
                }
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
                        ferrum$lookupGroupIdentity(li, scratch.vertexBuffer, null, null, sortTranslucent, sectionCount)
                                .add(new DynamicGpuData.IndexedDraw(ic, 1, 0, bv, sectionIndex));
                    } else {
                        IndexType indexType = draw.indexType();
                        int stride = indexType.bytes;
                        int fi = (stride == 2) ? (int) (scratch.indexOffset >>> 1)
                                : (stride == 4) ? (int) (scratch.indexOffset >>> 2)
                                : (int) (scratch.indexOffset / stride);
                        ferrum$lookupGroupIdentity(li, scratch.vertexBuffer, scratch.indexBuffer, indexType, sortTranslucent, sectionCount)
                                .add(new DynamicGpuData.IndexedDraw(ic, 1, fi, bv, sectionIndex));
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
            Arrays.fill(layerLists, null);
        }
        return maxIndices;
    }
}
