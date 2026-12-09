package dev.ferrum.client.render;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.IndexType;

import java.util.Arrays;

/**
 * Reusable per-frame bucket of packed {@code DrawElementsIndirectCommand} records:
 * 5 contiguous 32-bit ints per draw {@code [indexCount, instanceCount=1, firstIndex, baseVertex, baseInstance]}.
 *
 * Eliminates thousands of transient {@code DynamicGpuData.IndexedDraw} heap allocations,
 * G1GC write barriers on {@code CompiledSectionMesh}, and scattered pointer chasing during
 * mapped GPU command-buffer upload.
 */
public final class PrimitiveDrawGroup {
    private static final int INTS_PER_DRAW = 5;
    private static final int MAX_RETAINED_INTS = 262_144; // 1 MiB ceiling per pooled bucket

    public GpuBuffer vb;
    public GpuBufferSlice vbSlice;
    public GpuBuffer ib;
    public GpuBufferSlice ibSlice;
    public IndexType indexType;
    public boolean reverseOnUpload;
    public int[] cmds;
    public int drawCount;
    public int intCount;

    public PrimitiveDrawGroup(int initialDraws) {
        this.cmds = new int[Math.max(16, initialDraws) * INTS_PER_DRAW];
    }

    public void init(GpuBuffer vb, GpuBuffer ib, IndexType indexType) {
        this.vb = vb;
        this.vbSlice = vb.slice();
        this.ib = ib;
        this.ibSlice = ib != null ? ib.slice() : null;
        this.indexType = indexType;
        this.reverseOnUpload = false;
        this.drawCount = 0;
        this.intCount = 0;
    }

    public boolean matches(GpuBuffer vb, GpuBuffer ib, IndexType indexType) {
        return this.vb == vb && this.ib == ib && this.indexType == indexType;
    }

    public void append(int indexCount, int firstIndex, int baseVertex, int baseInstance) {
        int p = this.intCount;
        int[] buf = this.cmds;
        if (p + INTS_PER_DRAW > buf.length) {
            int nextLen = Math.max(p + INTS_PER_DRAW, buf.length << 1);
            buf = Arrays.copyOf(buf, nextLen);
            this.cmds = buf;
        }
        buf[p] = indexCount;
        buf[p + 1] = 1;
        buf[p + 2] = firstIndex;
        buf[p + 3] = baseVertex;
        buf[p + 4] = baseInstance;
        this.intCount = p + INTS_PER_DRAW;
        this.drawCount++;
    }

    public void resetRefs() {
        this.vb = null;
        this.vbSlice = null;
        this.ib = null;
        this.ibSlice = null;
        this.indexType = null;
        this.reverseOnUpload = false;
        this.drawCount = 0;
        this.intCount = 0;
        if (this.cmds.length > MAX_RETAINED_INTS) {
            this.cmds = new int[1024 * INTS_PER_DRAW];
        }
    }
}
