package dev.ferrum.benchmark;

import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.MemoryTelemetry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Reproducible, checksum-validated Minecraft 26.3 server benchmark suite.
 * Performs JVM warmup, executes multiple measured trials on deterministic coordinates,
 * tracks allocations and GC activity, and exports raw CSV + summary JSON.
 */
public final class ServerBenchmarkSuite {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Bench");

    public record TrialResult(
            int trial,
            double chunkGenMs,
            double chunkGenPerSec,
            long worldGenHash,
            double chunkLookupMs,
            double blockUpdateMs,
            double shapeQueryMs,
            int shapeChecksum,
            double biomeQueryMs,
            int biomeChecksum,
            double biomeSweepMs,
            int biomeSweepChecksum,
            double entityTickMs,
            int entityChecksum,
            long allocDeltaBytes,
            long gcCountDelta,
            long gcTimeDeltaMs,
            long heapAfterMiB
    ) {}

    public record SuiteReport(
            String label,
            String timestamp,
            boolean passthrough,
            int trials,
            long seed,
            List<TrialResult> results,
            double medChunkGenMs,
            double medChunkLookupMs,
            double medBlockUpdateMs,
            double medShapeQueryMs,
            double medBiomeQueryMs,
            double medBiomeSweepMs,
            double medEntityTickMs,
            long medAllocMiB,
            long worldGenHash,
            int shapeChecksum,
            int biomeChecksum,
            int biomeSweepChecksum,
            int entityChecksum
    ) {
        public String formatSummary() {
            return String.format(Locale.ROOT,
                    "[Ferrum ServerBench:%s | trials=%d | passthrough=%s | seed=%d] " +
                            "ChunkGen=%.1fms(wgHash=%016x) | ChunkLookup=%.2fms | BlkUpd=%.1fms | " +
                            "Shapes=%.2fms(chk=%d) | BiomeLocal=%.2fms(chk=%d) | BiomeSweep=%.2fms(chk=%d) | " +
                            "Entity=%.1fms(chk=%d) | AllocMed=%d MiB",
                    label, trials, passthrough, seed,
                    medChunkGenMs, worldGenHash, medChunkLookupMs, medBlockUpdateMs,
                    medShapeQueryMs, shapeChecksum,
                    medBiomeQueryMs, biomeChecksum,
                    medBiomeSweepMs, biomeSweepChecksum,
                    medEntityTickMs, entityChecksum,
                    medAllocMiB
            );
        }
    }

    private ServerBenchmarkSuite() {}

    public static SuiteReport run(ServerLevel level, Path reportsDir, String label, int trials) {
        LOGGER.info("[Ferrum/Bench] Starting server benchmark '{}' ({} measured trials + 2 warmups)...", label, trials);

        // Two warmup passes on disjoint coordinates so C2 compiles hot paths before trial 1.
        executeTrial(level, -2, true);
        executeTrial(level, -1, true);

        List<TrialResult> list = new ArrayList<>(trials);
        long combinedWgHash = 0xcbf29ce484222325L;
        for (int t = 1; t <= trials; t++) {
            TrialResult r = executeTrial(level, t, false);
            list.add(r);
            combinedWgHash = (combinedWgHash ^ r.worldGenHash()) * 0x100000001b3L;
            LOGGER.info(String.format(Locale.ROOT,
                    "[Ferrum/Bench:%s] trial %d/%d: gen=%.1fms(wg=%08x) lookup=%.2fms blk=%.1fms shape=%.2fms biomeL=%.2fms biomeS=%.2fms ent=%.1fms alloc=%dMiB gc=+%d(+%dms)",
                    label, t, trials, r.chunkGenMs(), (int) r.worldGenHash(), r.chunkLookupMs(), r.blockUpdateMs(),
                    r.shapeQueryMs(), r.biomeQueryMs(), r.biomeSweepMs(), r.entityTickMs(),
                    r.allocDeltaBytes() / (1024L * 1024L), r.gcCountDelta(), r.gcTimeDeltaMs()));
        }

        FerrumKernel kernel = FerrumKernel.getOrNull();
        boolean passthrough = kernel != null && kernel.isPassthrough();

        TrialResult first = list.get(0);
        SuiteReport report = new SuiteReport(
                label,
                Instant.now().toString(),
                passthrough,
                trials,
                level.getSeed(),
                list,
                median(list.stream().mapToDouble(TrialResult::chunkGenMs).toArray()),
                median(list.stream().mapToDouble(TrialResult::chunkLookupMs).toArray()),
                median(list.stream().mapToDouble(TrialResult::blockUpdateMs).toArray()),
                median(list.stream().mapToDouble(TrialResult::shapeQueryMs).toArray()),
                median(list.stream().mapToDouble(TrialResult::biomeQueryMs).toArray()),
                median(list.stream().mapToDouble(TrialResult::biomeSweepMs).toArray()),
                median(list.stream().mapToDouble(TrialResult::entityTickMs).toArray()),
                Math.round(median(list.stream().mapToDouble(r -> r.allocDeltaBytes() / (1024.0 * 1024.0)).toArray())),
                combinedWgHash,
                first.shapeChecksum(),
                first.biomeChecksum(),
                first.biomeSweepChecksum(),
                first.entityChecksum()
        );

        export(reportsDir, report);
        return report;
    }

    private static TrialResult executeTrial(ServerLevel level, int trialIndex, boolean warmup) {
        MemoryTelemetry before = MemoryTelemetry.capture();

        // 1. Fresh chunk generation (5x5 = 25 chunks per trial at deterministic disjoint bands)
        int grid = warmup ? 3 : 5;
        int baseCx = 160 + trialIndex * 16;
        int baseCz = 160;
        long t0 = System.nanoTime();
        for (int dx = 0; dx < grid; dx++) {
            for (int dz = 0; dz < grid; dz++) {
                level.getChunk(baseCx + dx, baseCz + dz);
            }
        }
        double chunkGenMs = (System.nanoTime() - t0) / 1_000_000.0;
        double chunkGenPerSec = chunkGenMs > 0 ? (grid * grid * 1000.0) / chunkGenMs : 0.0;

        // Worldgen determinism fingerprint over generated chunks (blocks + biomes + heightmap, outside timer)
        long wgHash = 0xcbf29ce484222325L;
        if (!warmup) {
            BlockPos.MutableBlockPos hPos = new BlockPos.MutableBlockPos();
            for (int dx = 0; dx < grid; dx++) {
                for (int dz = 0; dz < grid; dz++) {
                    LevelChunk chunk = level.getChunk(baseCx + dx, baseCz + dz);
                    int cx0 = (baseCx + dx) << 4;
                    int cz0 = (baseCz + dz) << 4;
                    for (int lx = 0; lx < 16; lx += 4) {
                        for (int lz = 0; lz < 16; lz += 4) {
                            int topY = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, lx, lz);
                            wgHash = (wgHash ^ topY) * 0x100000001b3L;
                            for (int y = -48; y <= 112; y += 16) {
                                hPos.set(cx0 + lx, y, cz0 + lz);
                                int bid = net.minecraft.world.level.block.Block.getId(chunk.getBlockState(hPos));
                                wgHash = (wgHash ^ bid) * 0x100000001b3L;
                            }
                            hPos.set(cx0 + lx, 64, cz0 + lz);
                            wgHash = (wgHash ^ level.getBiome(hPos).getRegisteredName().hashCode()) * 0x100000001b3L;
                        }
                    }
                }
            }
        }

        // 2. Repeated loaded chunk lookups (50,000 hits across the 5x5 region)
        long tLookup = System.nanoTime();
        int lookupSink = 0;
        int lookupIters = warmup ? 10_000 : 100_000;
        for (int i = 0; i < lookupIters; i++) {
            LevelChunk c = level.getChunk(baseCx + (i % grid), baseCz + ((i / grid) % grid));
            lookupSink += c.getSectionsCount();
        }
        if (lookupSink == Integer.MIN_VALUE) {
            LOGGER.trace("sink");
        }
        double chunkLookupMs = (System.nanoTime() - tLookup) / 1_000_000.0;

        // 3. Block update + light propagation stress (2 passes x 4096 blocks in one chunk section)
        int bx0 = baseCx << 4;
        int bz0 = baseCz << 4;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState glass = Blocks.GLASS.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        int yCount = warmup ? 4 : 16;
        long tBlk = System.nanoTime();
        for (int pass = 0; pass < 2; pass++) {
            BlockState target = (pass == 0) ? stone : air;
            for (int y = 96; y < 96 + yCount; y++) {
                for (int z = bz0; z < bz0 + 16; z++) {
                    for (int x = bx0; x < bx0 + 16; x++) {
                        pos.set(x, y, z);
                        level.setBlock(pos, ((x ^ z) & 7) == 0 && pass == 0 ? glass : target, 3);
                    }
                }
            }
        }
        double blockUpdateMs = (System.nanoTime() - tBlk) / 1_000_000.0;

        // 4. VoxelShape occlusion + boolean join workload (realistic mix including slabs, stairs, fences, walls, full, empty)
        VoxelShape[] shapes = new VoxelShape[]{
                Shapes.block(),
                Shapes.box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0),
                Shapes.box(0.0, 0.5, 0.0, 1.0, 1.0, 1.0),
                Shapes.or(Shapes.box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0), Shapes.box(0.0, 0.5, 0.0, 1.0, 1.0, 0.5)),
                Shapes.or(Shapes.box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0), Shapes.box(0.5, 0.5, 0.0, 1.0, 1.0, 1.0)),
                Shapes.box(0.375, 0.0, 0.375, 0.625, 1.0, 0.625),
                Shapes.box(0.25, 0.0, 0.25, 0.75, 1.0, 0.75),
                Shapes.empty()
        };
        Direction[] dirs = Direction.values();
        int shapeIters = warmup ? 20_000 : 120_000;
        int shapeChk = 0;
        long tShape = System.nanoTime();
        for (int i = 0; i < shapeIters; i++) {
            VoxelShape a = shapes[i & 7];
            VoxelShape b = shapes[(i * 3 + 1) & 7];
            Direction d = dirs[i % 6];
            if (Shapes.blockOccludes(a, b, d)) shapeChk++;
            if (Shapes.mergedFaceOccludes(a, b, d)) shapeChk += 2;
            if (Shapes.faceShapeOccludes(a, b)) shapeChk += 4;
            if (Shapes.joinIsNotEmpty(a, b, BooleanOp.ONLY_FIRST)) shapeChk += 8;
        }
        double shapeQueryMs = (System.nanoTime() - tShape) / 1_000_000.0;

        // 5a. Localized biome queries (repeated lookups across a loaded 16x16x2 slice, like tinting/mob spawning)
        int biomeIters = warmup ? 20_000 : 120_000;
        int biomeChk = 0;
        long tBiome = System.nanoTime();
        for (int i = 0; i < biomeIters; i++) {
            int x = bx0 + (i & 15);
            int z = bz0 + ((i >> 4) & 15);
            int y = 72 + ((i >> 8) & 1);
            pos.set(x, y, z);
            biomeChk += level.getBiome(pos).getRegisteredName().hashCode() & 15;
        }
        double biomeQueryMs = (System.nanoTime() - tBiome) / 1_000_000.0;

        // 5b. Cold/streaming biome sweep (1x scan over 64x64x16 = 65,536 UNIQUE block coordinates inside generated chunks)
        int sweepChk = 0;
        int sweepSpan = warmup ? 16 : 64;
        long tSweep = System.nanoTime();
        for (int y = 64; y < 80; y++) {
            for (int z = bz0; z < bz0 + sweepSpan; z++) {
                for (int x = bx0; x < bx0 + sweepSpan; x++) {
                    pos.set(x, y, z);
                    sweepChk += level.getBiome(pos).getRegisteredName().hashCode() & 15;
                }
            }
        }
        double biomeSweepMs = (System.nanoTime() - tSweep) / 1_000_000.0;

        // 6. Entity ticking & collision box queries (200 ArmorStands x 20 ticks)
        int entCount = warmup ? 40 : 200;
        int entTicks = warmup ? 5 : 20;
        List<ArmorStand> spawned = new ArrayList<>(entCount);
        for (int i = 0; i < entCount; i++) {
            ArmorStand stand = new ArmorStand(level, bx0 + 1.0 + (i % 14), 100.0, bz0 + 1.0 + ((i / 14) % 14));
            level.addFreshEntity(stand);
            spawned.add(stand);
        }
        AABB box = new AABB(bx0, 95, bz0, bx0 + 16, 105, bz0 + 16);
        int entChk = 0;
        long tEnt = System.nanoTime();
        for (int tick = 0; tick < entTicks; tick++) {
            for (ArmorStand stand : spawned) {
                stand.tick();
                entChk += level.getEntityCollisions(stand, box).size();
            }
        }
        double entityTickMs = (System.nanoTime() - tEnt) / 1_000_000.0;
        for (ArmorStand stand : spawned) {
            stand.remove(Entity.RemovalReason.DISCARDED);
        }

        MemoryTelemetry after = MemoryTelemetry.capture();
        long allocDelta = (before.totalAllocatedBytes() >= 0 && after.totalAllocatedBytes() >= 0)
                ? Math.max(0L, after.totalAllocatedBytes() - before.totalAllocatedBytes())
                : -1L;

        return new TrialResult(
                trialIndex,
                chunkGenMs, chunkGenPerSec, wgHash, chunkLookupMs, blockUpdateMs,
                shapeQueryMs, shapeChk,
                biomeQueryMs, biomeChk,
                biomeSweepMs, sweepChk,
                entityTickMs, entChk,
                allocDelta,
                after.gcCount() - before.gcCount(),
                after.gcTimeMs() - before.gcTimeMs(),
                after.heapUsedMiB()
        );
    }

    private static double median(double[] values) {
        if (values.length == 0) return 0.0;
        double[] copy = Arrays.copyOf(values, values.length);
        Arrays.sort(copy);
        int mid = copy.length / 2;
        return (copy.length & 1) == 1 ? copy[mid] : 0.5 * (copy[mid - 1] + copy[mid]);
    }

    private static void export(Path reportsDir, SuiteReport report) {
        try {
            Files.createDirectories(reportsDir);
            String stamp = String.valueOf(System.currentTimeMillis());

            StringBuilder csv = new StringBuilder();
            csv.append("trial,chunkGenMs,chunkGenPerSec,worldGenHash,chunkLookupMs,blockUpdateMs,shapeQueryMs,shapeChecksum,biomeQueryMs,biomeChecksum,biomeSweepMs,biomeSweepChecksum,entityTickMs,entityChecksum,allocDeltaBytes,gcCountDelta,gcTimeDeltaMs,heapAfterMiB\n");
            for (TrialResult r : report.results()) {
                csv.append(String.format(Locale.ROOT,
                        "%d,%.3f,%.3f,%016x,%.3f,%.3f,%.3f,%d,%.3f,%d,%.3f,%d,%.3f,%d,%d,%d,%d,%d\n",
                        r.trial(), r.chunkGenMs(), r.chunkGenPerSec(), r.worldGenHash(), r.chunkLookupMs(),
                        r.blockUpdateMs(), r.shapeQueryMs(), r.shapeChecksum(),
                        r.biomeQueryMs(), r.biomeChecksum(), r.biomeSweepMs(), r.biomeSweepChecksum(),
                        r.entityTickMs(), r.entityChecksum(), r.allocDeltaBytes(),
                        r.gcCountDelta(), r.gcTimeDeltaMs(), r.heapAfterMiB()));
            }
            Files.writeString(reportsDir.resolve("server_bench_" + report.label() + "_" + stamp + ".csv"),
                    csv.toString(), StandardCharsets.UTF_8);

            String json = String.format(Locale.ROOT,
                    "{\n" +
                            "  \"label\": \"%s\",\n" +
                            "  \"timestamp\": \"%s\",\n" +
                            "  \"passthrough\": %s,\n" +
                            "  \"trials\": %d,\n" +
                            "  \"seed\": %d,\n" +
                            "  \"worldGenHash\": \"%016x\",\n" +
                            "  \"medChunkGenMs\": %.3f,\n" +
                            "  \"medChunkLookupMs\": %.3f,\n" +
                            "  \"medBlockUpdateMs\": %.3f,\n" +
                            "  \"medShapeQueryMs\": %.3f,\n" +
                            "  \"medBiomeQueryMs\": %.3f,\n" +
                            "  \"medBiomeSweepMs\": %.3f,\n" +
                            "  \"medEntityTickMs\": %.3f,\n" +
                            "  \"medAllocMiB\": %d,\n" +
                            "  \"checksums\": {\n" +
                            "    \"worldGenHash\": \"%016x\",\n" +
                            "    \"shape\": %d,\n" +
                            "    \"biomeLocal\": %d,\n" +
                            "    \"biomeSweep\": %d,\n" +
                            "    \"entity\": %d\n" +
                            "  }\n" +
                            "}\n",
                    report.label(), report.timestamp(), report.passthrough(), report.trials(), report.seed(),
                    report.worldGenHash(),
                    report.medChunkGenMs(), report.medChunkLookupMs(), report.medBlockUpdateMs(),
                    report.medShapeQueryMs(), report.medBiomeQueryMs(), report.medBiomeSweepMs(),
                    report.medEntityTickMs(), report.medAllocMiB(),
                    report.worldGenHash(),
                    report.shapeChecksum(), report.biomeChecksum(), report.biomeSweepChecksum(), report.entityChecksum());
            Files.writeString(reportsDir.resolve("server_bench_" + report.label() + "_" + stamp + ".json"),
                    json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("[Ferrum/Bench] Failed to write server benchmark reports: {}", e.getMessage());
        }
    }
}
