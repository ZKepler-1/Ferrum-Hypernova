package dev.ferrum.benchmark;

import dev.ferrum.core.FerrumKernel;
import dev.ferrum.profiler.MemoryTelemetry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * End-to-end stress and correctness suite covering massive multi-dimension chunk generation
 * (Overworld 10x10 + Nether 5x5 + End 5x5 = 150 chunks), cross-dimension biome cache isolation,
 * cascading block updates + TNT explosions, 500-entity ticking & collision sweeps, and full
 * multi-dimension save verification.
 */
public final class ServerStressSuite {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Stress");

    public record StressReport(
            String label,
            String timestamp,
            boolean passthrough,
            int overworldChunks,
            double overworldGenMs,
            int netherChunks,
            double netherGenMs,
            int endChunks,
            double endGenMs,
            boolean biomeIsolationOk,
            long crossDimBiomeHash,
            int cascadingUpdates,
            int explosions,
            int blocksClearedByExplosions,
            double explosionPhaseMs,
            int entitiesSpawned,
            int entityTicksRun,
            int finiteEntitiesVerified,
            double entityPhaseMs,
            boolean saveOk,
            long sentinelBlockHash,
            long allocDeltaMiB,
            long gcCountDelta,
            long gcTimeDeltaMs,
            long heapAfterMiB
    ) {
        public String formatSummary() {
            return String.format(Locale.ROOT,
                    "[Ferrum Stress:%s | passthrough=%s] OW=%d(%.1fms) Nether=%d(%.1fms) End=%d(%.1fms) | " +
                            "DimBiomeIso=%s(hash=%016x) | Cascading=%d Expl=%d Cleared=%d(%.1fms) | " +
                            "Ent=%dx%dt ok=%d(%.1fms) | Save=%s(sentinel=%016x) | Alloc=%dMiB GC=+%d(+%dms) Heap=%dMiB",
                    label, passthrough,
                    overworldChunks, overworldGenMs, netherChunks, netherGenMs, endChunks, endGenMs,
                    biomeIsolationOk, crossDimBiomeHash,
                    cascadingUpdates, explosions, blocksClearedByExplosions, explosionPhaseMs,
                    entitiesSpawned, entityTicksRun, finiteEntitiesVerified, entityPhaseMs,
                    saveOk, sentinelBlockHash,
                    allocDeltaMiB, gcCountDelta, gcTimeDeltaMs, heapAfterMiB);
        }
    }

    private ServerStressSuite() {}

    public static StressReport run(MinecraftServer server, Path reportsDir, String label) {
        LOGGER.info("[Ferrum/Stress] Starting multi-dimension stress suite '{}'...", label);
        MemoryTelemetry memStart = MemoryTelemetry.capture();

        ServerLevel overworld = server.overworld();
        ServerLevel nether = Objects.requireNonNull(server.getLevel(Level.NETHER), "Missing NETHER level");
        ServerLevel end = Objects.requireNonNull(server.getLevel(Level.END), "Missing END level");

        // 1. Massive chunk generation: 10x10 Overworld + 5x5 Nether + 5x5 End = 150 chunks.
        long t0 = System.nanoTime();
        int owCount = generateGrid(overworld, 40, 40, 10);
        double owMs = (System.nanoTime() - t0) / 1_000_000.0;

        t0 = System.nanoTime();
        int netherCount = generateGrid(nether, 12, 12, 5);
        double netherMs = (System.nanoTime() - t0) / 1_000_000.0;

        t0 = System.nanoTime();
        int endCount = generateGrid(end, 12, 12, 5);
        double endMs = (System.nanoTime() - t0) / 1_000_000.0;

        // 2. Cross-dimension biome cache isolation at identical (x, y, z) coordinates.
        boolean biomeIsoOk = true;
        long dimBiomeHash = 0xcbf29ce484222325L;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 32; dx += 4) {
            for (int dz = 0; dz < 32; dz += 4) {
                for (int y : new int[]{32, 64, 96}) {
                    int x = (12 << 4) + dx;
                    int z = (12 << 4) + dz;
                    cursor.set(x, y, z);
                    Holder<Biome> bOw = overworld.getBiome(cursor);
                    Holder<Biome> bNether = nether.getBiome(cursor);
                    Holder<Biome> bEnd = end.getBiome(cursor);
                    // Also re-query immediately after dimension hop to catch stale BiomeManager cache entries.
                    Holder<Biome> bOw2 = overworld.getBiome(cursor);
                    Holder<Biome> bNether2 = nether.getBiome(cursor);
                    Holder<Biome> bEnd2 = end.getBiome(cursor);
                    if (bOw != bOw2 || bNether != bNether2 || bEnd != bEnd2) {
                        biomeIsoOk = false;
                    }
                    String oKey = bOw.unwrapKey().map(k -> k.identifier().toString()).orElse("");
                    String nKey = bNether.unwrapKey().map(k -> k.identifier().toString()).orElse("");
                    String eKey = bEnd.unwrapKey().map(k -> k.identifier().toString()).orElse("");
                    if (nKey.equals(eKey) || bNether.equals(bOw) || bEnd.equals(bOw)) {
                        biomeIsoOk = false;
                    }
                    dimBiomeHash = mix(dimBiomeHash, oKey.hashCode());
                    dimBiomeHash = mix(dimBiomeHash, nKey.hashCode());
                    dimBiomeHash = mix(dimBiomeHash, eKey.hashCode());
                }
            }
        }
        if (!biomeIsoOk) {
            throw new IllegalStateException("Cross-dimension biome cache isolation failed!");
        }

        // 3. Cascading block updates + 16 live TNT explosions on an elevated stone platform.
        t0 = System.nanoTime();
        int baseX = 44 << 4;
        int baseZ = 44 << 4;
        int baseY = 140;
        int cascadingUpdates = 0;
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                cursor.set(baseX + x, baseY, baseZ + z);
                overworld.setBlock(cursor, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                cascadingUpdates++;
                if ((x + z) % 2 == 0) {
                    cursor.set(baseX + x, baseY + 1, baseZ + z);
                    overworld.setBlock(cursor, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
                    cascadingUpdates++;
                } else {
                    cursor.set(baseX + x, baseY + 1, baseZ + z);
                    overworld.setBlock(cursor, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
                    cascadingUpdates++;
                }
            }
        }
        int explosions = 16;
        for (int i = 0; i < explosions; i++) {
            double ex = baseX + 4 + (i % 4) * 8 + 0.5;
            double ez = baseZ + 4 + (i / 4) * 8 + 0.5;
            overworld.explode(null, ex, baseY + 1.5, ez, 4.0F, Level.ExplosionInteraction.TNT);
        }
        int cleared = 0;
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                cursor.set(baseX + x, baseY, baseZ + z);
                if (overworld.getBlockState(cursor).isAir()) {
                    cleared++;
                }
            }
        }
        if (cleared == 0) {
            throw new IllegalStateException("Expected TNT explosions to clear platform blocks, but cleared=0");
        }
        double explMs = (System.nanoTime() - t0) / 1_000_000.0;

        // 4. High entity count stress: 500 entities ticked & collision-swept across 40 ticks.
        t0 = System.nanoTime();
        int entityCount = 500;
        int entityTicks = 40;
        List<ArmorStand> stands = new ArrayList<>(entityCount);
        int entBaseX = 41 << 4;
        int entBaseZ = 41 << 4;
        for (int x = 0; x < 24; x++) {
            for (int z = 0; z < 28; z++) {
                cursor.set(entBaseX + x, 130, entBaseZ + z);
                overworld.setBlock(cursor, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        for (int i = 0; i < entityCount; i++) {
            double ex = entBaseX + 1.5 + (i % 20);
            double ez = entBaseZ + 1.5 + (i / 20);
            ArmorStand stand = new ArmorStand(overworld, ex, 132.0, ez);
            overworld.addFreshEntity(stand);
            stands.add(stand);
        }
        int collisionCounter = 0;
        for (int tick = 0; tick < entityTicks; tick++) {
            for (int i = 0; i < stands.size(); i++) {
                ArmorStand s = stands.get(i);
                s.tick();
                if ((tick & 3) == 0) {
                    AABB box = s.getBoundingBox().inflate(0.25);
                    if (overworld.getBlockCollisions(s, box).iterator().hasNext()) {
                        collisionCounter++;
                    }
                }
            }
        }
        int finiteOk = 0;
        for (ArmorStand s : stands) {
            if (Double.isFinite(s.getX()) && Double.isFinite(s.getY()) && Double.isFinite(s.getZ())) {
                finiteOk++;
            }
            s.remove(Entity.RemovalReason.DISCARDED);
        }
        if (finiteOk != entityCount || collisionCounter < 0) {
            throw new IllegalStateException("Entity position integrity check failed: " + finiteOk + "/" + entityCount);
        }
        double entityMs = (System.nanoTime() - t0) / 1_000_000.0;

        // 5. Sentinel block persistence verification (on *_reload) + write & full multi-dimension save.
        BlockPos owSent = new BlockPos(baseX, baseY + 10, baseZ);
        BlockPos nSent = new BlockPos((12 << 4) + 2, 70, (12 << 4) + 2);
        BlockPos eSent = new BlockPos((12 << 4) + 2, 70, (12 << 4) + 2);
        if (label.endsWith("_reload")) {
            if (!overworld.getBlockState(owSent).is(Blocks.DIAMOND_BLOCK)
                    || !nether.getBlockState(nSent).is(Blocks.GOLD_BLOCK)
                    || !end.getBlockState(eSent).is(Blocks.EMERALD_BLOCK)) {
                throw new IllegalStateException("Multi-dimension reload sentinel mismatch! OW="
                        + overworld.getBlockState(owSent) + " Nether=" + nether.getBlockState(nSent)
                        + " End=" + end.getBlockState(eSent));
            }
            LOGGER.info("[Ferrum/Stress] Verified persisted sentinel blocks across Overworld, Nether, and End!");
        }
        overworld.setBlock(owSent, Blocks.DIAMOND_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        nether.setBlock(nSent, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        end.setBlock(eSent, Blocks.EMERALD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        long sentinelHash = 0xcbf29ce484222325L;
        sentinelHash = mix(sentinelHash, Block.getId(overworld.getBlockState(owSent)));
        sentinelHash = mix(sentinelHash, Block.getId(nether.getBlockState(nSent)));
        sentinelHash = mix(sentinelHash, Block.getId(end.getBlockState(eSent)));
        for (int x = 0; x < 32; x += 2) {
            cursor.set(baseX + x, baseY, baseZ + x);
            BlockState st = overworld.getBlockState(cursor);
            sentinelHash = mix(sentinelHash, Block.getId(st));
        }

        boolean saveOk = server.saveEverything(true, true, true);
        if (!saveOk) {
            throw new IllegalStateException("server.saveEverything returned false!");
        }

        MemoryTelemetry memEnd = MemoryTelemetry.capture();
        FerrumKernel kernel = FerrumKernel.getOrNull();
        boolean passthrough = kernel != null && kernel.isPassthrough();

        StressReport report = new StressReport(
                label,
                Instant.now().toString(),
                passthrough,
                owCount, owMs,
                netherCount, netherMs,
                endCount, endMs,
                biomeIsoOk, dimBiomeHash,
                cascadingUpdates, explosions, cleared, explMs,
                entityCount, entityTicks, finiteOk, entityMs,
                saveOk, sentinelHash,
                Math.max(0L, memEnd.totalAllocatedBytes() - memStart.totalAllocatedBytes()) / (1024L * 1024L),
                Math.max(0L, memEnd.gcCount() - memStart.gcCount()),
                Math.max(0L, memEnd.gcTimeMs() - memStart.gcTimeMs()),
                memEnd.heapUsedMiB()
        );
        writeJson(reportsDir, report);
        return report;
    }

    private static int generateGrid(ServerLevel level, int startCx, int startCz, int side) {
        int count = 0;
        for (int dx = 0; dx < side; dx++) {
            for (int dz = 0; dz < side; dz++) {
                LevelChunk chunk = level.getChunk(startCx + dx, startCz + dz);
                if (chunk == null) {
                    throw new IllegalStateException("Null chunk at " + (startCx + dx) + "," + (startCz + dz));
                }
                count++;
            }
        }
        return count;
    }

    private static long mix(long h, int v) {
        return (h ^ v) * 0x100000001b3L;
    }

    private static void writeJson(Path reportsDir, StressReport r) {
        try {
            Files.createDirectories(reportsDir);
            String safe = r.label().replaceAll("[^a-zA-Z0-9._-]", "_");
            Path out = reportsDir.resolve("stress_" + safe + "_" + System.currentTimeMillis() + ".json");
            String json = String.format(Locale.ROOT,
                    "{\n" +
                            "  \"label\": \"%s\",\n" +
                            "  \"timestamp\": \"%s\",\n" +
                            "  \"passthrough\": %s,\n" +
                            "  \"overworldChunks\": %d,\n" +
                            "  \"overworldGenMs\": %.2f,\n" +
                            "  \"netherChunks\": %d,\n" +
                            "  \"netherGenMs\": %.2f,\n" +
                            "  \"endChunks\": %d,\n" +
                            "  \"endGenMs\": %.2f,\n" +
                            "  \"biomeIsolationOk\": %s,\n" +
                            "  \"crossDimBiomeHash\": \"%016x\",\n" +
                            "  \"cascadingUpdates\": %d,\n" +
                            "  \"explosions\": %d,\n" +
                            "  \"blocksClearedByExplosions\": %d,\n" +
                            "  \"explosionPhaseMs\": %.2f,\n" +
                            "  \"entitiesSpawned\": %d,\n" +
                            "  \"entityTicksRun\": %d,\n" +
                            "  \"finiteEntitiesVerified\": %d,\n" +
                            "  \"entityPhaseMs\": %.2f,\n" +
                            "  \"saveOk\": %s,\n" +
                            "  \"sentinelBlockHash\": \"%016x\",\n" +
                            "  \"allocDeltaMiB\": %d,\n" +
                            "  \"gcCountDelta\": %d,\n" +
                            "  \"gcTimeDeltaMs\": %d,\n" +
                            "  \"heapAfterMiB\": %d\n" +
                            "}\n",
                    r.label(), r.timestamp(), r.passthrough(),
                    r.overworldChunks(), r.overworldGenMs(),
                    r.netherChunks(), r.netherGenMs(),
                    r.endChunks(), r.endGenMs(),
                    r.biomeIsolationOk(), r.crossDimBiomeHash(),
                    r.cascadingUpdates(), r.explosions(), r.blocksClearedByExplosions(), r.explosionPhaseMs(),
                    r.entitiesSpawned(), r.entityTicksRun(), r.finiteEntitiesVerified(), r.entityPhaseMs(),
                    r.saveOk(), r.sentinelBlockHash(),
                    r.allocDeltaMiB(), r.gcCountDelta(), r.gcTimeDeltaMs(), r.heapAfterMiB());
            Files.writeString(out, json, StandardCharsets.UTF_8);
            LOGGER.info("[Ferrum/Stress] Wrote stress report to {}", out);
        } catch (IOException e) {
            LOGGER.warn("[Ferrum/Stress] Failed to write stress JSON report: {}", e.getMessage());
        }
    }
}
