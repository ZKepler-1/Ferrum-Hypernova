package dev.ferrum.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.feature.AbstractOreFeature;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

import java.util.BitSet;
import java.util.List;

/**
 * Eliminates inner-loop allocations in {@link OreFeature#doPlace} (~2.1% of steady-state flight
 * allocations in JFR): hoists the capturing {@code BulkSectionAccess::getBlockState} lambda outside
 * the 4-deep loop, iterates {@code targetStates} by index instead of allocating an iterator, and
 * reuses bounded thread-local {@link BitSet}, {@link BlockPos.MutableBlockPos}, and sphere buffers.
 */
@Mixin(OreFeature.class)
public abstract class OreFeatureWorldgenMixin extends AbstractOreFeature {
    @Unique
    private static final int MAX_RETAINED_BITS = 8192;
    @Unique
    private static final int MAX_RETAINED_DOUBLES = 512;

    @Unique
    private static final class OreScratch {
        final BitSet visited = new BitSet(1024);
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();
        double[] spheres = new double[128];

        BitSet acquireBits(int bitCount) {
            if (bitCount > MAX_RETAINED_BITS) {
                return new BitSet(bitCount);
            }
            visited.clear();
            return visited;
        }

        double[] acquireSpheres(int len) {
            if (len > MAX_RETAINED_DOUBLES) {
                return new double[len];
            }
            if (spheres.length < len) {
                spheres = new double[Math.min(MAX_RETAINED_DOUBLES, Math.max(len, spheres.length << 1))];
            }
            return spheres;
        }
    }

    @Unique
    private static final ThreadLocal<OreScratch> FERRUM_ORE_SCRATCH = ThreadLocal.withInitial(OreScratch::new);

    protected OreFeatureWorldgenMixin(List<BlockReplacement> targetStates, int size, float discardChance) {
        super(targetStates, size, discardChance);
    }

    /**
     * @author Ferrum Hypernova
     * @reason Reuse bounded scratch buffers, hoist bulkSectionAccess::getBlockState method reference, and use indexed targetStates loop (0-ULP exact).
     */
    @Overwrite
    protected boolean doPlace(
            WorldGenLevel level,
            RandomSource random,
            double x0, double x1,
            double z0, double z1,
            double y0, double y1,
            int minX, int minY, int minZ,
            int width, int height
    ) {
        int placed = 0;
        int count = this.size;
        OreScratch scratch = FERRUM_ORE_SCRATCH.get();
        BitSet visited = scratch.acquireBits(width * height * width);
        BlockPos.MutableBlockPos pos = scratch.pos;
        double[] data = scratch.acquireSpheres(count * 4);

        for (int i = 0; i < count; i++) {
            float t = (float) i / (float) count;
            double cx = Mth.lerp((double) t, x0, x1);
            double cy = Mth.lerp((double) t, y0, y1);
            double cz = Mth.lerp((double) t, z0, z1);
            double scale = random.nextDouble() * (double) count / 16.0;
            double radius = ((double) (Mth.sin((double) (3.1415927f * t)) + 1.0f) * scale + 1.0) / 2.0;
            int base = i * 4;
            data[base] = cx;
            data[base + 1] = cy;
            data[base + 2] = cz;
            data[base + 3] = radius;
        }

        for (int i = 0; i < count - 1; i++) {
            int bi = i * 4;
            if (data[bi + 3] <= 0.0) {
                continue;
            }
            for (int j = i + 1; j < count; j++) {
                int bj = j * 4;
                if (data[bj + 3] <= 0.0) {
                    continue;
                }
                double dx = data[bi] - data[bj];
                double dy = data[bi + 1] - data[bj + 1];
                double dz = data[bi + 2] - data[bj + 2];
                double dr = data[bi + 3] - data[bj + 3];
                if (dr * dr > dx * dx + dy * dy + dz * dz) {
                    if (dr > 0.0) {
                        data[bj + 3] = -1.0;
                    } else {
                        data[bi + 3] = -1.0;
                    }
                }
            }
        }

        List<BlockReplacement> targets = this.targetStates;
        int targetCount = targets.size();
        float discardChance = this.discardChanceOnAirExposure;
        BlockPos.MutableBlockPos neighborPos = scratch.neighborPos;
        try (BulkSectionAccess access = new BulkSectionAccess(level)) {
            for (int i = 0; i < count; i++) {
                int base = i * 4;
                double radius = data[base + 3];
                if (radius < 0.0) {
                    continue;
                }
                double cx = data[base];
                double cy = data[base + 1];
                double cz = data[base + 2];
                int sx = Math.max(Mth.floor(cx - radius), minX);
                int sy = Math.max(Mth.floor(cy - radius), minY);
                int sz = Math.max(Mth.floor(cz - radius), minZ);
                int ex = Math.max(Mth.floor(cx + radius), sx);
                int ey = Math.max(Mth.floor(cy + radius), sy);
                int ez = Math.max(Mth.floor(cz + radius), sz);

                for (int x = sx; x <= ex; x++) {
                    double nx = ((double) x + 0.5 - cx) / radius;
                    double nx2 = nx * nx;
                    if (nx2 >= 1.0) {
                        continue;
                    }
                    int rx = x - minX;
                    for (int y = sy; y <= ey; y++) {
                        double ny = ((double) y + 0.5 - cy) / radius;
                        double nxy2 = nx2 + ny * ny;
                        if (nxy2 >= 1.0) {
                            continue;
                        }
                        int rxy = rx + (y - minY) * width;
                        for (int z = sz; z <= ez; z++) {
                            double nz = ((double) z + 0.5 - cz) / radius;
                            if (nxy2 + nz * nz >= 1.0 || level.isOutsideBuildHeight(y)) {
                                continue;
                            }
                            int bitIdx = rxy + (z - minZ) * width * height;
                            if (visited.get(bitIdx)) {
                                continue;
                            }
                            visited.set(bitIdx);
                            pos.set(x, y, z);
                            if (!level.ensureCanWrite(pos)) {
                                continue;
                            }
                            LevelChunkSection section = access.getSection(pos);
                            if (section == null) {
                                continue;
                            }
                            int lx = SectionPos.sectionRelative(x);
                            int ly = SectionPos.sectionRelative(y);
                            int lz = SectionPos.sectionRelative(z);
                            BlockState current = section.getBlockState(lx, ly, lz);
                            for (int t = 0; t < targetCount; t++) {
                                BlockReplacement replacement = targets.get(t);
                                if (ferrum$canPlaceOreFast(current, section, access, random, replacement, discardChance, pos, neighborPos, x, y, z, lx, ly, lz)) {
                                    section.setBlockState(lx, ly, lz, replacement.state(), false);
                                    placed++;
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }
        return placed > 0;
    }

    @Unique
    private static boolean ferrum$canPlaceOreFast(
            BlockState current,
            LevelChunkSection section,
            BulkSectionAccess access,
            RandomSource random,
            BlockReplacement replacement,
            float discardChance,
            BlockPos.MutableBlockPos pos,
            BlockPos.MutableBlockPos neighborPos,
            int x, int y, int z,
            int lx, int ly, int lz
    ) {
        if (!replacement.target().test(current, pos, random)) {
            return false;
        }
        // Exact vanilla AbstractOreFeature#shouldSkipAirCheck RNG parity:
        if (discardChance <= 0.0f) {
            return true;
        }
        if (discardChance < 1.0f && random.nextFloat() >= discardChance) {
            return true;
        }
        // Fast path: interior blocks (1..14 on all 3 axes) check all 6 neighbors in the same section
        // without BulkSectionAccess lookups, Function<BlockPos, BlockState> virtual calls, or MutableBlockPos allocs.
        if (lx > 0 && lx < 15 && ly > 0 && ly < 15 && lz > 0 && lz < 15) {
            return !section.getBlockState(lx, ly - 1, lz).isAir()
                    && !section.getBlockState(lx, ly + 1, lz).isAir()
                    && !section.getBlockState(lx, ly, lz - 1).isAir()
                    && !section.getBlockState(lx, ly, lz + 1).isAir()
                    && !section.getBlockState(lx - 1, ly, lz).isAir()
                    && !section.getBlockState(lx + 1, ly, lz).isAir();
        }
        // Section-boundary fallback: zero allocation using scratch neighborPos
        if (access.getBlockState(neighborPos.set(x, y - 1, z)).isAir()) return false;
        if (access.getBlockState(neighborPos.set(x, y + 1, z)).isAir()) return false;
        if (access.getBlockState(neighborPos.set(x, y, z - 1)).isAir()) return false;
        if (access.getBlockState(neighborPos.set(x, y, z + 1)).isAir()) return false;
        if (access.getBlockState(neighborPos.set(x - 1, y, z)).isAir()) return false;
        return !access.getBlockState(neighborPos.set(x + 1, y, z)).isAir();
    }
}
